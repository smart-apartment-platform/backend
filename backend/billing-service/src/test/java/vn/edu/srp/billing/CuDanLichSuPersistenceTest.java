package vn.edu.srp.billing;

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
class CuDanLichSuPersistenceTest {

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
    }

    @Autowired PaymentRepository payments;
    @Autowired JdbcTemplate jdbc;

    /** Ma can ho duy nhat moi lan chay: DB dev co san du lieu cua cac test khac. */
    String canA, canB;
    Instant t0 = Instant.now().truncatedTo(ChronoUnit.DAYS).minus(10, ChronoUnit.DAYS);
    UUID hoaDonA, hoaDonB;
    UUID traCu, traMoi, traCuaB;

    @BeforeEach
    void napDuLieu() {
        String hau = UUID.randomUUID().toString().substring(0, 8);
        canA = "TA-" + hau;
        canB = "TB-" + hau;
        hoaDonA = themHoaDon(canA, "INV-A-" + hau);
        hoaDonB = themHoaDon(canB, "INV-B-" + hau);

        traCu = themPayment(hoaDonA, "ORD-A-CU-" + hau, "SUCCEEDED", t0);
        traMoi = themPayment(hoaDonA, "ORD-A-MOI-" + hau, "FAILED", t0.plus(2, ChronoUnit.DAYS));
        // Giao dich cua can B nam GIUA hai giao dich cua A ve thoi gian: neu truy van quen dieu
        // kien can ho, no se lot vao giua ket qua va test do duoc ngay.
        traCuaB = themPayment(hoaDonB, "ORD-B-" + hau, "SUCCEEDED", t0.plus(1, ChronoUnit.DAYS));
    }

    private UUID themHoaDon(String maCan, String ma) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into billing.invoice(id, code, apartment_code, period, status, "
                        + "issue_date, due_date, total_amount) "
                        + "values (?, ?, ?, '2026-09', 'UNPAID', current_date, current_date, 500000)",
                id, ma, maCan);
        return id;
    }

    private UUID themPayment(UUID hoaDon, String orderId, String trangThai, Instant luc) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into billing.payment(id, invoice_id, amount, method, status, "
                        + "our_order_id, created_at) values (?, ?, 500000, 'MOMO', ?, ?, ?)",
                id, hoaDon, trangThai, orderId, java.sql.Timestamp.from(luc));
        return id;
    }

    private static final Instant SOM = Instant.EPOCH;
    private static final Instant MUON = Instant.parse("9999-12-31T00:00:00Z");

    @Test
    @DisplayName("lich su cua can A KHONG chua giao dich nao cua can B, du chung xen ke ve thoi gian")
    void lich_su_khong_lan_sang_can_khac() {
        var trang = payments.lichSuCuaCanHo(canA, SOM, MUON, PageRequest.of(0, 20, Sort.unsorted()));

        assertThat(trang.getContent()).extracting(Payment::getId)
                .containsExactly(traMoi, traCu)
                .doesNotContain(traCuaB);
        assertThat(trang.getTotalElements())
                .as("countQuery cung phai mang dieu kien can ho, khong duoc dem ca bang")
                .isEqualTo(2);
    }

    @Test
    @DisplayName("sap xep moi nhat truoc, va phan trang cat dung theo thu tu do")
    void sap_xep_moi_nhat_truoc() {
        var trang1 = payments.lichSuCuaCanHo(canA, SOM, MUON, PageRequest.of(0, 1, Sort.unsorted()));
        var trang2 = payments.lichSuCuaCanHo(canA, SOM, MUON, PageRequest.of(1, 1, Sort.unsorted()));

        assertThat(trang1.getContent()).extracting(Payment::getId).containsExactly(traMoi);
        assertThat(trang2.getContent()).extracting(Payment::getId).containsExactly(traCu);
        assertThat(trang1.getTotalPages()).isEqualTo(2);
    }

    @Test
    @DisplayName("khoang [tu, den): dau khoang duoc tinh, cuoi khoang bi loai")
    void loc_khoang_thoi_gian() {
        var chiTraCu = payments.lichSuCuaCanHo(canA, t0, t0.plus(2, ChronoUnit.DAYS),
                PageRequest.of(0, 20, Sort.unsorted()));

        assertThat(chiTraCu.getContent()).extracting(Payment::getId)
                .as("moc duoi DONG nen giao dich dung t0 phai co; moc tren MO nen t0+2d bi loai")
                .containsExactly(traCu);
    }

    @Test
    @DisplayName("chi tiet giao dich cua can B khi hoi bang ma can A -> rong (khong phan biet duoc voi khong ton tai)")
    void chi_tiet_cua_can_khac_thi_rong() {
        assertThat(payments.timTheoIdVaCanHo(traCuaB, canA)).isEmpty();
        assertThat(payments.timTheoIdVaCanHo(UUID.randomUUID(), canA)).isEmpty();
        assertThat(payments.timTheoIdVaCanHo(traCu, canA)).isPresent();
    }

    @Test
    @DisplayName("maCanHoTheoOrderId tra dung can ho so huu don, va rong voi orderId la")
    void ma_can_ho_theo_order_id() {
        String orderCuaB = jdbc.queryForObject(
                "select our_order_id from billing.payment where id = ?", String.class, traCuaB);

        assertThat(payments.maCanHoTheoOrderId(orderCuaB)).contains(canB);
        assertThat(payments.maCanHoTheoOrderId("ORD-khong-ton-tai")).isEmpty();
    }
}
