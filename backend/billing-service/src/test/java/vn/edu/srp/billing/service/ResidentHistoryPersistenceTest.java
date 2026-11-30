package vn.edu.srp.billing.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import vn.edu.srp.billing.entity.Payment;
import vn.edu.srp.billing.repository.PaymentRepository;

/**
 * Cach ly du lieu cua cay 3.3 tren Postgres THAT.
 *
 * <p>Vi sao mock khong du: bat bien "cu dan A khong bao gio doc duoc giao dich cua can B" nam
 * TRONG chinh cau JPQL (menh de join sang invoice + dieu kien apartmentCode), khong nam trong
 * logic Java. Mot test voi PaymentRepository mock chi chung minh duoc "dich vu co goi truy van
 * kem ma can ho dung" — no van xanh y nguyen ke ca khi cau JPQL do join sai hoac bo mat dieu
 * kien. Chi SQL that chay tren du lieu that moi phan biet duoc.
 *
 * <p>Day cung la cho duy nhat kiem duoc thu tu DESC va countQuery cua truy van phan trang.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class ResidentHistoryPersistenceTest {

    @DynamicPropertySource
    static void datasourceProps(DynamicPropertyRegistry registry) {
        String url = System.getenv().getOrDefault("TEST_DB_URL", "jdbc:postgresql://localhost:55432/srp");
        String user = System.getenv().getOrDefault("TEST_DB_USER", "billing_user");
        String pass = System.getenv().getOrDefault("TEST_DB_PASSWORD", "billing_dev");
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> user);
        registry.add("spring.datasource.password", () -> pass);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.schemas", () -> "billing");
        registry.add("spring.flyway.default-schema", () -> "billing");
        registry.add("spring.flyway.create-schemas", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> "billing");
        // SQL tho trong test khong ghi schema. May dev chay bang user rieng cua dich vu (search_path do
        // init.sql dat); CI chay bang user `srp` khong co search_path do -> dat cho tung ket noi.
        registry.add("spring.datasource.hikari.connection-init-sql", () -> "SET search_path TO billing");
    }

    @Autowired PaymentRepository payments;
    @Autowired JdbcTemplate jdbc;

    /** Ma can ho duy nhat moi lan chay: DB dev co san du lieu cua cac test khac. */
    String apartmentA, apartmentB;
    Instant t0 = Instant.now().truncatedTo(ChronoUnit.DAYS).minus(10, ChronoUnit.DAYS);
    UUID invoiceA, invoiceB;
    UUID oldPayment, newPayment, paymentOfB;

    @BeforeEach
    void loadData() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        apartmentA = "TA-" + suffix;
        apartmentB = "TB-" + suffix;
        invoiceA = insertInvoice(apartmentA, "INV-A-" + suffix);
        invoiceB = insertInvoice(apartmentB, "INV-B-" + suffix);

        oldPayment = insertPayment(invoiceA, "ORD-A-CU-" + suffix, "SUCCEEDED", t0);
        newPayment = insertPayment(invoiceA, "ORD-A-MOI-" + suffix, "FAILED", t0.plus(2, ChronoUnit.DAYS));
        // Giao dich cua can B nam GIUA hai giao dich cua A ve thoi gian: neu truy van quen dieu
        // kien can ho, no se lot vao giua ket qua va test do duoc ngay.
        paymentOfB = insertPayment(invoiceB, "ORD-B-" + suffix, "SUCCEEDED", t0.plus(1, ChronoUnit.DAYS));
    }

    private UUID insertInvoice(String apartmentCode, String code) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into billing.invoice(id, code, apartment_code, period, status, "
                        + "issue_date, due_date, total_amount) "
                        + "values (?, ?, ?, '2026-09', 'UNPAID', current_date, current_date, 500000)",
                id, code, apartmentCode);
        return id;
    }

    private UUID insertPayment(UUID invoiceId, String orderId, String status, Instant at) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into billing.payment(id, invoice_id, amount, method, status, "
                        + "our_order_id, created_at) values (?, ?, 500000, 'MOMO', ?, ?, ?)",
                id, invoiceId, status, orderId, java.sql.Timestamp.from(at));
        return id;
    }

    private static final Instant EARLIEST = Instant.EPOCH;
    private static final Instant LATEST = Instant.parse("9999-12-31T00:00:00Z");

    @Test
    @DisplayName("lich su cua can A KHONG chua giao dich nao cua can B, du chung xen ke ve thoi gian")
    void history_doesNotLeakToOtherApartment() {
        var page = payments.apartmentHistory(apartmentA, EARLIEST, LATEST, PageRequest.of(0, 20, Sort.unsorted()));

        assertThat(page.getContent()).extracting(Payment::getId)
                .containsExactly(newPayment, oldPayment)
                .doesNotContain(paymentOfB);
        assertThat(page.getTotalElements())
                .as("countQuery cung phai mang dieu kien can ho, khong duoc dem ca bang")
                .isEqualTo(2);
    }

    @Test
    @DisplayName("sap xep moi nhat truoc, va phan trang cat dung theo thu tu do")
    void sortsNewestFirst() {
        var page1 = payments.apartmentHistory(apartmentA, EARLIEST, LATEST, PageRequest.of(0, 1, Sort.unsorted()));
        var page2 = payments.apartmentHistory(apartmentA, EARLIEST, LATEST, PageRequest.of(1, 1, Sort.unsorted()));

        assertThat(page1.getContent()).extracting(Payment::getId).containsExactly(newPayment);
        assertThat(page2.getContent()).extracting(Payment::getId).containsExactly(oldPayment);
        assertThat(page1.getTotalPages()).isEqualTo(2);
    }

    @Test
    @DisplayName("khoang [tu, den): dau khoang duoc tinh, cuoi khoang bi loai")
    void filtersByDateRange() {
        var onlyOldPayment = payments.apartmentHistory(apartmentA, t0, t0.plus(2, ChronoUnit.DAYS),
                PageRequest.of(0, 20, Sort.unsorted()));

        assertThat(onlyOldPayment.getContent()).extracting(Payment::getId)
                .as("moc duoi DONG nen giao dich dung t0 phai co; moc tren MO nen t0+2d bi loai")
                .containsExactly(oldPayment);
    }

    @Test
    @DisplayName("chi tiet giao dich cua can B khi hoi bang ma can A -> rong (khong phan biet duoc voi khong ton tai)")
    void otherApartmentDetail_isEmpty() {
        assertThat(payments.findByIdAndApartmentCode(paymentOfB, apartmentA)).isEmpty();
        assertThat(payments.findByIdAndApartmentCode(UUID.randomUUID(), apartmentA)).isEmpty();
        assertThat(payments.findByIdAndApartmentCode(oldPayment, apartmentA)).isPresent();
    }

    @Test
    @DisplayName("apartmentCodeByOrderId tra dung can ho so huu don, va rong voi orderId la")
    void apartmentCodeByOrderId_test() {
        String orderIdOfB = jdbc.queryForObject(
                "select our_order_id from billing.payment where id = ?", String.class, paymentOfB);

        assertThat(payments.apartmentCodeByOrderId(orderIdOfB)).contains(apartmentB);
        assertThat(payments.apartmentCodeByOrderId("ORD-khong-ton-tai")).isEmpty();
    }
}
