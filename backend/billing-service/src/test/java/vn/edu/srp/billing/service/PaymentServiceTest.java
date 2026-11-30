package vn.edu.srp.billing.service;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.*;
import org.springframework.http.HttpStatus;
import vn.edu.srp.billing.dto.RecordPaymentRequest;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.event.BillingEvent;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.MoMoCheckoutPersistenceTest;
import vn.edu.srp.billing.client.MoMoGateway;
import vn.edu.srp.billing.entity.Payment;
import vn.edu.srp.billing.client.PaymentGateway;
import vn.edu.srp.billing.repository.PaymentRepository;

class PaymentServiceTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);
    PaymentIpnLogWriter ipnLogWriter = mock(PaymentIpnLogWriter.class);
    // MoMoGateway chua can o day; truyen null vi luong thu cong khong dung.
    PaymentService service = new PaymentService(invoices, payments, outbox, null, new com.fasterxml.jackson.databind.ObjectMapper(), ipnLogWriter);

    ListAppender<ILoggingEvent> logAppender;
    ch.qos.logback.classic.Logger serviceLogger =
            (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(PaymentService.class);

    @BeforeEach
    void startLog() {
        logAppender = new ListAppender<>();
        logAppender.start();
        serviceLogger.addAppender(logAppender);
    }

    @AfterEach
    void stopLog() {
        serviceLogger.detachAppender(logAppender);
    }

    Invoice unpaid(long total) {
        Invoice i = new Invoice("INV-2026-0001","A1-101","2026-09","UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(15), total, null);
        return i;
    }

    /** Hoa don da qua nhip 1 cua startMoMo: dang cho MoMo tra loi. */
    Invoice processingInvoice(long total, LocalDate dueDate) {
        return new Invoice("INV-2026-0002", "A1-102", "2026-09", "PROCESSING",
                LocalDate.now().minusDays(20), dueDate, total, null);
    }

    @Test @DisplayName("cư dân báo chuyển khoản chỉ tạo BANK_TRANSFER PENDING, chưa đánh dấu đã thu")
    void bankTransferRequestWaitsForManagerReview() {
        Invoice inv = unpaid(420_000);
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));
        when(payments.findPendingMoMoForUpdate(inv.getId())).thenReturn(Optional.empty());
        when(payments.findPendingBankTransferForUpdate(inv.getId())).thenReturn(Optional.empty());
        when(payments.findPendingMoMo(inv.getId())).thenReturn(Optional.empty());
        when(payments.findPendingBankTransfer(inv.getId())).thenReturn(Optional.empty());
        when(payments.findByInvoiceIdAndStatus(inv.getId(), "SUCCEEDED")).thenReturn(List.of());
        when(payments.save(any(Payment.class))).thenAnswer(a -> a.getArgument(0));

        var result = service.requestBankTransfer(inv.getId());

        assertThat(result.method()).isEqualTo("BANK_TRANSFER");
        assertThat(result.status()).isEqualTo("PENDING");
        assertThat(result.amount()).isEqualTo(420_000);
        assertThat(inv.getStatus()).isEqualTo("UNPAID");
        verify(outbox, never()).record(any());
    }

    @Test @DisplayName("bấm báo đã chuyển nhiều lần không tạo yêu cầu chuyển khoản thứ hai")
    void bankTransferRequestReusesPendingRequest() {
        Invoice inv = unpaid(420_000);
        Payment pending = new Payment(inv.getId(), 420_000, "BANK_TRANSFER", "PENDING", null);
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));
        when(payments.findPendingMoMoForUpdate(inv.getId())).thenReturn(Optional.empty());
        when(payments.findPendingBankTransferForUpdate(inv.getId())).thenReturn(Optional.of(pending));
        when(payments.findPendingMoMo(inv.getId())).thenReturn(Optional.empty());
        when(payments.findPendingBankTransfer(inv.getId())).thenReturn(Optional.of(pending));

        var result = service.requestBankTransfer(inv.getId());

        assertThat(result.id()).isEqualTo(pending.getId());
        verify(payments, never()).save(any(Payment.class));
    }

    @Test @DisplayName("quản lý duyệt khoản chuyển đủ tiền thì mới chốt PAID và phát sự kiện")
    void reviewBankTransferApprovalSettlesInvoice() {
        Invoice inv = unpaid(420_000);
        Payment pending = new Payment(inv.getId(), 420_000, "BANK_TRANSFER", "PENDING", null);
        when(payments.findByIdForUpdate(pending.getId())).thenReturn(Optional.of(pending));
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));
        when(payments.findByInvoiceIdAndStatus(inv.getId(), "SUCCEEDED"))
                .thenAnswer(a -> "SUCCEEDED".equals(pending.getStatus()) ? List.of(pending) : List.of());

        var result = service.reviewBankTransfer(pending.getId(), true);

        assertThat(result.status()).isEqualTo("SUCCEEDED");
        assertThat(pending.getPaidAt()).isNotNull();
        assertThat(inv.getStatus()).isEqualTo("PAID");
        verify(outbox).record(any(BillingEvent.class));
    }

    @Test @DisplayName("quản lý từ chối không ghi nhận doanh thu và giải phóng hóa đơn")
    void reviewBankTransferRejectionDoesNotSettleInvoice() {
        Invoice inv = unpaid(420_000);
        Payment pending = new Payment(inv.getId(), 420_000, "BANK_TRANSFER", "PENDING", null);
        when(payments.findByIdForUpdate(pending.getId())).thenReturn(Optional.of(pending));
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));

        var result = service.reviewBankTransfer(pending.getId(), false);

        assertThat(result.status()).isEqualTo("FAILED");
        assertThat(inv.getStatus()).isEqualTo("UNPAID");
        verifyNoInteractions(outbox);
    }

    @Test @DisplayName("tra du tien -> payment SUCCEEDED + hoa don PAID + su kien")
    void fullPayment_settlesPaid() {
        Invoice inv = unpaid(920_000);
        when(invoices.findByIdForUpdate(any())).thenReturn(Optional.of(inv));
        when(payments.findByInvoiceIdAndStatus(inv.getId(), "SUCCEEDED")).thenReturn(List.of());
        when(payments.save(any(Payment.class))).thenAnswer(a -> {
            Payment p = a.getArgument(0);
            when(payments.findByInvoiceIdAndStatus(inv.getId(), "SUCCEEDED")).thenReturn(List.of(p));
            return p;
        });

        var r = service.recordManual(inv.getId(), new RecordPaymentRequest(920_000));

        assertThat(r.status()).isEqualTo("SUCCEEDED");
        assertThat(inv.getStatus()).isEqualTo("PAID");
        verify(outbox).record(any(BillingEvent.class));
    }

    @Test @DisplayName("recordManual: thu vuot phan con no -> 400, khong luu payment")
    void recordManual_vuotPhanConNo_returns400() {
        Invoice inv = unpaid(646_750);
        Payment daThu = new Payment(inv.getId(), 200_000, "MANUAL", "SUCCEEDED", null);
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));
        when(payments.findByInvoiceIdAndStatus(inv.getId(), "SUCCEEDED")).thenReturn(List.of(daThu));

        assertThatThrownBy(() -> service.recordManual(inv.getId(), new RecordPaymentRequest(446_751)))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

        verify(payments, never()).save(any());
        verifyNoInteractions(outbox);
        assertThat(inv.getStatus()).isEqualTo("UNPAID");
    }

    @Test @DisplayName("recordManual: hoa don da CANCELLED -> 409, khong luu payment, khong phat outbox")
    void recordManual_cancelledInvoice_returns409() {
        Invoice inv = new Invoice("INV-2026-0001", "A1-101", "2026-09", "CANCELLED",
                LocalDate.now(), LocalDate.now().plusDays(15), 920_000, null);
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));

        assertThatThrownBy(() -> service.recordManual(inv.getId(), new RecordPaymentRequest(920_000)))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.CONFLICT));

        verify(payments, never()).save(any());
        verifyNoInteractions(outbox);
    }

    @Test @DisplayName("confirm thanh cong: payment SUCCEEDED, hoa don PAID, idempotent")
    void confirm_isIdempotent() {
        Invoice inv = unpaid(1000);
        Payment pending = new Payment(inv.getId(), 1000, "MOMO", "PENDING", "ORD-1");
        when(payments.findByOurOrderIdForUpdate("ORD-1")).thenReturn(java.util.Optional.of(pending));
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(java.util.Optional.of(inv));
        when(payments.findByInvoiceIdAndStatus(inv.getId(), "SUCCEEDED"))
                .thenAnswer(a -> "SUCCEEDED".equals(pending.getStatus()) ? java.util.List.of(pending) : java.util.List.of());
        when(payments.save(any(Payment.class))).thenAnswer(a -> a.getArgument(0));

        var momo = mock(vn.edu.srp.billing.client.PaymentGateway.class);
        when(momo.queryStatus("ORD-1")).thenReturn(
                new vn.edu.srp.billing.client.PaymentGateway.MoMoResult(true, 0, "TXN9", 1000, "{}"));
        PaymentService svc = new PaymentService(invoices, payments, outbox, momo,
                new com.fasterxml.jackson.databind.ObjectMapper(), ipnLogWriter);

        confirm(svc, momo, "ORD-1");
        confirm(svc, momo, "ORD-1");   // goi lai

        assertThat(pending.getStatus()).isEqualTo("SUCCEEDED");
        assertThat(inv.getStatus()).isEqualTo("PAID");
        verify(outbox, times(1)).record(any(BillingEvent.class));   // chi phat mot lan
    }

    @Test @DisplayName("confirm chu ky sai -> khong settle")
    void confirm_invalidSignature_doesNotSettle() {
        Invoice inv = unpaid(1000);
        Payment pending = new Payment(inv.getId(), 1000, "MOMO", "PENDING", "ORD-2");
        when(payments.findByOurOrderIdForUpdate("ORD-2")).thenReturn(java.util.Optional.of(pending));
        var momo = mock(vn.edu.srp.billing.client.PaymentGateway.class);
        when(momo.queryStatus("ORD-2")).thenReturn(
                new vn.edu.srp.billing.client.PaymentGateway.MoMoResult(false, 0, "TXN", 1000, "{}"));
        PaymentService svc = new PaymentService(invoices, payments, outbox, momo,
                new com.fasterxml.jackson.databind.ObjectMapper(), ipnLogWriter);
        org.junit.jupiter.api.Assertions.assertThrows(ApiException.class, () -> confirm(svc, momo, "ORD-2"));
        assertThat(pending.getStatus()).isEqualTo("PENDING");
    }

    @Test @DisplayName("settle so tien lech -> FAILED duoc luu, khong throw, hoa don van UNPAID")
    void settle_amountMismatch_marksFailed() {
        Invoice inv = unpaid(1000);
        Payment pending = new Payment(inv.getId(), 1000, "MOMO", "PENDING", "ORD-LECH");
        when(payments.findByOurOrderIdForUpdate("ORD-LECH")).thenReturn(java.util.Optional.of(pending));
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(java.util.Optional.of(inv));
        when(payments.save(any(Payment.class))).thenAnswer(a -> a.getArgument(0));

        var momo = mock(vn.edu.srp.billing.client.PaymentGateway.class);
        when(momo.queryStatus("ORD-LECH")).thenReturn(
                new vn.edu.srp.billing.client.PaymentGateway.MoMoResult(true, 0, "T", 999, "{}"));
        PaymentService svc = new PaymentService(invoices, payments, outbox, momo,
                new com.fasterxml.jackson.databind.ObjectMapper(), ipnLogWriter);

        assertThatCode(() -> confirm(svc, momo, "ORD-LECH")).doesNotThrowAnyException();

        assertThat(pending.getStatus()).isEqualTo("FAILED");
        assertThat(inv.getStatus()).isEqualTo("UNPAID");
        verify(outbox, never()).record(any());
    }

    @Test @DisplayName("settle ma MoMo dang xu ly (7000) -> giu PENDING, khong FAILED, khong SUCCEEDED")
    void settle_inProgressResultCode_keepsPending() {
        Invoice inv = unpaid(1000);
        Payment pending = new Payment(inv.getId(), 1000, "MOMO", "PENDING", "ORD-P");
        when(payments.findByOurOrderIdForUpdate("ORD-P")).thenReturn(java.util.Optional.of(pending));
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(java.util.Optional.of(inv));
        when(payments.save(any(Payment.class))).thenAnswer(a -> a.getArgument(0));

        var momo = mock(vn.edu.srp.billing.client.PaymentGateway.class);
        when(momo.queryStatus("ORD-P")).thenReturn(
                new vn.edu.srp.billing.client.PaymentGateway.MoMoResult(true, 7000, null, pending.getAmount(), "{}"));
        PaymentService svc = new PaymentService(invoices, payments, outbox, momo,
                new com.fasterxml.jackson.databind.ObjectMapper(), ipnLogWriter);

        confirm(svc, momo, "ORD-P");

        assertThat(pending.getStatus()).isEqualTo("PENDING");
        assertThat(inv.getStatus()).isEqualTo("UNPAID");
        verify(outbox, never()).record(any());
    }

    /**
     * I2 — cu dan bam huy o man hinh MoMo: IPN ve voi resultCode != 0, settle danh payment FAILED
     * nhung truoc day khong dung toi hoa don. Hoa don ket PROCESSING vinh vien, va QuaHanJob chi
     * quet UNPAID nen no cung khong bao gio thanh OVERDUE — mat luon ca duong nhac no.
     */
    @Test @DisplayName("I2: IPN bao that bai -> payment FAILED VA hoa don roi PROCESSING")
    void settle_failure_releasesInvoiceFromProcessing() {
        Invoice inv = processingInvoice(1000, LocalDate.now().plusDays(5));
        Payment pending = new Payment(inv.getId(), 1000, "MOMO", "PENDING", "ORD-HUY-MOMO");
        when(payments.findByOurOrderIdForUpdate("ORD-HUY-MOMO")).thenReturn(Optional.of(pending));
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));

        var momo = mock(vn.edu.srp.billing.client.PaymentGateway.class);
        // 1006 = nguoi dung tu choi thanh toan.
        when(momo.verifyIpn(any())).thenReturn(
                new vn.edu.srp.billing.client.PaymentGateway.MoMoResult(true, 1006, null, 1000, "{}"));
        PaymentService svc = new PaymentService(invoices, payments, outbox, momo,
                new com.fasterxml.jackson.databind.ObjectMapper(), ipnLogWriter);

        svc.handleIpn(java.util.Map.of("orderId", "ORD-HUY-MOMO"));

        assertThat(pending.getStatus()).isEqualTo("FAILED");
        assertThat(inv.getStatus()).isEqualTo("UNPAID");
    }

    @Test @DisplayName("I2: settle so tien lech -> hoa don cung phai roi PROCESSING, ve OVERDUE neu qua han")
    void settle_amountMismatch_releasesInvoiceToOverdue() {
        Invoice inv = processingInvoice(1000, LocalDate.now().minusDays(3));
        Payment pending = new Payment(inv.getId(), 1000, "MOMO", "PENDING", "ORD-LECH-2");
        when(payments.findByOurOrderIdForUpdate("ORD-LECH-2")).thenReturn(Optional.of(pending));
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));

        var momo = mock(vn.edu.srp.billing.client.PaymentGateway.class);
        when(momo.verifyIpn(any())).thenReturn(
                new vn.edu.srp.billing.client.PaymentGateway.MoMoResult(true, 0, "T", 999, "{}"));
        PaymentService svc = new PaymentService(invoices, payments, outbox, momo,
                new com.fasterxml.jackson.databind.ObjectMapper(), ipnLogWriter);

        svc.handleIpn(java.util.Map.of("orderId", "ORD-LECH-2"));

        assertThat(pending.getStatus()).isEqualTo("FAILED");
        assertThat(inv.getStatus())
                .as("trang thai tinh LAI theo due_date, khong quay ve UNPAID cho hoa don da qua han")
                .isEqualTo("OVERDUE");
    }

    @Test @DisplayName("startMoMo: hoa don tong tien 0 -> 400, khong tao payment, khong goi momo")
    void startMoMo_zeroTotal_returns400() {
        Invoice inv = unpaid(0);
        when(invoices.findById(inv.getId())).thenReturn(java.util.Optional.of(inv));          // nhip 0
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(java.util.Optional.of(inv));  // reserveOrder

        var momo = mock(vn.edu.srp.billing.client.PaymentGateway.class);
        PaymentService svc = new PaymentService(invoices, payments, outbox, momo,
                new com.fasterxml.jackson.databind.ObjectMapper(), ipnLogWriter);

        MoMoCheckoutService checkout = new MoMoCheckoutService(svc, momo);
        assertThatThrownBy(() -> checkout.startMoMo(inv.getId()))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

        verify(momo, never()).createPayment(any(), anyLong(), any());
        verify(payments, never()).save(any());
    }

    @Test @DisplayName("I1: da thu du tien nhung hoa don chua kip PAID -> khong tao don MoMo nao nua")
    void startMoMo_noRemainingDue_doesNotCreateOrder() {
        Invoice inv = unpaid(500_000);
        Payment daThu = new Payment(inv.getId(), 500_000, "MANUAL", "SUCCEEDED", null);
        when(invoices.findById(inv.getId())).thenReturn(Optional.of(inv));                     // nhip 0
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));            // reserveOrder
        when(payments.findByInvoiceIdAndStatus(inv.getId(), "SUCCEEDED")).thenReturn(List.of(daThu));

        var momo = mock(vn.edu.srp.billing.client.PaymentGateway.class);
        PaymentService svc = new PaymentService(invoices, payments, outbox, momo,
                new com.fasterxml.jackson.databind.ObjectMapper(), ipnLogWriter);

        assertThatThrownBy(() -> new MoMoCheckoutService(svc, momo).startMoMo(inv.getId()))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.CONFLICT));

        verify(momo, never()).createPayment(any(), anyLong(), any());
        verify(payments, never()).save(any());
    }

    /**
     * C2 — nhanh nguy hiem nhat cua ca luong tien: payment da bi danh nhan khong-PENDING
     * (het han, bi vo hieu khi thu tien mat, hoac bi buoc don cu nhuong cho) MA khach van tra
     * that o MoMo. Truoc day settle() `return` trang: MoMo nhan 204, khong log, khong dau vet,
     * tien nam ngoai he thong. Toi thieu phai gao len de con doi soat tay duoc.
     */
    @Test @DisplayName("C2: IPN bao tien ve tren payment KHONG con PENDING -> phai log.error kem orderId")
    void ipn_moneyOnDeadOrder_logsError() {
        Invoice inv = unpaid(1000);
        Payment daChet = new Payment(inv.getId(), 1000, "MOMO", "FAILED", "ORD-CHET");
        when(payments.findByOurOrderIdForUpdate("ORD-CHET")).thenReturn(java.util.Optional.of(daChet));
        var momo = mock(vn.edu.srp.billing.client.PaymentGateway.class);
        when(momo.verifyIpn(any())).thenReturn(
                new vn.edu.srp.billing.client.PaymentGateway.MoMoResult(true, 0, "TXN-9", 1000, "{}"));
        PaymentService svc = new PaymentService(invoices, payments, outbox, momo,
                new com.fasterxml.jackson.databind.ObjectMapper(), ipnLogWriter);

        svc.handleIpn(java.util.Map.of("orderId", "ORD-CHET"));

        assertThat(logAppender.list)
                .as("tien ve tren don da chet phai de lai dau vet o muc ERROR, kem orderId va trang thai")
                .anyMatch(e -> e.getLevel() == Level.ERROR
                        && e.getFormattedMessage().contains("ORD-CHET")
                        && e.getFormattedMessage().contains("FAILED"));
        // Van KHONG tu dong chot: khong biet don nay con hop le khong, phai co nguoi doi soat.
        assertThat(daChet.getStatus()).isEqualTo("FAILED");
        verify(outbox, never()).record(any());
    }

    @Test @DisplayName("C2: IPN lap lai tren don DA SUCCEEDED la binh thuong -> khong duoc log error")
    void duplicateIpn_onSucceededOrder_doesNotAlarm() {
        Invoice inv = unpaid(1000);
        Payment daXong = new Payment(inv.getId(), 1000, "MOMO", "SUCCEEDED", "ORD-XONG");
        when(payments.findByOurOrderIdForUpdate("ORD-XONG")).thenReturn(java.util.Optional.of(daXong));
        var momo = mock(vn.edu.srp.billing.client.PaymentGateway.class);
        when(momo.verifyIpn(any())).thenReturn(
                new vn.edu.srp.billing.client.PaymentGateway.MoMoResult(true, 0, "TXN-9", 1000, "{}"));
        PaymentService svc = new PaymentService(invoices, payments, outbox, momo,
                new com.fasterxml.jackson.databind.ObjectMapper(), ipnLogWriter);

        svc.handleIpn(java.util.Map.of("orderId", "ORD-XONG"));

        assertThat(logAppender.list)
                .as("MoMo giao IPN at-least-once: ban sao thu hai cua mot don da SUCCEEDED khong phai su co")
                .noneMatch(e -> e.getLevel() == Level.ERROR);
    }

    /**
     * Nhanh cuoi cung con lat duoc mot hoa don DA HUY thanh PAID: payUrl phat ra TRUOC khi quan ly
     * bam huy van song o MoMo, cu dan tra vao do, IPN ve gap payment con PENDING nen settle chot
     * SUCCEEDED roi goi settleInvoiceIfFullyPaid. Dieu kien cu chi loai "PAID" nen CANCELLED lot qua.
     * Neu hoa don bi huy vi lap sai va da co hoa don thay the, cu dan tra ca hai.
     */
    @Test @DisplayName("C: tien ve du tren hoa don DA HUY -> KHONG lat thanh PAID, khong phat event, co log.error")
    void moneyOnCancelledInvoice_doesNotFlipToPaid() {
        Invoice daHuy = new Invoice("INV-2026-0001", "A1-101", "2026-09", "CANCELLED",
                LocalDate.now(), LocalDate.now().plusDays(15), 1000, null);
        Payment pending = new Payment(daHuy.getId(), 1000, "MOMO", "PENDING", "ORD-HUY");
        when(payments.findByOurOrderIdForUpdate("ORD-HUY")).thenReturn(Optional.of(pending));
        when(invoices.findByIdForUpdate(daHuy.getId())).thenReturn(Optional.of(daHuy));
        when(payments.findByInvoiceIdAndStatus(daHuy.getId(), "SUCCEEDED")).thenReturn(List.of(pending));

        var momo = mock(vn.edu.srp.billing.client.PaymentGateway.class);
        when(momo.verifyIpn(any())).thenReturn(
                new vn.edu.srp.billing.client.PaymentGateway.MoMoResult(true, 0, "TXN-H", 1000, "{}"));
        PaymentService svc = new PaymentService(invoices, payments, outbox, momo,
                new com.fasterxml.jackson.databind.ObjectMapper(), ipnLogWriter);

        svc.handleIpn(java.util.Map.of("orderId", "ORD-HUY"));

        assertThat(daHuy.getStatus())
                .as("InvoiceService cam tuyet doi viec hoa don da CANCELLED quay lai trang thai khac")
                .isEqualTo("CANCELLED");
        verify(outbox, never()).record(any());
        // Tien ve la co that va da verified -> payment phai ghi nhan SUCCEEDED de con doi soat.
        assertThat(pending.getStatus()).isEqualTo("SUCCEEDED");
        assertThat(logAppender.list)
                .as("tien nam tren mot hoa don da huy phai de lai dau vet doi soat, kem orderId")
                .anyMatch(e -> e.getLevel() == Level.ERROR
                        && e.getFormattedMessage().contains("ORD-HUY")
                        && e.getFormattedMessage().contains("CANCELLED"));
    }

    @Test @DisplayName("Minor: IPN cho orderId khong co trong he thong -> phai log.warn, khong im lang")
    void orphanIpn_leavesTrace() {
        when(payments.findByOurOrderIdForUpdate("ORD-LA")).thenReturn(Optional.empty());
        var momo = mock(vn.edu.srp.billing.client.PaymentGateway.class);
        PaymentService svc = new PaymentService(invoices, payments, outbox, momo,
                new com.fasterxml.jackson.databind.ObjectMapper(), ipnLogWriter);

        svc.handleIpn(java.util.Map.of("orderId", "ORD-LA"));

        assertThat(logAppender.list)
                .as("V6 hua 'moi IPN deu ghi lai, ke ca mo coi'; im lang o day la mat dau vet")
                .anyMatch(e -> e.getLevel() == Level.WARN && e.getFormattedMessage().contains("ORD-LA"));
    }

    @Test @DisplayName("C2: IPN KHONG qua chu ky tren don da chet -> khong duoc keo muc ERROR")
    void forgedIpn_doesNotFloodAlerts() {
        Invoice inv = unpaid(1000);
        Payment daChet = new Payment(inv.getId(), 1000, "MOMO", "FAILED", "ORD-GIA");
        when(payments.findByOurOrderIdForUpdate("ORD-GIA")).thenReturn(java.util.Optional.of(daChet));
        var momo = mock(vn.edu.srp.billing.client.PaymentGateway.class);
        when(momo.verifyIpn(any())).thenReturn(
                new vn.edu.srp.billing.client.PaymentGateway.MoMoResult(false, 0, "TXN-X", 1000, "{}"));
        PaymentService svc = new PaymentService(invoices, payments, outbox, momo,
                new com.fasterxml.jackson.databind.ObjectMapper(), ipnLogWriter);

        svc.handleIpn(java.util.Map.of("orderId", "ORD-GIA"));

        assertThat(logAppender.list)
                .as("/payments/momo/ipn la duong PUBLIC: ai biet mot orderId cu cung khong duoc phep "
                        + "lam ngap kenh bao dong doi soat bang body khong co chu ky hop le")
                .noneMatch(e -> e.getLevel() == Level.ERROR)
                .anyMatch(e -> e.getLevel() == Level.WARN);
    }

    // ---------------------------------------------------- Minor 2 (vong 3): duong tien im lang

    /**
     * Nhanh lech so tien la duong tien IM LANG cuoi cung. Voi {@code resultCode == 0} thi MoMo bao
     * TIEN DA VE that; ta danh payment FAILED va go hoa don khoi PROCESSING roi khong ghi gi ca.
     * Ke toan khong co cach nao biet co mot khoan tien vua vao vi merchant ma he thong tu choi.
     *
     * <p>Ba nhanh tien im lang khac cua lop nay da co dau vet (hoa don CANCELLED, IPN tren don
     * khong con PENDING, IPN mo coi); day la cai con lai.
     */
    @Test @DisplayName("Minor 2: resultCode=0 ma so tien LECH -> phai log.error du truong de doi soat")
    void amountMismatch_leavesTrace() {
        Invoice inv = unpaid(1000);
        Payment pending = new Payment(inv.getId(), 1000, "MOMO", "PENDING", "ORD-LECH-LOG");
        when(payments.findByOurOrderIdForUpdate("ORD-LECH-LOG")).thenReturn(Optional.of(pending));
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));
        var momo = mock(vn.edu.srp.billing.client.PaymentGateway.class);
        when(momo.verifyIpn(any())).thenReturn(
                new vn.edu.srp.billing.client.PaymentGateway.MoMoResult(true, 0, "TXN-L", 999, "{}"));
        PaymentService svc = new PaymentService(invoices, payments, outbox, momo,
                new com.fasterxml.jackson.databind.ObjectMapper(), ipnLogWriter);

        svc.handleIpn(java.util.Map.of("orderId", "ORD-LECH-LOG"));

        assertThat(logAppender.list)
                .as("phai doi soat duoc: orderId, paymentId, so tien ky vong, so tien MoMo bao, resultCode")
                .anyMatch(e -> e.getLevel() == Level.ERROR
                        && e.getFormattedMessage().contains("ORD-LECH-LOG")
                        && e.getFormattedMessage().contains(pending.getId().toString())
                        && e.getFormattedMessage().contains("1000")
                        && e.getFormattedMessage().contains("999"));
        assertThat(pending.getStatus()).isEqualTo("FAILED");
    }

    /** Lech so tien ma MoMo bao THAT BAI thi khong co tien nao ve — van la mot su co dang ghi,
     *  nhung khong duoc lan sang chuyen "tien nam ngoai he thong". */
    @Test @DisplayName("Minor 2: lech so tien voi resultCode != 0 -> van FAILED, khong duoc bao 'tien da ve'")
    void amountMismatch_noMoneyArrived() {
        Invoice inv = unpaid(1000);
        Payment pending = new Payment(inv.getId(), 1000, "MOMO", "PENDING", "ORD-LECH-HUY");
        when(payments.findByOurOrderIdForUpdate("ORD-LECH-HUY")).thenReturn(Optional.of(pending));
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));
        var momo = mock(vn.edu.srp.billing.client.PaymentGateway.class);
        when(momo.verifyIpn(any())).thenReturn(
                new vn.edu.srp.billing.client.PaymentGateway.MoMoResult(true, 1006, null, 0, "{}"));
        PaymentService svc = new PaymentService(invoices, payments, outbox, momo,
                new com.fasterxml.jackson.databind.ObjectMapper(), ipnLogWriter);

        svc.handleIpn(java.util.Map.of("orderId", "ORD-LECH-HUY"));

        assertThat(pending.getStatus()).isEqualTo("FAILED");
        assertThat(logAppender.list)
                .as("resultCode != 0 nghia la khong co tien nao ve; keo muc ERROR o day la bao dong gia")
                .noneMatch(e -> e.getLevel() == Level.ERROR);
    }

    // ------------------------------------------- Minor 1 (vong 3): go hoa don cua NGUOI KHAC

    private Invoice processing() {
        return new Invoice("INV-2026-0003", "A1-103", "2026-09", "PROCESSING",
                LocalDate.now(), LocalDate.now().plusDays(15), 1000, null);
    }

    /**
     * Minor 1 — {@code releaseInvoiceFromProcessing} duoc goi tu nhanh bat loi cua {@code MoMoCheckoutService}:
     * luong A that bai o nhip 3 nen go hoa don khoi PROCESSING. Nhung 409 o nhip 3 co the den tu
     * chinh viec mot luong B da dat cho LAI: luc do PROCESSING tren hoa don la cua B, va B da co
     * mot payUrl CON SONG. Go no di la de cu dan cam mot payUrl hop le tren mot hoa don hien
     * UNPAID/OVERDUE — tra vao do thi IPN roi vao nhanh "payment khong con PENDING".
     */
    @Test @DisplayName("Minor 1: con don MoMo CON HAN -> KHONG duoc go hoa don khoi PROCESSING")
    void doesNotRelease_whenOrderStillValid() {
        Invoice inv = processing();
        Payment cuaB = new Payment(inv.getId(), 1000, "MOMO", "PENDING", "ORD-B");
        cuaB.setPayUrl("https://momo.vn/pay/b");
        cuaB.setExpiresAt(java.time.Instant.now().plusSeconds(600));
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));
        when(payments.findPendingMoMo(inv.getId())).thenReturn(Optional.of(cuaB));

        service.releaseInvoiceFromProcessing(inv.getId());

        assertThat(inv.getStatus())
                .as("PROCESSING nay la cua don B con song, khong phai cua luong vua that bai")
                .isEqualTo("PROCESSING");
    }

    @Test @DisplayName("Minor 1: khong con don MoMo nao -> van phai go hoa don khoi PROCESSING")
    void stillReleases_whenNoOrderLeft() {
        Invoice inv = processing();
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));
        when(payments.findPendingMoMo(inv.getId())).thenReturn(Optional.empty());

        service.releaseInvoiceFromProcessing(inv.getId());

        assertThat(inv.getStatus()).isEqualTo("UNPAID");
    }

    /**
     * I4 phai con nguyen: MoMo loi o nhip 2 thi hang Payment CO Y giu PENDING (de con khop IPN ve
     * sau) nhung no chua co payUrl — khong ai cam duoc cai gi de tra. Hoa don PHAI roi PROCESSING,
     * neu khong no ket vinh vien vi QuaHanJob chi quet UNPAID.
     */
    @Test @DisplayName("Minor 1: don PENDING chua co payUrl (MoMo loi o nhip 2) -> van phai go hoa don")
    void stillReleases_whenPendingOrderHasNoPayUrl() {
        Invoice inv = processing();
        Payment chuaCoUrl = new Payment(inv.getId(), 1000, "MOMO", "PENDING", "ORD-A");
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));
        when(payments.findPendingMoMo(inv.getId())).thenReturn(Optional.of(chuaCoUrl));

        service.releaseInvoiceFromProcessing(inv.getId());

        assertThat(inv.getStatus()).isEqualTo("UNPAID");
    }

    /**
     * Duong xac nhan khong con la mot phuong thuc cua PaymentService: viec hoi MoMo phai nam NGOAI
     * transaction cua phep chot, nen no da chuyen sang lop dieu phoi {@link MoMoCheckoutService}
     * (xem javadoc {@code MoMoCheckoutService#confirm}). Cac test ben tren van kiem dung nhung bat
     * bien cu cua settle(), chi doi cua vao.
     */
    private void confirm(PaymentService svc, vn.edu.srp.billing.client.PaymentGateway momo,
                         String orderId) {
        when(payments.existsByOurOrderId(orderId)).thenReturn(true);
        new MoMoCheckoutService(svc, momo).confirm(orderId);
    }

    /**
     * Minor (k) — cung ho voi Critical 1: {@code releaseInvoiceFromProcessing} doc hoa don roi ghi de trang
     * thai. Doc KHONG khoa thi mot IPN vua chot PAID xong se bi lop sweep ghi de bang mot anh cu:
     * tien da nhan nam tren mot hoa don hien UNPAID. QuaHanJob goi thang vao day theo lich nen
     * no chay song song voi moi IPN dang ve.
     */
    @Test @DisplayName("Minor (k): releaseInvoiceFromProcessing doc hoa don bang truy van CO KHOA")
    void releaseInvoiceFromProcessing_readsInvoiceWithLock() {
        Invoice inv = processing();
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));
        when(payments.findPendingMoMo(inv.getId())).thenReturn(Optional.empty());

        service.releaseInvoiceFromProcessing(inv.getId());

        verify(invoices).findByIdForUpdate(inv.getId());
        verify(invoices, never()).findById(inv.getId());
    }

    // ---------------------------------------- Critical 1 (vong cuoi): dat cho don

    /**
     * Critical 1 — {@code reserveOrder} phai doc LAI, CO KHOA, ngay truoc khi quyet dinh. Ket luan
     * "con han hay khong" ma nhip 0 cua startMoMo lay tu TRUOC mot vong goi /query sang MoMo co
     * the da cu: trong cua so do mot luong khac vua ghi xong payUrl va DA TRA no cho trinh duyet.
     * Kich ban day du chay tren DB that o {@code MoMoCheckoutPersistenceTest}.
     */
    @Test @DisplayName("C1: reserveOrder doc don dang cho bang truy van CO KHOA")
    void reserveOrder_readsPendingOrderWithLock() {
        Invoice inv = unpaid(1000);
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));
        when(payments.findPendingMoMoForUpdate(inv.getId())).thenReturn(Optional.empty());
        when(payments.save(any(Payment.class))).thenAnswer(a -> a.getArgument(0));

        service.reserveOrder(inv.getId());

        // Thu tu khoa co dinh: payment TRUOC, hoa don SAU — va CA HAI deu la truy van co khoa.
        var thuTu = inOrder(payments, invoices);
        thuTu.verify(payments).findPendingMoMoForUpdate(inv.getId());
        thuTu.verify(invoices).findByIdForUpdate(inv.getId());
        verify(payments, never()).findPendingMoMo(inv.getId());
        verify(invoices, never()).findById(inv.getId());
    }

    @Test @DisplayName("C1: don dang cho VAN CON HAN -> nhuong lai chinh no, khong danh FAILED, khong tao don thu hai")
    void reserveOrder_doesNotKillValidOrder() {
        Invoice inv = unpaid(1000);
        Payment conSong = new Payment(inv.getId(), 1000, "MOMO", "PENDING", "ORD-SONG");
        conSong.setPayUrl("https://momo.vn/pay/song");
        conSong.setExpiresAt(java.time.Instant.now().plusSeconds(600));
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));
        when(payments.findPendingMoMoForUpdate(inv.getId())).thenReturn(Optional.of(conSong));

        Payment ketQua = service.reserveOrder(inv.getId());

        assertThat(ketQua)
                .as("don con song phai duoc nhuong lai nguyen ven cho nguoi goi")
                .isSameAs(conSong);
        assertThat(conSong.getStatus())
                .as("payUrl cua don nay da o trong tay cu dan; danh FAILED no la mo duong tru tien hai lan")
                .isEqualTo("PENDING");
        verify(payments, never()).save(any(Payment.class));
    }

    // ---------------------------------------- I7 (vong cuoi): payUrl null

    /**
     * I7 — {@code savePayUrl} la luoi cuoi. Mot payUrl null di het duong nay se duoc lop idempotency
     * CACHE lai, va tu do moi lan bam sau deu nhan lai 200 kem payUrl null.
     */
    @Test @DisplayName("I7: luuPayUrl voi payUrl null -> 502, khong ghi payUrl null vao payment")
    void savePayUrl_nullUrl_returns502() {
        Invoice inv = unpaid(1000);
        Payment p = new Payment(inv.getId(), 1000, "MOMO", "PENDING", "ORD-NULL");
        when(payments.findById(p.getId())).thenReturn(Optional.of(p));

        assertThatThrownBy(() -> service.savePayUrl(p.getId(),
                new vn.edu.srp.billing.client.PaymentGateway.CreateResult(null, "{\"resultCode\":11}")))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY));

        assertThat(p.getPayUrl()).isNull();
    }
}
