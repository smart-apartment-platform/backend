package vn.edu.srp.billing.service;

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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.entity.InvoiceItem;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.MoMoCheckoutPersistenceTest;

/**
 * Khoa bi quan tren duong QuaHanJob, kiem tren Postgres THAT.
 *
 * <p>Vi sao khong the dung mock: {@code OverdueInvoiceProcessor.markOneOverdue} doc lai hoa don
 * bang {@code findByIdForUpdate} roi moi quyet dinh — cai can kiem la hanh vi KHOA cua Postgres
 * (mot SELECT ... FOR UPDATE cho toi khi transaction giu khoa kia commit), khong phai logic Java.
 * Voi repository mock, hai luong dung chung mot doi tuong Invoice trong bo nho nen khong co gi
 * "cho" ca — test se xanh ke ca khi khong co khoa nao trong ma san pham.
 *
 * <p>Khuon mau giong het {@code MoMoCheckoutPersistenceTest#blockBeforePaymentCommit}: chan
 * luong chot tien lai NGAY SAU khi {@code settleInvoiceIfFullyPaid} da set status="PAID" va goi
 * {@code outbox.record(...)} — tuc la o trong transaction va SAU khi khoa hang hoa don da nam
 * trong tay — roi ngu mot khoang co dinh du de luong QuaHanJob chay TRON VEN neu khong co gi chan
 * no. Neu QuaHanJob doc hoa don CO KHOA thi no ket lai dung o phep doc, va cai ngu nay thanh mot
 * may do khoa.
 *
 * <p>{@code Propagation.NOT_SUPPORTED} tat transaction boc quanh test cua @DataJpaTest de moi
 * nhip cua service tu mo va tu commit transaction cua no. Du lieu O LAI trong DB dev sau khi
 * chay nen phai tu don o @AfterEach.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PaymentService.class, PaymentIpnLogWriter.class, OverdueInvoiceProcessor.class,
        OverdueJob.class, OverdueJobPersistenceTest.Beans.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class OverdueJobPersistenceTest {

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

    /** @DataJpaTest khong keo Jackson auto-config vao; PaymentService can mot ObjectMapper. */
    @TestConfiguration
    static class Beans {
        @Bean ObjectMapper objectMapper() { return new ObjectMapper(); }
    }

    @MockitoBean PaymentGateway momo;
    /** record() la @Transactional(MANDATORY) va se ghi that vao bang outbox — mock cho khoi phai
     *  don dep them, va de co diem chan chinh xac (xem chanLaiOTruocLucCommitTien). */
    @MockitoBean OutboxRecorder outbox;

    @Autowired PaymentService paymentService;
    @Autowired OverdueJob job;
    @Autowired InvoiceRepository invoices;
    @Autowired JdbcTemplate jdbc;

    private final List<UUID> createdInvoiceIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (UUID id : createdInvoiceIds) {
            jdbc.update("DELETE FROM billing.payment_ipn_log WHERE order_id IN "
                    + "(SELECT our_order_id FROM billing.payment WHERE invoice_id = ?)", id);
            jdbc.update("DELETE FROM billing.payment WHERE invoice_id = ?", id);
            jdbc.update("DELETE FROM billing.invoice_item WHERE invoice_id = ?", id);
            jdbc.update("DELETE FROM billing.invoice WHERE id = ?", id);
        }
        createdInvoiceIds.clear();
    }

    /** UNPAID va da qua han 10 ngay: dung diem de vong quet findByStatusAndDueDateBefore nhat
     *  hoa don nay vao lo can xu ly. */
    private Invoice overdueUnpaidInvoice() {
        // apartment_code sinh rieng moi lan: test nay khong rollback, apartment_code co dinh se
        // dinh unique constraint invoice_mot_ky_mot_can ngay lan chay thu hai.
        String apartmentCode = "A-" + (System.nanoTime() % 1_000_000);
        Invoice inv = new Invoice("INV-QH-" + System.nanoTime(), apartmentCode, "2026-08", "UNPAID",
                LocalDate.now().minusDays(40), LocalDate.now().minusDays(10), 500_000, null);
        inv.replaceItems(List.of(new InvoiceItem("Phi quan ly", 500_000, (short) 0, "MANAGEMENT")));
        invoices.saveAndFlush(inv);
        createdInvoiceIds.add(inv.getId());
        return inv;
    }

    private String invoiceStatus(UUID invoiceId) {
        return jdbc.queryForObject("SELECT status FROM billing.invoice WHERE id = ?", String.class, invoiceId);
    }

    private List<Map<String, Object>> paymentsOfInvoice(UUID invoiceId) {
        return jdbc.queryForList(
                "SELECT status FROM billing.payment WHERE invoice_id = ? ORDER BY created_at", invoiceId);
    }

    /**
     * Chan luong "chot tien" lai NGAY SAU khi no da khoa hang hoa don va dat PAID + ghi
     * payment.received, nhung TRUOC khi commit — dung khuon mau da duyet o
     * {@code MoMoCheckoutPersistenceTest}.
     */
    private CountDownLatch blockBeforePaymentCommit() {
        var recordingEvent = new CountDownLatch(1);
        doAnswer(a -> {
            recordingEvent.countDown();
            Thread.sleep(400);
            return null;
        }).when(outbox).record(any());
        return recordingEvent;
    }

    /**
     * Kich ban dung y mo ta trong khe: ke toan thu tien mat dung luc job quet qua han chay. Vong
     * quet {@code findByStatusAndDueDateBefore} (khong khoa, ngoai transaction) doc thay UNPAID
     * (transaction chot tien CHUA commit), dua hoa don vao lo can xu ly. Neu
     * {@code OverdueInvoiceProcessor} ghi thang tu anh chup do, {@code invoices.save(inv)} phat ra
     * mot UPDATE ... WHERE id mu, ket lai o khoa hang cua transaction chot tien, roi khi luong kia
     * commit thi UPDATE do chay va DAP OVERDUE len hoa don vua PAID. Doc lai CO KHOA thi luong nay
     * cung ket dung cho, nhung khi qua duoc thi thay PAID va bo qua.
     */
    @Test
    @DisplayName("thu tien mat chot PAID dung luc job quet qua han -> KHONG duoc dap OVERDUE len hoa don vua PAID")
    void job_doesNotOverwriteJustPaidInvoiceWithOverdue() throws Exception {
        Invoice inv = overdueUnpaidInvoice();
        CountDownLatch dangChotTien = blockBeforePaymentCommit();

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<Throwable> cashPaymentThread = pool.submit(() -> {
                try {
                    paymentService.recordManual(inv.getId(), new RecordPaymentRequest(500_000));
                    return null;
                } catch (RuntimeException e) {
                    return e;
                }
            });
            assertThat(dangChotTien.await(30, TimeUnit.SECONDS)).isTrue();

            int markedCount = job.markOverdue();

            assertThat(cashPaymentThread.get(30, TimeUnit.SECONDS)).isNull();

            // Tien DA nhan va su kien DA phat — nua dau cua ket cuc xau.
            assertThat(paymentsOfInvoice(inv.getId()))
                    .hasSize(1)
                    .allSatisfy(r -> assertThat(r).containsEntry("status", "SUCCEEDED"));
            verify(outbox).record(any());

            // Nua sau khong duoc phep xay ra.
            assertThat(invoiceStatus(inv.getId()))
                    .as("tien da nhan + payment.received da phat: hoa don KHONG duoc hien OVERDUE")
                    .isEqualTo("PAID");
            assertThat(markedCount)
                    .as("hoa don bi bo qua vi da PAID: khong duoc dem vao so danh dau qua han THANH CONG")
                    .isZero();
        } finally {
            pool.shutdownNow();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }
}
