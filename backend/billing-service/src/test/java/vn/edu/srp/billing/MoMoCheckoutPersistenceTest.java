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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.billing.dto.PayResponse;
import vn.edu.srp.billing.dto.PaymentResponse;
import vn.edu.srp.billing.dto.RecordPaymentRequest;
import vn.edu.srp.billing.dto.UpdateInvoiceRequest;
import vn.edu.srp.billing.client.PaymentGateway;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.entity.BankTransferChannel;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.entity.InvoiceItem;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.service.InvoiceService;
import vn.edu.srp.billing.service.MoMoCheckoutService;
import vn.edu.srp.billing.entity.Payment;
import vn.edu.srp.billing.service.PaymentIpnLogWriter;
import vn.edu.srp.billing.repository.PaymentRepository;
import vn.edu.srp.billing.service.PaymentService;
import vn.edu.srp.billing.service.ResidentService;

/**
 * Kiem chung ranh gioi TRANSACTION cua luong tao don MoMo tren Postgres THAT.
 *
 * <p>Vi sao khong the dung mock: bat bien trung tam cua ca luong nay — "loi goi ra MoMo nam
 * NGOAI transaction, nen MoMo loi thi hang Payment PENDING VAN CON de IPN ve sau con khop" —
 * la mot dac tinh cua ranh gioi transaction, khong phai cua logic Java. Voi repository mock,
 * mot test kieu {@code verify(payments).save(...)} van xanh y het ke ca khi save() bi keo tro
 * lai chung transaction voi loi goi mang (luc do that ra no da rollback). Chi co DB that moi
 * phan biet duoc "da luu" voi "da COMMIT".
 *
 * <p>{@code Propagation.NOT_SUPPORTED} tat transaction boc quanh test cua @DataJpaTest de moi
 * nhip cua service tu mo va tu commit transaction cua no — dung nhu khi chay that. Doi lai,
 * du lieu O LAI trong DB dev sau khi chay, nen phai tu don o @AfterEach.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PaymentService.class, MoMoCheckoutService.class, InvoiceService.class,
        ResidentService.class, PaymentIpnLogWriter.class, MoMoCheckoutPersistenceTest.Beans.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
public class MoMoCheckoutPersistenceTest {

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
    /** record() la @Transactional(MANDATORY) va se ghi that vao bang outbox — khong lien quan
     *  den thu dang do o day, mock cho khoi phai don dep them. */
    @MockitoBean OutboxRecorder outbox;

    @Autowired MoMoCheckoutService checkout;
    @Autowired PaymentService paymentService;
    @Autowired InvoiceService invoiceService;
    @Autowired InvoiceRepository invoices;
    @Autowired PaymentRepository payments;
    @Autowired JdbcTemplate jdbc;

    private final List<UUID> createdInvoiceIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (UUID id : createdInvoiceIds) {
            // Nhat ky IPN khong co invoice_id: don theo orderId cua chinh cac don da tao o day.
            jdbc.update("DELETE FROM billing.payment_ipn_log WHERE order_id IN "
                    + "(SELECT our_order_id FROM billing.payment WHERE invoice_id = ?)", id);
            jdbc.update("DELETE FROM billing.payment WHERE invoice_id = ?", id);
            jdbc.update("DELETE FROM billing.invoice_item WHERE invoice_id = ?", id);
            jdbc.update("DELETE FROM billing.invoice WHERE id = ?", id);
        }
        createdInvoiceIds.clear();
    }

    private Invoice unpaidInvoice() {
        // apartment_code sinh rieng moi lan: test nay khong rollback, apartment_code co dinh se
        // dinh unique constraint invoice_mot_ky_mot_can ngay lan chay thu hai.
        String apartmentCode = "A-" + (System.nanoTime() % 1_000_000);
        Invoice inv = new Invoice("INV-TX-" + System.nanoTime(), apartmentCode, "2026-09", "UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(15), 500_000, null);
        inv.replaceItems(List.of(new InvoiceItem("Phi quan ly", 500_000, (short) 0, "MANAGEMENT")));
        invoices.saveAndFlush(inv);
        createdInvoiceIds.add(inv.getId());
        return inv;
    }

    /** Doc THANG bang JDBC, khong qua EntityManager cua test: chi du lieu da COMMIT moi thay. */
    private List<Map<String, Object>> paymentsOfInvoice(UUID invoiceId) {
        return jdbc.queryForList(
                "SELECT status, our_order_id, pay_url, amount FROM billing.payment WHERE invoice_id = ? "
                        + "ORDER BY created_at", invoiceId);
    }

    private String invoiceStatus(UUID invoiceId) {
        return jdbc.queryForObject("SELECT status FROM billing.invoice WHERE id = ?", String.class, invoiceId);
    }

    @Test
    @DisplayName("chuyển khoản cư dân được lưu PENDING và hiện trong hàng chờ quản lý; chưa ghi doanh thu")
    void bankTransferRequestPersistsPendingWithoutSettlingInvoice() {
        Invoice invoice = unpaidInvoice();

        PaymentResponse created = paymentService.requestBankTransfer(invoice.getId());
        var queue = paymentService.pendingBankTransfers();

        assertThat(created.method()).isEqualTo("BANK_TRANSFER");
        assertThat(created.status()).isEqualTo("PENDING");
        assertThat(created.amount()).isEqualTo(500_000);
        assertThat(invoiceStatus(invoice.getId())).isEqualTo("UNPAID");
        assertThat(jdbc.queryForObject("SELECT method FROM billing.payment WHERE id = ?", String.class,
                created.id())).isEqualTo("BANK_TRANSFER");
        assertThat(queue).extracting("paymentId").contains(created.id());
        org.mockito.Mockito.verifyNoInteractions(outbox);
    }

    @Test
    @DisplayName("quản lý chỉ ghi nhận doanh thu sau khi duyệt; từ chối thì giữ hóa đơn chưa thu")
    void managerReviewControlsBankTransferSettlement() {
        Invoice approvedInvoice = unpaidInvoice();
        PaymentResponse approvedRequest = paymentService.requestBankTransfer(approvedInvoice.getId());
        PaymentResponse approved = paymentService.reviewBankTransfer(approvedRequest.id(), true);

        assertThat(approved.status()).isEqualTo("SUCCEEDED");
        assertThat(invoiceStatus(approvedInvoice.getId())).isEqualTo("PAID");
        org.mockito.Mockito.verify(outbox).record(any());

        Invoice rejectedInvoice = unpaidInvoice();
        PaymentResponse rejectedRequest = paymentService.requestBankTransfer(rejectedInvoice.getId());
        PaymentResponse rejected = paymentService.reviewBankTransfer(rejectedRequest.id(), false);

        assertThat(rejected.status()).isEqualTo("FAILED");
        assertThat(invoiceStatus(rejectedInvoice.getId())).isEqualTo("UNPAID");
    }

    @Test
    @DisplayName("gửi yêu cầu chuyển khoản lặp không tạo payment trùng; từ chối cho phép báo lại")
    void repeatedBankTransferRequestDoesNotCreateDuplicate() {
        Invoice invoice = unpaidInvoice();
        PaymentResponse first = paymentService.requestBankTransfer(invoice.getId());
        PaymentResponse repeated = paymentService.requestBankTransfer(invoice.getId());

        assertThat(repeated.id()).isEqualTo(first.id());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM billing.payment WHERE invoice_id = ?",
                Long.class, invoice.getId())).isEqualTo(1L);

        paymentService.reviewBankTransfer(first.id(), false);
        PaymentResponse retry = paymentService.requestBankTransfer(invoice.getId());
        assertThat(retry.id()).isNotEqualTo(first.id());
        assertThat(retry.status()).isEqualTo("PENDING");
    }

    @Test
    void walletReportRemainsPendingAndCannotBeRelabeledBeforeManagerReview() {
        Invoice invoice = unpaidInvoice();
        PaymentResponse transfer = paymentService.requestBankTransfer(invoice.getId(), BankTransferChannel.MOMO_WALLET);

        assertThat(transfer.status()).isEqualTo("PENDING");
        assertThat(invoiceStatus(invoice.getId())).isEqualTo("UNPAID");
        assertThat(paymentService.pendingBankTransfers()).anySatisfy(request -> {
            assertThat(request.paymentId()).isEqualTo(transfer.id());
            assertThat(request.transferChannel()).isEqualTo(BankTransferChannel.MOMO_WALLET);
        });
        assertThatThrownBy(() -> paymentService.requestBankTransfer(invoice.getId(), BankTransferChannel.BANK))
                .isInstanceOf(ApiException.class).hasMessageContaining("phương thức khác");
        assertThat(paymentService.requestBankTransfer(invoice.getId(), BankTransferChannel.MOMO_WALLET).id())
                .isEqualTo(transfer.id());
        assertThat(paymentService.reviewBankTransfer(transfer.id(), true).status()).isEqualTo("SUCCEEDED");
        assertThat(invoiceStatus(invoice.getId())).isEqualTo("PAID");
    }

    // ------------------------------------------------------- Huy hoa don (Critical vong 2)

    /**
     * Duong mat tien day du, chay tren DB that: cu dan dang mo tab MoMo voi mot payUrl con song
     * thi quan ly bam huy hoa don. payUrl do MoMo van nhan tra cho toi khi don het han. Neu viec huy khong
     * giet don dang treo, cu dan bam tra -> IPN ve -> hoa don CANCELLED bi lat thanh PAID.
     */
    @Test
    @DisplayName("C: huy hoa don giet don MoMo dang treo; tien ve sau do KHONG lat CANCELLED thanh PAID")
    void cancelInvoice_killsHangingMomoOrder() {
        Invoice inv = unpaidInvoice();
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenReturn(new PaymentGateway.CreateResult("https://momo.vn/pay/treo", "{}"));
        assertThat(checkout.startMoMo(inv.getId()).payUrl()).isEqualTo("https://momo.vn/pay/treo");

        invoiceService.update(inv.getId(), new UpdateInvoiceRequest(null, null, null, "CANCELLED"));

        var rows = paymentsOfInvoice(inv.getId());
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0))
                .as("payUrl da phat ra van song o MoMo: khong giet don la de nguyen cua thu tien")
                .containsEntry("status", "FAILED");
        assertThat(invoiceStatus(inv.getId())).isEqualTo("CANCELLED");

        // Cu dan bam tra o tab cu truoc khi don kip chet o MoMo -> tien tru that -> IPN ve.
        String orderId = (String) rows.get(0).get("our_order_id");
        when(momo.verifyIpn(any()))
                .thenReturn(new PaymentGateway.MoMoResult(true, 0, "TXN-TREO", 500_000, "{}"));
        paymentService.handleIpn(Map.of("orderId", orderId));

        assertThat(invoiceStatus(inv.getId()))
                .as("hoa don da huy khong duoc quay lai bat ky trang thai nao khac, nhat la PAID")
                .isEqualTo("CANCELLED");
    }

    // ---------------------------------------------------------------- I1 (vong 2)

    /**
     * Thu tay MOT PHAN la luong duoc ho tro: RecordPaymentRequest chi rang buoc @Positive va
     * settleInvoiceIfFullyPaid chi chot PAID khi cong don du. Don MoMo tao sau do ma van lay
     * totalAmount thi tong thu vuot qua so phai thu — thu thua tien cua cu dan.
     */
    @Test
    @DisplayName("I1: da thu tay 200k tren hoa don 500k -> don MoMo la 300k (phan con no), khong phai 500k")
    void momoOrder_onlyCoversRemainingDue() {
        Invoice inv = unpaidInvoice();                                        // 500_000
        paymentService.recordManual(inv.getId(), new RecordPaymentRequest(200_000));
        assertThat(invoiceStatus(inv.getId())).isEqualTo("UNPAID");        // thu chua du

        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenReturn(new PaymentGateway.CreateResult("https://momo.vn/pay/con-no", "{}"));

        checkout.startMoMo(inv.getId());

        org.mockito.Mockito.verify(momo).createPayment(anyString(), eq(300_000L), anyString());
        var pendingMomoRow = paymentsOfInvoice(inv.getId()).stream()
                .filter(r -> "PENDING".equals(r.get("status"))).toList();
        assertThat(pendingMomoRow).hasSize(1);
        assertThat(pendingMomoRow.get(0))
                .as("settle so khop r.amount() voi p.getAmount(); ghi sai so o day la ghi sai ca "
                        + "so tien se bi tru cua cu dan")
                .containsEntry("amount", 300_000L);
    }

    // ---------------------------------------------------------------- I2

    @Test
    @DisplayName("I2: MoMo loi khi tao don -> 502, nhung hang PENDING DA COMMIT va van con trong DB")
    void momoError_keepsCommittedPendingRow() {
        Invoice inv = unpaidInvoice();
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenThrow(new RuntimeException("timeout doc response cua MoMo"));

        assertThatThrownBy(() -> checkout.startMoMo(inv.getId()))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY));

        var rows = paymentsOfInvoice(inv.getId());
        assertThat(rows)
                .as("MoMo co the DA tao don du response timeout: mat hang nay la mat luon dau vet "
                        + "de khop IPN ve sau — tien tru cua khach ma he thong khong biet")
                .hasSize(1);
        assertThat(rows.get(0).get("status")).isEqualTo("PENDING");
        assertThat(rows.get(0).get("our_order_id")).isNotNull();
    }

    // ---------------------------------------------------------------- I4

    @Test
    @DisplayName("I4: MoMo loi khi tao don -> hoa don khong duoc ket lai o PROCESSING")
    void momoError_invoiceDoesNotStayProcessing() {
        Invoice inv = unpaidInvoice();
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenThrow(new RuntimeException("timeout doc response cua MoMo"));

        assertThatThrownBy(() -> checkout.startMoMo(inv.getId())).isInstanceOf(ApiException.class);

        assertThat(invoiceStatus(inv.getId()))
                .as("nhip 1 da COMMIT PROCESSING; khong ai go thi hoa don ket vinh vien — QuaHanJob "
                        + "chi quet UNPAID nen no cung khong bao gio thanh OVERDUE")
                .isEqualTo("UNPAID");
    }

    // ---------------------------------------------------------------- I1

    @Test
    @DisplayName("I1: don cu con PENDING (hang truoc V6, expires_at NULL) phai nhuong cho duoc cho don moi")
    void oldOrderWithoutExpiry_stillYields() {
        Invoice inv = unpaidInvoice();
        String oldOrderId = "ORD-CU-" + System.nanoTime();
        // Hang co truoc V6: expires_at NULL -> stillValid() false -> di thang vao nhanh "nhuong cho".
        jdbc.update("INSERT INTO billing.payment (id, invoice_id, amount, method, status, our_order_id, "
                        + "created_at) VALUES (?, ?, ?, 'MOMO', 'PENDING', ?, now())",
                UUID.randomUUID(), inv.getId(), 500_000L, oldOrderId);
        // 1005 = URL/QR đã hết hạn, resultCode cuối cùng theo danh sách MoMo nên có thể mở đơn mới.
        when(momo.queryStatus(oldOrderId))
                .thenReturn(new PaymentGateway.MoMoResult(true, 1005, null, 500_000, "{}"));
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenReturn(new PaymentGateway.CreateResult("https://momo.vn/pay/moi", "{}"));

        PayResponse res = checkout.startMoMo(inv.getId());

        assertThat(res.payUrl()).isEqualTo("https://momo.vn/pay/moi");
        var rows = paymentsOfInvoice(inv.getId());
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0))
                .as("don cu phai duoc danh FAILED va UPDATE do phai xuong DB TRUOC khi INSERT don moi; "
                        + "neu de Hibernate tu xep thu tu thi insertions chay truoc updates -> dinh "
                        + "partial index payment_mot_don_cho_moi_hoa_don -> 409")
                .containsEntry("our_order_id", oldOrderId)
                .containsEntry("status", "FAILED");
        assertThat(rows.get(1)).containsEntry("status", "PENDING")
                .containsEntry("pay_url", "https://momo.vn/pay/moi");
    }

    // ---------------------------------------------------------------- I3

    @Test
    @DisplayName("I3: hai luong cung goi startMoMo -> khong ai nhan payUrl cua mot don khong con PENDING")
    void twoThreadsSameStartMoMo() throws Exception {
        Invoice inv = unpaidInvoice();
        when(momo.queryStatus(anyString()))
                .thenReturn(new PaymentGateway.MoMoResult(true, 1000, null, 500_000, "{}"));
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenAnswer(a -> new PaymentGateway.CreateResult(
                        "https://momo.vn/pay/" + a.getArgument(0), "{}"));

        var start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Callable<Object> call = () -> {
            start.await();
            try {
                return checkout.startMoMo(inv.getId());
            } catch (RuntimeException e) {
                return e;
            }
        };
        Future<Object> f1 = pool.submit(call);
        Future<Object> f2 = pool.submit(call);
        start.countDown();
        List<Object> results = List.of(f1.get(30, TimeUnit.SECONDS), f2.get(30, TimeUnit.SECONDS));
        pool.shutdown();
        assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();

        // Bat bien quan trong hon ket qua cua cuoc dua (thu tu hai luong khong the ep cho on dinh):
        // hoa don chi duoc co DUNG MOT don PENDING, va payUrl nao da phat ra thi phai tro toi
        // chinh don PENDING do. Mot payUrl tro toi don da FAILED la mot cua tra tien ma IPN ve
        // se khong chot duoc.
        var pending = paymentsOfInvoice(inv.getId()).stream()
                .filter(r -> "PENDING".equals(r.get("status"))).toList();
        assertThat(pending).hasSize(1);
        for (Object result : results) {
            if (result instanceof PayResponse res) {
                assertThat(res.payUrl())
                        .as("payUrl phat ra phai la cua don dang PENDING, khong phai cua don da chet")
                        .isEqualTo(pending.get(0).get("pay_url"));
            } else {
                assertThat(result)
                        .as("nguoi thua phai nhan loi ro rang (409 hoac vi pham rang buoc -> 409 o "
                                + "ApiExceptionHandler), khong phai mot payUrl vo dung")
                        .isInstanceOfAny(ApiException.class, DataIntegrityViolationException.class);
            }
        }
    }

    @Test
    @DisplayName("I3: F5 dung luc nhip 2 dang goi MoMo -> khong ai cuop cho, khong ai nhan payUrl cua don da chet")
    void refreshDuringStep2() throws Exception {
        Invoice inv = unpaidInvoice();
        var callingMomo = new CountDownLatch(1);
        var refreshDone = new CountDownLatch(1);
        // CHI luong thu nhat ket o nhip 2 (goi mang) cho toi khi luong F5 chay xong: tai hien
        // dung cua so ma don da COMMIT PENDING nhung CHUA co pay_url.
        var firstCall = new java.util.concurrent.atomic.AtomicBoolean(true);
        when(momo.createPayment(anyString(), anyLong(), anyString())).thenAnswer(a -> {
            if (firstCall.getAndSet(false)) {
                callingMomo.countDown();
                assertThat(refreshDone.await(30, TimeUnit.SECONDS)).isTrue();
            }
            return new PaymentGateway.CreateResult("https://momo.vn/pay/" + a.getArgument(0), "{}");
        });
        // MoMo chưa kịp nhận orderId -> 42 (không tìm thấy) là mã CHƯA cuối cùng theo tài liệu.
        // Không được đánh FAILED và tạo đơn khác trong khi request /create đầu còn chạy.
        when(momo.queryStatus(anyString()))
                .thenReturn(new PaymentGateway.MoMoResult(true, 42, null, 500_000, "{}"));

        ExecutorService pool = Executors.newSingleThreadExecutor();
        Future<Object> thread1 = pool.submit(() -> {
            try {
                return checkout.startMoMo(inv.getId());
            } catch (RuntimeException e) {
                return e;
            }
        });
        assertThat(callingMomo.await(30, TimeUnit.SECONDS)).isTrue();

        Object refreshResult;
        try {
            refreshResult = checkout.startMoMo(inv.getId());
        } catch (RuntimeException e) {
            refreshResult = e;
        }
        refreshDone.countDown();
        Object thread1Result = thread1.get(30, TimeUnit.SECONDS);
        pool.shutdown();

        var pending = paymentsOfInvoice(inv.getId()).stream()
                .filter(r -> "PENDING".equals(r.get("status"))).toList();
        assertThat(pending).hasSize(1);
        assertThat(pending.get(0).get("pay_url")).isNotNull();
        for (Object result : List.of(thread1Result, refreshResult)) {
            if (result instanceof PayResponse res) {
                assertThat(res.payUrl())
                        .as("MoMo DA tao don that cho payUrl nay; phat no ra trong khi hang tuong ung "
                                + "khong con PENDING la mo mot cua tra tien ma IPN ve khong chot duoc")
                        .isEqualTo(pending.get(0).get("pay_url"));
            } else {
                assertThat(result).isInstanceOfAny(ApiException.class, DataIntegrityViolationException.class);
            }
        }
        // Minor 1 (vong 3) — luong THUA nem 409 o nhip 3 va chay nhanh "go hoa don khoi PROCESSING".
        // Nhung PROCESSING tren hoa don nay la cua luong KIA, va don do co payUrl con song. Go no
        // di la de cu dan cam mot payUrl hop le tren mot hoa don hien UNPAID/OVERDUE: tra vao do
        // thi IPN roi vao nhanh "payment khong con PENDING" — tien ve ma khong chot duoc.
        assertThat(invoiceStatus(inv.getId()))
                .as("con mot don MoMo con han thi hoa don phai o PROCESSING, bat ke luong nao vua that bai")
                .isEqualTo("PROCESSING");
    }

    /**
     * Truy van cua vong quet don hoa don ket PROCESSING. Phai chay tren DB that: no la mot subquery
     * {@code not exists} bac ngang giua hai entity KHONG co association nao noi voi nhau, va no
     * dua vao viec so sanh voi {@code expires_at} NULL (moi hang payment co truoc V6) cho ra
     * "khong con don song" chu khong phai "con song".
     */
    @Test
    @DisplayName("I2: chi hoa don PROCESSING khong con don MoMo con han moi bi quet, don con han thi khong")
    void sweepFindsOnlyStuckInvoices() {
        Invoice abandoned = unpaidInvoice();
        Invoice beingPaid = unpaidInvoice();
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenAnswer(a -> new PaymentGateway.CreateResult("https://momo.vn/pay/" + a.getArgument(0), "{}"));
        checkout.startMoMo(abandoned.getId());
        checkout.startMoMo(beingPaid.getId());
        assertThat(invoiceStatus(abandoned.getId())).isEqualTo("PROCESSING");
        assertThat(invoiceStatus(beingPaid.getId())).isEqualTo("PROCESSING");

        // Cu dan mo trang MoMo roi dong tab: khong IPN, khong quay lai. Don het han tai cho.
        jdbc.update("UPDATE billing.payment SET expires_at = now() - interval '1 minute' "
                + "WHERE invoice_id = ?", abandoned.getId());

        assertThat(invoices.findProcessingWithNoLiveMomoOrder(java.time.Instant.now()))
                .extracting(Invoice::getId)
                .contains(abandoned.getId())
                .doesNotContain(beingPaid.getId());

        paymentService.releaseInvoiceFromProcessing(abandoned.getId());
        assertThat(invoiceStatus(abandoned.getId())).isEqualTo("UNPAID");
        assertThat(invoiceStatus(beingPaid.getId())).isEqualTo("PROCESSING");
    }

    @Test
    @DisplayName("duong thanh cong: payUrl duoc ghi, hoa don PROCESSING, dung mot don PENDING")
    void happyPath() {
        Invoice inv = unpaidInvoice();
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenReturn(new PaymentGateway.CreateResult("https://momo.vn/pay/ok", "{}"));

        assertThat(checkout.startMoMo(inv.getId()).payUrl()).isEqualTo("https://momo.vn/pay/ok");

        var rows = paymentsOfInvoice(inv.getId());
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).containsEntry("status", "PENDING")
                .containsEntry("pay_url", "https://momo.vn/pay/ok");
        assertThat(invoiceStatus(inv.getId())).isEqualTo("PROCESSING");
        // F5 ngay sau do: tai dung don cu, khong goi MoMo lan hai (LOP 2 tren DB that).
        assertThat(checkout.startMoMo(inv.getId()).payUrl()).isEqualTo("https://momo.vn/pay/ok");
        org.mockito.Mockito.verify(momo, org.mockito.Mockito.times(1))
                .createPayment(anyString(), anyLong(), any());
    }

    // ------------------------------------------------- Critical 1 (vong cuoi)

    /**
     * Cua so rong dung bang MOT vong goi MoMo, va no la thu ma "mo 3 tab / F5 lien tuc" tao ra.
     *
     * <p>Luong A commit hang PENDING roi di goi {@code /create}. Luong B doc dung hang do — pay_url
     * con NULL nen {@code stillValid()} false — roi vao {@code /query}. Trong luc B cho MoMo tra loi, A
     * ghi xong payUrl va da tra cho trinh duyet. Ket qua 1000 cua B chua phai that bai cuoi cung;
     * B phai giu don PENDING va tu choi mo them don.
     *
     * <p>Neu B danh FAILED don A theo anh chup cu roi mo don thu hai, hai link co the cung thu
     * tien. Test nay dam bao chi co mot don PENDING va khong co lan /create thu hai.
     *
     * <p>{@code verify(momo, times(1)).createPayment(...)} la assert quan trong nhat o day: chinh
     * viec khong test nao khang dinh no la ly do loi nay lot qua ca vong review truoc.
     */
    @Test
    @DisplayName("C1: don A vua kip con han giua chung -> B KHONG duoc giet no de mo don thu hai")
    void doesNotKillOrderThatJustRenewed() throws Exception {
        Invoice inv = unpaidInvoice();
        var aCallingCreate = new CountDownLatch(1);
        var bEnteredQuery = new CountDownLatch(1);
        var aReturnedPayUrl = new CountDownLatch(1);

        // Chi lan goi DAU cho: do la luong A, va no phai ket lai o nhip 2 du lau de B kip doc hang
        // PENDING chua co pay_url. Lan goi thu hai (neu co) la chinh cai loi dang duoc bat.
        var firstCall = new java.util.concurrent.atomic.AtomicBoolean(true);
        when(momo.createPayment(anyString(), anyLong(), anyString())).thenAnswer(a -> {
            if (firstCall.getAndSet(false)) {
                aCallingCreate.countDown();
                assertThat(bEnteredQuery.await(30, TimeUnit.SECONDS)).isTrue();
            }
            return new PaymentGateway.CreateResult("https://momo.vn/pay/" + a.getArgument(0), "{}");
        });
        // B hoi trang thai don cu o nhip 0b. Ket lai o day cho toi khi A da commit payUrl.
        // 1000 = "cho nguoi dung", khong phai resultCode that bai cuoi cung.
        when(momo.queryStatus(anyString())).thenAnswer(a -> {
            bEnteredQuery.countDown();
            assertThat(aReturnedPayUrl.await(30, TimeUnit.SECONDS)).isTrue();
            return new PaymentGateway.MoMoResult(true, 1000, null, 500_000, "{}");
        });

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Object> fA = pool.submit(() -> {
                try { return checkout.startMoMo(inv.getId()); } catch (RuntimeException e) { return e; }
            });
            assertThat(aCallingCreate.await(30, TimeUnit.SECONDS)).isTrue();

            Future<Object> fB = pool.submit(() -> {
                try { return checkout.startMoMo(inv.getId()); } catch (RuntimeException e) { return e; }
            });
            assertThat(bEnteredQuery.await(30, TimeUnit.SECONDS)).isTrue();

            Object resultA = fA.get(30, TimeUnit.SECONDS);
            aReturnedPayUrl.countDown();
            Object resultB = fB.get(30, TimeUnit.SECONDS);

            assertThat(resultA)
                    .as("A di truoc va khong ai chen ngang no: A phai nhan duoc payUrl")
                    .isInstanceOf(PayResponse.class);
            String payUrlA = ((PayResponse) resultA).payUrl();

            org.mockito.Mockito.verify(momo, org.mockito.Mockito.times(1))
                    .createPayment(anyString(), anyLong(), anyString());

            var pending = paymentsOfInvoice(inv.getId()).stream()
                    .filter(r -> "PENDING".equals(r.get("status"))).toList();
            assertThat(pending).hasSize(1);
            assertThat(pending.get(0))
                    .as("payUrl da o trong tay cu dan roi: danh FAILED hang cua no la mo them mot "
                            + "cua tra tien ma IPN ve khong chot duoc")
                    .containsEntry("pay_url", payUrlA);

            assertThat(resultB).isInstanceOf(ApiException.class);
            assertThat(((ApiException) resultB).getStatus()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(invoiceStatus(inv.getId())).isEqualTo("PROCESSING");
        } finally {
            aReturnedPayUrl.countDown();
            bEnteredQuery.countDown();
            pool.shutdownNow();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    // ------------------------------------------------- I3 (vong cuoi): /query ngoai transaction

    /**
     * Duong xac nhan (/billing/return) nay cu dan cham toi duoc. Truoc day no doc hang payment CO
     * KHOA roi moi goi {@code /query} — ca hai trong CUNG mot {@code @Transactional}. Mot /query
     * cham giu khoa hang do suot thoi gian cho, chan MOI IPN cua chinh don do, va voi pool 10
     * connection thi vai request nhu vay la du lam dung ca billing-service.
     *
     * <p>Test do dung dieu do tren DB that: trong khi mot lan xac nhan dang ket o /query, mot IPN
     * cua CHINH don do phai chot duoc ngay. Neu khoa con bi giu, {@code ipnFuture.get(...)} het gio.
     */
    @Test
    @DisplayName("I3: dang hoi MoMo /query thi IPN cua chinh don do van chot duoc (khong ai giu khoa)")
    void queryDoesNotHoldPaymentLock() throws Exception {
        Invoice inv = unpaidInvoice();
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenReturn(new PaymentGateway.CreateResult("https://momo.vn/pay/xn", "{}"));
        checkout.startMoMo(inv.getId());
        String orderId = (String) paymentsOfInvoice(inv.getId()).get(0).get("our_order_id");

        var queryingMomo = new CountDownLatch(1);
        var ipnDone = new CountDownLatch(1);
        when(momo.queryStatus(orderId)).thenAnswer(a -> {
            queryingMomo.countDown();
            assertThat(ipnDone.await(30, TimeUnit.SECONDS)).isTrue();
            return new PaymentGateway.MoMoResult(true, 1000, null, 500_000, "{}");
        });
        when(momo.verifyIpn(any()))
                .thenReturn(new PaymentGateway.MoMoResult(true, 0, "TXN-XN", 500_000, "{}"));

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> confirmFuture = pool.submit(() -> checkout.confirm(orderId));
            assertThat(queryingMomo.await(30, TimeUnit.SECONDS)).isTrue();

            Future<?> ipnFuture = pool.submit(() -> {
                paymentService.handleIpn(Map.of("orderId", orderId, "amount", "500000"));
                return null;
            });
            try {
                ipnFuture.get(10, TimeUnit.SECONDS);
            } catch (java.util.concurrent.TimeoutException e) {
                org.assertj.core.api.Assertions.fail(
                        "IPN bi chan: loi goi /query dang giu khoa hang payment trong transaction. "
                                + "Mot /query cham se chan moi IPN cua don do va lam can pool ket noi.");
            }
            ipnDone.countDown();
            confirmFuture.get(30, TimeUnit.SECONDS);

            assertThat(paymentsOfInvoice(inv.getId()).get(0)).containsEntry("status", "SUCCEEDED");
            assertThat(invoiceStatus(inv.getId())).isEqualTo("PAID");
        } finally {
            ipnDone.countDown();
            pool.shutdownNow();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    // ------------------------------------------------- I7 (vong cuoi): payUrl null

    /**
     * MoMo bao loi NGHIEP VU trong body voi HTTP 200 (so tien duoi muc toi thieu la duong co that:
     * reserveOrder tao don theo PHAN CON NO, nen mot phan du nho sau khi da thu tay mot phan roi
     * xuong duoi muc do). Truoc day cai do di tiep thanh payUrl null, duoc LUU vao payment va tra
     * ve voi HTTP 200 — roi lop idempotency cache lai chinh cai null do.
     */
    @Test
    @DisplayName("I7: MoMo tra ve khong co payUrl -> 502, KHONG luu payUrl null, KHONG tra 200")
    void nullPayUrl_neverSucceeds() {
        Invoice inv = unpaidInvoice();
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenReturn(new PaymentGateway.CreateResult(null, "{\"resultCode\":11,\"message\":\"so tien khong hop le\"}"));

        assertThatThrownBy(() -> checkout.startMoMo(inv.getId()))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY));

        assertThat(paymentsOfInvoice(inv.getId()).get(0))
                .as("payUrl null khong duoc luu: no se duoc tra ve nhu thanh cong o lan F5 sau")
                .containsEntry("pay_url", null);
        assertThat(invoiceStatus(inv.getId()))
                .as("nhip 1 da COMMIT PROCESSING; khong go thi hoa don ket vinh vien")
                .isEqualTo("UNPAID");
    }

    // ------------------------------- Khoa hang hoa don o update() va reserveOrder() (vong nay)

    /**
     * Giu luong "chot tien" lai NGAY SAU khi no da khoa hang hoa don va dat PAID + ghi
     * payment.received, nhung TRUOC khi commit. Doi lai:
     *
     * <ul>
     *   <li>{@code settleInvoiceIfFullyPaid} goi {@code outbox.record(...)} ngay sau
     *       {@code inv.setStatus("PAID")}, tuc la ben trong transaction va sau khi khoa hang hoa
     *       don da nam trong tay — dung diem hen can thiet;</li>
     *   <li>ngu MOT KHOANG CO DINH chu khong doi latch: khoang do phai du dai de luong kia chay
     *       TRON VEN neu khong co gi chan no. Neu duong kia doc hoa don CO KHOA thi no ket lai o
     *       chinh phep doc va latch/sleep nay thanh mot may do khoa.</li>
     * </ul>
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
     * Khe cuoi cung cua ho "doc hoa don khong khoa roi ghi": {@code InvoiceService.update}.
     *
     * <p>Vong truoc da bat no khoa hang PAYMENT truoc (thu tu co dinh §5b), nhung hang HOA DON
     * van doc bang {@code findById} khong khoa. Khi hoa don KHONG co don MoMo dang cho, phep doc
     * co khoa kia khong tra ve gi ca — tuc la lenh huy khong giu bat ky khoa nao — va toan bo
     * quyet dinh "hoa don con UNPAID nen huy duoc" dua tren mot anh chup co the da cu.
     *
     * <p>Kich ban o day la duong ngan nhat toi ket cuc do: ke toan thu tien mat (mot duong CHOT
     * PAID that su, di qua {@code settleInvoiceIfFullyPaid} va phat {@code payment.received}) trong khi
     * quan tri bam huy. Khong khoa: lenh huy doc thay UNPAID, quyet dinh huy, roi {@code UPDATE}
     * cua no xep hang sau luong thu tien va DAP CANCELLED len mot hoa don vua thanh PAID.
     * Ket cuc: tien da nhan, su kien da phat, hoa don hien "da huy" — tien mat dau.
     *
     * <p>Chu y vi sao khong dung IPN lam luong chot tien o day: IPN doc hang payment CO KHOA
     * ({@code findByOurOrderIdForUpdate}), va lenh huy cung doi dung hang do qua
     * {@code findPendingMoMoForUpdate}, nen hai duong da bi khoa payment xep hang san — test do
     * XANH ca khi chua sua. Cua so that su nam o dung cho hoa don KHONG co don MoMo dang cho.
     */
    @Test
    @DisplayName("huy hoa don dung luc tien dang duoc chot -> KHONG duoc dap CANCELLED len hoa don da PAID")
    void cancel_doesNotOverwriteJustPaidInvoice() throws Exception {
        Invoice inv = unpaidInvoice();                                    // 500_000, khong co don MoMo
        CountDownLatch dangChotTien = blockBeforePaymentCommit();

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<Throwable> luongThuTien = pool.submit(() -> {
                try {
                    paymentService.recordManual(inv.getId(), new RecordPaymentRequest(500_000));
                    return null;
                } catch (RuntimeException e) {
                    return e;
                }
            });
            assertThat(dangChotTien.await(30, TimeUnit.SECONDS)).isTrue();

            Object ketQuaHuy;
            try {
                ketQuaHuy = invoiceService.update(inv.getId(),
                        new UpdateInvoiceRequest(null, null, null, "CANCELLED"));
            } catch (RuntimeException e) {
                ketQuaHuy = e;
            }
            assertThat(luongThuTien.get(30, TimeUnit.SECONDS)).isNull();

            // Tien DA nhan va su kien DA phat — do la nua dau cua ket cuc xau.
            assertThat(paymentsOfInvoice(inv.getId()))
                    .hasSize(1)
                    .allSatisfy(r -> assertThat(r).containsEntry("status", "SUCCEEDED"));
            org.mockito.Mockito.verify(outbox).record(any());

            // Nua sau khong duoc phep xay ra.
            assertThat(invoiceStatus(inv.getId()))
                    .as("tien da nhan + payment.received da phat: hoa don KHONG duoc hien CANCELLED")
                    .isEqualTo("PAID");
            assertThat(ketQuaHuy)
                    .as("hoa don da PAID thi lenh huy phai bi tu choi, khong duoc am tham thanh cong")
                    .isInstanceOf(ApiException.class);
            assertThat(((ApiException) ketQuaHuy).getStatus()).isEqualTo(HttpStatus.CONFLICT);
        } finally {
            pool.shutdownNow();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    /**
     * Cung mot khe, tren duong con lai: {@code PaymentService.reserveOrder}.
     *
     * <p>Guard {@code cannotCollect(inv)} la thu duy nhat chan viec mo them mot cua thu tien tren
     * hoa don da PAID/CANCELLED, va no doc hoa don bang {@code findById} khong khoa. Trong khi ke
     * toan dang chot 500_000 tien mat (chua commit), luong startMoMo doc ban cu thay UNPAID, cong
     * {@code totalCollected} ra 0 -> con no 500_000, mo mot don MoMo PENDING 500_000 va DAP PROCESSING
     * len hoa don vua thanh PAID.
     *
     * <p>Ket cuc: hoa don da thu du tien nhung mang mot payUrl con song trong tay cu dan — bam vao
     * la tru tien lan hai, va IPN ve se roi vao nhanh "payment khong con PENDING"/"hoa don da PAID"
     * chi de lai mot dong log.
     */
    @Test
    @DisplayName("dat cho don MoMo dung luc tien dang duoc chot -> KHONG duoc mo don tren hoa don da PAID")
    void reserveOrder_doesNotOpenPaymentOnJustPaidInvoice() throws Exception {
        Invoice inv = unpaidInvoice();                                    // 500_000, khong co don MoMo
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenAnswer(a -> new PaymentGateway.CreateResult("https://momo.vn/pay/" + a.getArgument(0), "{}"));
        CountDownLatch dangChotTien = blockBeforePaymentCommit();

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<Throwable> luongThuTien = pool.submit(() -> {
                try {
                    paymentService.recordManual(inv.getId(), new RecordPaymentRequest(500_000));
                    return null;
                } catch (RuntimeException e) {
                    return e;
                }
            });
            assertThat(dangChotTien.await(30, TimeUnit.SECONDS)).isTrue();

            Object ketQuaMoDon;
            try {
                ketQuaMoDon = checkout.startMoMo(inv.getId());
            } catch (RuntimeException e) {
                ketQuaMoDon = e;
            }
            assertThat(luongThuTien.get(30, TimeUnit.SECONDS)).isNull();

            assertThat(invoiceStatus(inv.getId()))
                    .as("hoa don da thu du tien khong duoc quay lai PROCESSING")
                    .isEqualTo("PAID");
            assertThat(paymentsOfInvoice(inv.getId()))
                    .as("mot don MoMo PENDING tren hoa don da PAID la mot cua tru tien lan hai")
                    .hasSize(1)
                    .allSatisfy(r -> assertThat(r).containsEntry("status", "SUCCEEDED"));
            assertThat(ketQuaMoDon)
                    .as("hoa don da PAID thi khong con gi de tra: phai tu choi ro rang")
                    .isInstanceOf(ApiException.class);
            assertThat(((ApiException) ketQuaMoDon).getStatus()).isEqualTo(HttpStatus.CONFLICT);
        } finally {
            pool.shutdownNow();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }
}
