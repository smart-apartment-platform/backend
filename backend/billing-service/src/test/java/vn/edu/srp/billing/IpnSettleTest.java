package vn.edu.srp.billing;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import vn.edu.srp.billing.dto.RecordPaymentRequest;
import vn.edu.srp.billing.client.PaymentGateway;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.event.BillingEvent;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.service.MoMoCheckoutService;
import vn.edu.srp.billing.entity.Payment;
import vn.edu.srp.billing.service.PaymentIpnLogWriter;
import vn.edu.srp.billing.repository.PaymentRepository;
import vn.edu.srp.billing.service.PaymentService;

/**
 * Task 7 — hai thu ma {@code @Transactional} mot minh KHONG lam duoc.
 *
 * <p>(1) KHOA HANG tren duong settle. Guard {@code if (!"PENDING".equals(p.getStatus())) return;}
 * la mot phep doc-roi-ghi: duoi READ COMMITTED, hai IPN cung orderId (MoMo CO retry) deu doc thay
 * PENDING roi cung ghi SUCCEEDED. Lop nay chi kiem duoc rang moi duong settle DI QUA truy van co
 * khoa (ban khong khoa da bi xoa khoi PaymentRepository) va di theo DUNG THU TU: payment truoc,
 * hoa don sau — nguoc lai la deadlock. Hanh vi that cua khoa la chuyen cua DB, xem
 * {@link IpnConcurrencyPersistenceTest}.
 *
 * <p>(2) NHAT KY moi IPN, ke ca IPN mo coi, va ghi TRUOC khi settle co the nem.
 */
class IpnSettleTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    PaymentIpnLogWriter ipnLogWriter = mock(PaymentIpnLogWriter.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);
    PaymentGateway momo = mock(PaymentGateway.class);
    PaymentService service =
            new PaymentService(invoices, payments, outbox, momo, new ObjectMapper(), ipnLogWriter);

    Invoice inv;
    Payment p;

    @BeforeEach
    void setUp() {
        inv = new Invoice("INV-2026-0001", "A1-101", "2026-09", "PROCESSING",
                LocalDate.now(), LocalDate.now().plusDays(15), 500_000, null);
        p = new Payment(inv.getId(), 500_000, "MOMO", "PENDING", "ORD-1");
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));
        when(payments.findByOurOrderIdForUpdate("ORD-1")).thenReturn(Optional.of(p));
        when(payments.save(any(Payment.class))).thenAnswer(a -> a.getArgument(0));
    }

    /** MoMo bao tien da ve du so, va hoa don da du tien de chot. */
    private void momoReportsMoneyArrived() {
        var result = new PaymentGateway.MoMoResult(true, 0, "TXN-1", 500_000, "{}");
        when(momo.verifyIpn(any())).thenReturn(result);
        when(momo.queryStatus("ORD-1")).thenReturn(result);
        when(payments.findByInvoiceIdAndStatus(inv.getId(), "SUCCEEDED")).thenReturn(List.of(p));
    }

    private Map<String, String> body() {
        return Map.of("orderId", "ORD-1", "amount", "500000");
    }

    // ------------------------------------------------------------------ khoa hang

    @Test
    @DisplayName("confirm doc payment bang truy van CO KHOA")
    void confirm_readsPaymentWithLock() {
        momoReportsMoneyArrived();

        when(payments.existsByOurOrderId("ORD-1")).thenReturn(true);

        new MoMoCheckoutService(service, momo).confirm("ORD-1");

        verify(payments).findByOurOrderIdForUpdate("ORD-1");
    }

    /**
     * I3 (vong cuoi) — loi goi ra MoMo phai nam NGOAI transaction cua phep chot. Truoc day
     * {@code confirm} lay khoa hang payment ROI moi goi {@code /query}: mot /query cham giu khoa
     * do suot thoi gian cho, chan moi IPN cua chinh don do. Thu tu o day la dau vet don vi cua bat
     * bien do — hoi MoMo TRUOC, chi khi da co ket qua moi mo transaction ghi va lay khoa.
     * {@link MoMoCheckoutPersistenceTest} lo phan con lai tren DB that.
     */
    @Test
    @DisplayName("I3: xac nhan hoi MoMo TRUOC khi lay khoa hang payment")
    void confirm_queriesMomoBeforeLocking() {
        momoReportsMoneyArrived();
        when(payments.existsByOurOrderId("ORD-1")).thenReturn(true);

        new MoMoCheckoutService(service, momo).confirm("ORD-1");

        InOrder order = inOrder(momo, payments);
        order.verify(momo).queryStatus("ORD-1");
        order.verify(payments).findByOurOrderIdForUpdate("ORD-1");
    }

    @Test
    @DisplayName("chotTheoKetQua doc payment bang truy van CO KHOA")
    void settleByResult_readsPaymentWithLock() {
        momoReportsMoneyArrived();

        service.settleByResult("ORD-1", new PaymentGateway.MoMoResult(true, 0, "TXN-1", 500_000, "{}"));

        verify(payments).findByOurOrderIdForUpdate("ORD-1");
    }

    /**
     * Thu tu khoa phai CO DINH tren moi duong ghi tien. Neu mot duong khoa hoa don truoc roi moi
     * doi khoa payment, no bat tay voi settle theo chieu nguoc lai va Postgres se abort mot trong
     * hai vi deadlock.
     */
    @Test
    @DisplayName("thu tu khoa tren duong settle: payment TRUOC, hoa don SAU")
    void settle_locksPaymentThenInvoice() {
        momoReportsMoneyArrived();

        service.handleIpn(body());

        InOrder order = inOrder(payments, invoices);
        order.verify(payments).findByOurOrderIdForUpdate("ORD-1");
        order.verify(invoices).findByIdForUpdate(inv.getId());
    }

    @Test
    @DisplayName("recordManual dung THU TU KHOA do: payment TRUOC, hoa don SAU (nguoc lai la deadlock)")
    void recordManual_locksPaymentThenInvoice() {
        when(payments.findPendingMoMoForUpdate(inv.getId())).thenReturn(Optional.of(p));

        service.recordManual(inv.getId(), new RecordPaymentRequest(500_000));

        InOrder order = inOrder(payments, invoices);
        order.verify(payments).findPendingMoMoForUpdate(inv.getId());
        order.verify(invoices).findByIdForUpdate(inv.getId());
        // Van phai vo hieu don MoMo dang cho (C1 cua Task 6): thu tien mat xong ma de lai mot
        // payUrl con song la de nguyen duong thu lan hai.
        assertThat(p.getStatus()).isEqualTo("FAILED");
    }

    // ------------------------------------------------------------------ nhat ky IPN

    @Test
    @DisplayName("IPN khop -> nhat ky matched=true, kem nguyen body de con doi soat")
    void matchingIpn_isLogged() {
        momoReportsMoneyArrived();

        service.handleIpn(body());

        verify(ipnLogWriter).write(eq("ORD-1"), contains("\"orderId\":\"ORD-1\""), eq(true));
    }

    @Test
    @DisplayName("IPN MO COI -> nhat ky matched=false, khong nem loi, khong hoi MoMo")
    void orphanIpn_isLogged() {
        when(payments.findByOurOrderIdForUpdate("ORD-la")).thenReturn(Optional.empty());

        assertThatCode(() -> service.handleIpn(Map.of("orderId", "ORD-la")))
                .doesNotThrowAnyException();

        verify(ipnLogWriter).write(eq("ORD-la"), anyString(), eq(false));
        verify(momo, never()).verifyIpn(any());
    }

    /**
     * Ly do nhat ky phai nam o giao dich RIENG: settle() nem khi chu ky khong hop le va keo ca
     * transaction xu ly rollback. Ghi TRUOC la dieu kien can — con viec dong do song sot that su
     * la chuyen cua REQUIRES_NEW, kiem tren DB that o {@link IpnConcurrencyPersistenceTest}.
     */
    @Test
    @DisplayName("chu ky sai -> nhat ky da duoc ghi TRUOC khi settle nem")
    void logWrittenBeforeSettleThrows() {
        when(momo.verifyIpn(any()))
                .thenReturn(new PaymentGateway.MoMoResult(false, 0, "TXN", 500_000, "{}"));

        assertThatThrownBy(() -> service.handleIpn(body())).isInstanceOf(ApiException.class);

        InOrder order = inOrder(ipnLogWriter, momo);
        order.verify(ipnLogWriter).write(eq("ORD-1"), anyString(), eq(true));
        order.verify(momo).verifyIpn(any());
    }

    @Test
    @DisplayName("IPN lap lai -> chot MOT lan, phat MOT su kien, nhung ghi nhat ky CA HAI lan")
    void duplicateIpn_stillLogsBothRows() {
        momoReportsMoneyArrived();

        service.handleIpn(body());
        service.handleIpn(body());

        assertThat(p.getStatus()).isEqualTo("SUCCEEDED");
        assertThat(inv.getStatus()).isEqualTo("PAID");
        verify(outbox, times(1)).record(any(BillingEvent.class));
        verify(ipnLogWriter, times(2)).write(eq("ORD-1"), anyString(), eq(true));
    }

    @Test
    @DisplayName("resultCode chưa cuối cùng/không nhận diện được không đóng đơn hoặc hóa đơn")
    void nonFinalResult_keepsPaymentPending() {
        when(momo.verifyIpn(any()))
                // 42 = MoMo chưa tìm thấy order; amount=0 cũng không được hiểu nhầm thành lỗi tiền.
                .thenReturn(new PaymentGateway.MoMoResult(true, 42, null, 0, "{}"));

        service.handleIpn(body());

        assertThat(p.getStatus()).isEqualTo("PENDING");
        assertThat(inv.getStatus()).isEqualTo("PROCESSING");
        verify(invoices, never()).findByIdForUpdate(inv.getId());
    }
}
