package vn.edu.srp.billing;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.billing.dto.*;
import vn.edu.srp.billing.payment.PaymentGateway;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.Instant;
import java.util.UUID;

@Service
public class PaymentService {

    private final InvoiceRepository invoices;
    private final PaymentRepository payments;
    private final OutboxRecorder outbox;
    private final PaymentGateway momo;      // dung o Task 9; luong thu cong khong cham toi
    private final ObjectMapper json;

    PaymentService(InvoiceRepository invoices, PaymentRepository payments, OutboxRecorder outbox,
                   PaymentGateway momo, ObjectMapper json) {
        this.invoices = invoices; this.payments = payments; this.outbox = outbox;
        this.momo = momo; this.json = json;
    }

    @Transactional
    public PaymentResponse recordManual(UUID invoiceId, RecordPaymentRequest req) {
        Invoice inv = invoices.findById(invoiceId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay hoa don"));
        Payment p = new Payment(inv.getId(), req.amount(), "MANUAL", "SUCCEEDED", null);
        p.setPaidAt(Instant.now());
        p = payments.save(p);
        chotHoaDonNeuDuTien(inv, p);
        return toResponse(p);
    }

    /** Cong tong payment SUCCEEDED; du total thi hoa don -> PAID va phat payment.received.
     *  Chi dua vao repository (da gom ban vua luu vi cung transaction, Hibernate flush truoc
     *  query) — tranh dem doi so voi cong tay them vuaLuu.getAmount(). */
    void chotHoaDonNeuDuTien(Invoice inv, Payment vuaLuu) {
        long daTra = payments.findByInvoiceIdAndStatus(inv.getId(), "SUCCEEDED").stream()
                .mapToLong(Payment::getAmount).sum();
        if (!"PAID".equals(inv.getStatus()) && daTra >= inv.getTotalAmount()) {
            inv.setStatus("PAID");
            outbox.record(BillingEvent.paymentReceived(inv, vuaLuu));
        }
    }

    static PaymentResponse toResponse(Payment p) {
        return new PaymentResponse(p.getId(), p.getAmount(), p.getMethod(), p.getStatus(),
                p.getProviderTxnId(), p.getPaidAt());
    }
}
