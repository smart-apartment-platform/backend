package vn.edu.srp.billing;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import vn.edu.srp.billing.dto.RecordPaymentRequest;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import vn.edu.srp.billing.event.BillingEvent;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.service.OverdueJob;
import vn.edu.srp.billing.entity.Payment;
import vn.edu.srp.billing.service.PaymentIpnLogWriter;
import vn.edu.srp.billing.repository.PaymentRepository;
import vn.edu.srp.billing.service.PaymentService;

/** Hoa don roi PROCESSING sau han -> OVERDUE: phai phat invoice.overdue nhu OverdueJob. */
class QuaHanSauProcessingTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);
    PaymentService service = new PaymentService(invoices, payments, outbox, null, new ObjectMapper(),
            mock(PaymentIpnLogWriter.class));

    Invoice processing(LocalDate dueDate) {
        Invoice inv = new Invoice("INV-QH-1", "A1-101", "2026-09", "PROCESSING",
                LocalDate.now().minusDays(20), dueDate, 500_000, null);
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));
        when(payments.findPendingMoMo(inv.getId())).thenReturn(Optional.empty());
        return inv;
    }

    List<String> eventTypes() {
        var captor = ArgumentCaptor.forClass(BillingEvent.class);
        verify(outbox, atLeast(0)).record(captor.capture());
        return captor.getAllValues().stream().map(BillingEvent::eventType).toList();
    }

    @Test @DisplayName("go PROCESSING sau han -> OVERDUE + invoice.overdue")
    void quaHan_phatOverdue() {
        Invoice inv = processing(LocalDate.now().minusDays(1));

        service.releaseInvoiceFromProcessing(inv.getId());

        assertThat(inv.getStatus()).isEqualTo("OVERDUE");
        assertThat(eventTypes()).containsExactly("invoice.overdue");
    }

    @Test @DisplayName("go PROCESSING con han -> UNPAID, khong phat gi")
    void conHan_khongPhat() {
        Invoice inv = processing(LocalDate.now().plusDays(3));

        service.releaseInvoiceFromProcessing(inv.getId());

        assertThat(inv.getStatus()).isEqualTo("UNPAID");
        verifyNoInteractions(outbox);
    }

    @Test @DisplayName("thu tien mat du tren hoa don PROCESSING qua han -> chi payment.received, khong bao qua han")
    void thuTienMatDu_khongBaoQuaHan() {
        Invoice inv = processing(LocalDate.now().minusDays(1));
        when(payments.findPendingMoMoForUpdate(inv.getId())).thenReturn(Optional.empty());
        when(payments.findByInvoiceIdAndStatus(inv.getId(), "SUCCEEDED")).thenReturn(List.of());
        when(payments.save(any(Payment.class))).thenAnswer(a -> {
            Payment p = a.getArgument(0);
            when(payments.findByInvoiceIdAndStatus(inv.getId(), "SUCCEEDED")).thenReturn(List.of(p));
            return p;
        });

        service.recordManual(inv.getId(), new RecordPaymentRequest(500_000));

        assertThat(inv.getStatus()).isEqualTo("PAID");
        assertThat(eventTypes()).containsExactly("payment.received");
    }

    @Test @DisplayName("thu tien mat thieu tren hoa don PROCESSING qua han -> van OVERDUE va phat invoice.overdue")
    void thuTienMatThieu_baoQuaHan() {
        Invoice inv = processing(LocalDate.now().minusDays(1));
        when(payments.findPendingMoMoForUpdate(inv.getId())).thenReturn(Optional.empty());
        when(payments.save(any(Payment.class))).thenAnswer(a -> a.getArgument(0));
        when(payments.findByInvoiceIdAndStatus(inv.getId(), "SUCCEEDED"))
                .thenReturn(List.of(new Payment(inv.getId(), 100_000, "MANUAL", "SUCCEEDED", null)));

        service.recordManual(inv.getId(), new RecordPaymentRequest(100_000));

        assertThat(inv.getStatus()).isEqualTo("OVERDUE");
        assertThat(eventTypes()).containsExactly("invoice.overdue");
    }
}
