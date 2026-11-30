package vn.edu.srp.billing;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.billing.dto.RecordPaymentRequest;
import vn.edu.srp.billing.client.PaymentGateway;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.entity.InvoiceItem;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.service.PaymentIpnLogWriter;
import vn.edu.srp.billing.service.PaymentService;

/**
 * Khoa bi quan tren duong settle, kiem tren Postgres THAT.
 *
 * <p>Vi sao khong the dung mock: thu dang kiem o day KHONG phai logic Java ma la hanh vi cua DB.
 * Guard {@code if (!"PENDING".equals(p.getStatus())) return;} la mot phep doc-roi-ghi; voi
 * repository mock, hai luong dung chung mot doi tuong Java nen luong thu hai LUON thay trang thai
 * luong thu nhat vua ghi va test xanh ke ca khi khong co khoa nao. Chi Postgres that moi tai hien
 * duoc "hai transaction READ COMMITTED cung doc thay PENDING".
 *
 * <p>Va o day cung la cho duy nhat kiem duoc rang nhat ky IPN ghi o giao dich RIENG
 * (REQUIRES_NEW): dong nhat ky phai CON LAI sau khi transaction xu ly rollback.
 *
 * <p>{@code Propagation.NOT_SUPPORTED} tat transaction boc quanh test cua @DataJpaTest de moi loi
 * goi service tu mo va tu commit transaction cua no — dung nhu khi chay that. Doi lai, du lieu O
 * LAI trong DB dev sau khi chay nen phai tu don o @AfterEach.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PaymentService.class, PaymentIpnLogWriter.class, OutboxRecorder.class,
        IpnConcurrencyPersistenceTest.Beans.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class IpnConcurrencyPersistenceTest {

    private static final long INVOICE_AMOUNT = 500_000L;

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

    /** @DataJpaTest khong keo Jackson auto-config vao; PaymentService va OutboxRecorder can no. */
    @TestConfiguration
    static class Beans {
        @Bean ObjectMapper objectMapper() { return new ObjectMapper(); }
    }

    @MockitoBean PaymentGateway momo;

    @Autowired PaymentService paymentService;
    @Autowired InvoiceRepository invoices;
    @Autowired JdbcTemplate jdbc;

    private final List<UUID> createdInvoiceIds = new ArrayList<>();
    private final List<String> createdOrderIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (String orderId : createdOrderIds) {
            jdbc.update("DELETE FROM billing.payment_ipn_log WHERE order_id = ?", orderId);
        }
        for (UUID id : createdInvoiceIds) {
            jdbc.update("DELETE FROM billing.outbox WHERE aggregate_id = ?", id.toString());
            jdbc.update("DELETE FROM billing.payment WHERE invoice_id = ?", id);
            jdbc.update("DELETE FROM billing.invoice_item WHERE invoice_id = ?", id);
            jdbc.update("DELETE FROM billing.invoice WHERE id = ?", id);
        }
        createdOrderIds.clear();
        createdInvoiceIds.clear();
    }

    /** Hoa don da qua nhip 1 cua startMoMo: PROCESSING, co dung mot don MoMo PENDING con han. */
    private Invoice invoiceBeingPaid() {
        // apartment_code sinh rieng moi lan: test nay khong rollback, ma co dinh se dinh unique
        // constraint invoice_mot_ky_mot_can ngay lan chay thu hai.
        String apartmentCode = "A-" + (System.nanoTime() % 1_000_000);
        Invoice inv = new Invoice("INV-IPN-" + System.nanoTime(), apartmentCode, "2026-09", "PROCESSING",
                LocalDate.now(), LocalDate.now().plusDays(15), INVOICE_AMOUNT, null);
        inv.replaceItems(List.of(new InvoiceItem("Phi quan ly", INVOICE_AMOUNT, (short) 0, "MANAGEMENT")));
        invoices.saveAndFlush(inv);
        createdInvoiceIds.add(inv.getId());
        return inv;
    }

    private String pendingMomoOrder(Invoice inv) {
        String orderId = "ORD-IPN-" + System.nanoTime();
        jdbc.update("INSERT INTO billing.payment (id, invoice_id, amount, method, status, "
                        + "our_order_id, pay_url, expires_at, created_at) "
                        + "VALUES (?, ?, ?, 'MOMO', 'PENDING', ?, ?, now() + interval '10 minutes', now())",
                UUID.randomUUID(), inv.getId(), INVOICE_AMOUNT, orderId, "https://momo.vn/pay/" + orderId);
        createdOrderIds.add(orderId);
        return orderId;
    }

    private PaymentGateway.MoMoResult moneyArrived() {
        return new PaymentGateway.MoMoResult(true, 0, "TXN-1", INVOICE_AMOUNT, "{}");
    }

    private String invoiceStatus(UUID invoiceId) {
        return jdbc.queryForObject("SELECT status FROM billing.invoice WHERE id = ?", String.class, invoiceId);
    }

    private int succeededPaymentCount(UUID invoiceId) {
        return jdbc.queryForObject("SELECT count(*) FROM billing.payment WHERE invoice_id = ? "
                + "AND status = 'SUCCEEDED'", Integer.class, invoiceId);
    }

    private long totalCollected(UUID invoiceId) {
        return jdbc.queryForObject("SELECT coalesce(sum(amount), 0) FROM billing.payment "
                + "WHERE invoice_id = ? AND status = 'SUCCEEDED'", Long.class, invoiceId);
    }

    private int paymentReceivedEventCount(UUID invoiceId) {
        return jdbc.queryForObject("SELECT count(*) FROM billing.outbox WHERE aggregate_id = ? "
                + "AND event_type = 'payment.received'", Integer.class, invoiceId.toString());
    }

    private List<Map<String, Object>> ipnLogRows(String orderId) {
        return jdbc.queryForList("SELECT matched, raw_body FROM billing.payment_ipn_log "
                + "WHERE order_id = ?", orderId);
    }

    // ------------------------------------------------------------------ hai IPN cung mot don

    /**
     * MoMo giao IPN at-least-once va CO retry khi ta tra ve cham. Hai ban sao cung orderId vao
     * cung luc: duoi READ COMMITTED ca hai deu doc thay PENDING, cung ghi SUCCEEDED va cung phat
     * payment.received — hoa don duoc bao "da thu tien" hai lan.
     *
     * <p>{@code bothReadPayment} la diem hen dat NGAY SAU khi doc hang payment: khong co khoa thi
     * ca hai luong toi day cung luc (latch ve 0, ca hai di tiep ngay); co khoa thi luong thu hai
     * con dang ket o SELECT ... FOR UPDATE va khong bao gio toi, nen luong thu nhat cho het gio
     * roi di tiep mot minh.
     */
    @Test
    @DisplayName("hai IPN cung orderId chay song song -> chot DUNG MOT lan, DUNG MOT su kien")
    void twoIpnsSameOrderId_settleOnce() throws Exception {
        Invoice inv = invoiceBeingPaid();
        String orderId = pendingMomoOrder(inv);

        CountDownLatch bothReadPayment = new CountDownLatch(2);
        when(momo.verifyIpn(any())).thenAnswer(a -> {
            bothReadPayment.countDown();
            bothReadPayment.await(500, TimeUnit.MILLISECONDS);
            return moneyArrived();
        });

        var start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<Future<Throwable>> results = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            results.add(pool.submit(() -> {
                start.await();
                try {
                    paymentService.handleIpn(Map.of("orderId", orderId));
                    return null;
                } catch (RuntimeException e) {
                    return e;
                }
            }));
        }
        start.countDown();
        for (Future<Throwable> f : results) {
            assertThat(f.get(30, TimeUnit.SECONDS)).as("khong luong nao duoc chet").isNull();
        }
        pool.shutdown();
        assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();

        assertThat(invoiceStatus(inv.getId())).isEqualTo("PAID");
        assertThat(succeededPaymentCount(inv.getId()))
                .as("hai IPN cua CUNG mot don chi duoc chot mot lan")
                .isEqualTo(1);
        assertThat(paymentReceivedEventCount(inv.getId()))
                .as("payment.received phat hai lan la bao voi ca he thong rang hoa don thu duoc hai lan")
                .isEqualTo(1);
        assertThat(ipnLogRows(orderId))
                .as("moi IPN deu phai co dau vet, ke ca ban sao thu hai")
                .hasSize(2);
    }

    // --------------------------------------------- IPN va thu tien mat tren cung mot hoa don

    /**
     * Hai duong ghi tien khac nhau cham vao cung mot hoa don: IPN dang chot don MoMo thi ke toan
     * thu tien mat. Khong co khoa, luong thu tien mat danh don MoMo FAILED va ghi 500k tien mat,
     * roi luong IPN thuc day GHI DE hang payment do thanh SUCCEEDED (UPDATE ... WHERE id, khong
     * doc lai) — hoa don 500k ket thuc voi 1.000.000d duoc ghi nhan la da thu.
     *
     * <p>Day cung la cho chung minh THU TU KHOA: ca hai duong deu khoa payment truoc, hoa don sau.
     * Neu recordManual khoa hoa don truoc, hai luong nay bat tay nguoc chieu va Postgres abort mot
     * trong hai vi deadlock.
     */
    @Test
    @DisplayName("IPN va thu tien mat cung chot mot hoa don -> chi MOT khoan duoc ghi nhan")
    void ipnAndManualPayment_concurrent_recordsOnlyOne() throws Exception {
        Invoice inv = invoiceBeingPaid();
        String orderId = pendingMomoOrder(inv);

        // Giu luong IPN lai ngay sau khi no doc hang payment: du lau de luong thu tien mat chay
        // TRON VEN neu khong co gi chan no.
        CountDownLatch inSettle = new CountDownLatch(1);
        when(momo.verifyIpn(any())).thenAnswer(a -> {
            inSettle.countDown();
            Thread.sleep(400);
            return moneyArrived();
        });

        ExecutorService pool = Executors.newSingleThreadExecutor();
        Future<Throwable> ipnThread = pool.submit(() -> {
            try {
                paymentService.handleIpn(Map.of("orderId", orderId));
                return null;
            } catch (RuntimeException e) {
                return e;
            }
        });
        assertThat(inSettle.await(30, TimeUnit.SECONDS)).isTrue();

        try {
            paymentService.recordManual(inv.getId(), new RecordPaymentRequest(INVOICE_AMOUNT));
        } catch (ApiException expected) {
            // 409 khi luong IPN da chot xong truoc: hoa don khong con o trang thai thu duoc.
            assertThat(expected.getStatus().value()).isEqualTo(409);
        }
        assertThat(ipnThread.get(30, TimeUnit.SECONDS)).isNull();
        pool.shutdown();
        assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();

        assertThat(invoiceStatus(inv.getId())).isEqualTo("PAID");
        assertThat(succeededPaymentCount(inv.getId()))
                .as("chi MOT trong hai duong duoc ghi nhan; ca hai la thu tien hai lan tren mot hoa don")
                .isEqualTo(1);
        assertThat(totalCollected(inv.getId())).isEqualTo(INVOICE_AMOUNT);
        assertThat(paymentReceivedEventCount(inv.getId())).isEqualTo(1);
    }

    // ------------------------------------------------------------------ nhat ky IPN

    /**
     * Ly do nhat ky phai nam o mot bean khac voi {@code @Transactional(REQUIRES_NEW)}: settle()
     * nem khi chu ky khong hop le, keo ca transaction xu ly rollback. Neu dong nhat ky ghi chung
     * transaction do thi no bien mat cung — dung luc can no nhat.
     */
    @Test
    @DisplayName("chu ky sai -> transaction xu ly rollback nhung dong nhat ky IPN VAN CON")
    void ipnLog_survivesRollback() {
        Invoice inv = invoiceBeingPaid();
        String orderId = pendingMomoOrder(inv);
        when(momo.verifyIpn(any()))
                .thenReturn(new PaymentGateway.MoMoResult(false, 0, "TXN-X", INVOICE_AMOUNT, "{}"));

        assertThatThrownBy(() -> paymentService.handleIpn(Map.of("orderId", orderId)))
                .isInstanceOf(ApiException.class);

        assertThat(ipnLogRows(orderId))
                .as("ghi chung transaction voi settle thi dong nay rollback theo")
                .hasSize(1);
        assertThat(succeededPaymentCount(inv.getId())).isZero();
        assertThat(invoiceStatus(inv.getId())).isEqualTo("PROCESSING");
    }

    @Test
    @DisplayName("IPN MO COI -> nhat ky matched=false giu nguyen body, khong nem loi")
    void orphanIpn_stillLeavesTrace() {
        String unknownOrderId = "ORD-LA-" + System.nanoTime();
        createdOrderIds.add(unknownOrderId);

        paymentService.handleIpn(Map.of("orderId", unknownOrderId, "transId", "9999"));

        var row = ipnLogRows(unknownOrderId);
        assertThat(row).hasSize(1);
        assertThat(row.get(0)).containsEntry("matched", false);
        // jsonb ve tu JDBC la PGobject, khong phai String.
        assertThat(String.valueOf(row.get(0).get("raw_body")))
                .as("body phai con nguyen de doi soat voi sao ke MoMo")
                .contains("9999");
    }
}
