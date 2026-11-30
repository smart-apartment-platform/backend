package vn.edu.srp.billing.entity;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.MoMoCheckoutPersistenceTest;
import vn.edu.srp.billing.repository.PaymentRepository;
import vn.edu.srp.billing.service.PaymentService;

/**
 * Tai hien dung kich ban "hai tab cung tra tien" roi chung minh da chan.
 * Chay tren Postgres THAT vi partial unique index la thu duoc kiem chung o day.
 *
 * <p>Pham vi cua test nay CHI la cai index: no ghi thang qua repository, khong di qua
 * PaymentService. Cau chuyen "hai request cung goi startMoMo thi ai nhan duoc gi" nam o
 * {@link MoMoCheckoutPersistenceTest}.
 *
 * <p>@DataJpaTest mac dinh boc CA phuong thuc test trong MOT transaction va rollback cuoi
 * cung — invoice luu o luong chinh se KHONG commit, cac luong worker (moi luong mot ket noi
 * DB rieng qua ThreadLocal transaction) se khong thay duoc invoice do, gay loi khoa ngoai
 * chu khong phai loi idempotency dinh kiem chung. Propagation.NOT_SUPPORTED tat transaction
 * cua test de moi thao tac repository tu commit ngay, cac luong sau moi thay du lieu that.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PaymentConcurrencyTest {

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
    @Autowired InvoiceRepository invoices;
    @Autowired JdbcTemplate jdbc;

    private UUID createdInvoiceId;

    /**
     * Test nay tat rollback (xem chu thich lop) nen du lieu O LAI that trong DB dev dung chung.
     * Khong don thi moi lan chay de lai them mot hang PENDING/MOMO — dung loai rac ma V6 phai
     * viet han mot buoc don dep de xu ly.
     */
    @AfterEach
    void cleanUp() {
        if (createdInvoiceId == null) return;
        jdbc.update("DELETE FROM billing.payment WHERE invoice_id = ?", createdInvoiceId);
        jdbc.update("DELETE FROM billing.invoice_item WHERE invoice_id = ?", createdInvoiceId);
        jdbc.update("DELETE FROM billing.invoice WHERE id = ?", createdInvoiceId);
        createdInvoiceId = null;
    }

    @Test
    @DisplayName("hai luong cung tao don MoMo cho MOT hoa don -> DB chi cho MOT don PENDING ton tai")
    void twoThreads_onlyOnePendingOrder() throws Exception {
        // apartment_code duoc sinh rieng cho tung lan chay (khong phai "A-0101" co dinh): test
        // nay tat rollback (xem chu thich lop) nen du lieu O LAI that trong DB sau khi chay —
        // apartment_code co dinh se dinh unique constraint invoice_mot_ky_mot_can (apartment_code,
        // period) ngay lan chay thu hai.
        String apartmentCode = "A-" + (System.nanoTime() % 1_000_000);
        Invoice inv = new Invoice("INV-CONC-" + System.nanoTime(), apartmentCode, "2026-09", "UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(15), 500_000, null);
        inv.replaceItems(List.of(new InvoiceItem("Phi quan ly", 500_000, (short) 0, "MANAGEMENT")));
        invoices.saveAndFlush(inv);
        createdInvoiceId = inv.getId();

        int threadCount = 2;
        var start = new CountDownLatch(1);
        var done = new CountDownLatch(threadCount);
        var succeededCount = new AtomicInteger();
        // Giu lai ngoai le that: dem "that bai" khong thoi thi assert van xanh ke ca khi luong
        // thua chet vi mot ly do hoan toan khac (khoa ngoai, mat ket noi...), tuc la test khong
        // con chung minh dieu no noi la chung minh.
        var errors = new java.util.concurrent.ConcurrentLinkedQueue<Throwable>();
        ExecutorService pool = Executors.newFixedThreadPool(threadCount);

        for (int i = 0; i < threadCount; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    Payment p = new Payment(inv.getId(), 500_000, "MOMO", "PENDING",
                            "ORD-" + UUID.randomUUID());
                    p.setExpiresAt(Instant.now().plusSeconds(600));
                    payments.saveAndFlush(p);
                    succeededCount.incrementAndGet();
                } catch (Exception e) {
                    errors.add(e);
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
        pool.shutdown();

        assertThat(succeededCount.get()).isEqualTo(1);
        assertThat(errors).hasSize(1);
        assertThat(errors.peek())
                .as("luong thua phai chet DUNG vi partial unique index, khong phai vi mot ly do khac")
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasStackTraceContaining("payment_mot_don_cho_moi_hoa_don");
        assertThat(payments.findPendingMoMo(inv.getId())).isPresent();
    }
}
