package vn.edu.srp.billing;

import org.junit.jupiter.api.*;
import vn.edu.srp.billing.dto.RecordPaymentRequest;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class PaymentServiceTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);
    // MoMoGateway chua can o day; truyen null vi luong thu cong khong dung.
    PaymentService service = new PaymentService(invoices, payments, outbox, null, new com.fasterxml.jackson.databind.ObjectMapper());

    Invoice unpaid(long total) {
        Invoice i = new Invoice("INV-2026-0001","A1-101","2026-09","UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(15), total, null);
        return i;
    }

    @Test @DisplayName("tra du tien -> payment SUCCEEDED + hoa don PAID + su kien")
    void tra_du_chot_paid() {
        Invoice inv = unpaid(920_000);
        when(invoices.findById(any())).thenReturn(Optional.of(inv));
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
}
