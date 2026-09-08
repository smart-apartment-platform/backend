package vn.edu.srp.billing;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.billing.dto.*;
import vn.edu.srp.billing.payment.PaymentGateway;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Service
public class PaymentService {

    /** Ma ket qua MoMo bao dang xu ly (chua quyet dinh): 1000 cho nguoi dung, 7000/7002
     *  dang xu ly, 9000 da uy quyen cho thanh toan. KHONG duoc coi la FAILED — mot IPN/confirm
     *  sau co the vam chot SUCCEEDED, va payment phai con PENDING de guard idempotency nhan. */
    private static final java.util.Set<Integer> DANG_XU_LY = java.util.Set.of(1000, 7000, 7002, 9000);

    /** Han hieu luc cua mot don MoMo. MoMo mac dinh 15 phut; de 10 de con bien an toan. */
    private static final Duration HAN_DON = Duration.ofMinutes(10);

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
        if ("PAID".equals(inv.getStatus()) || "CANCELLED".equals(inv.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "hoa don khong o trang thai thu duoc");
        }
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

    @Transactional(readOnly = true)
    Payment timDonDangCho(UUID invoiceId) {
        return payments.findPendingMoMo(invoiceId).orElse(null);
    }

    /** Chot mot giao dich theo ket qua da lay tu MoMo. Task 7 nang cap them khoa bi quan. */
    @Transactional
    void chotTheoKetQua(String orderId, PaymentGateway.MoMoResult r) {
        payments.findByOurOrderId(orderId).ifPresent(p -> settle(p, r));
    }

    @Transactional
    Payment datChoDon(UUID invoiceId) {
        Invoice inv = invoices.findById(invoiceId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay hoa don"));
        if ("PAID".equals(inv.getStatus()) || "CANCELLED".equals(inv.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "hoa don khong o trang thai tra duoc");
        }
        if (inv.getTotalAmount() <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "hoa don khong co so tien de thanh toan");
        }

        // Don cu het han ma van PENDING sau khi da hoi MoMo -> nhuong cho cho don moi.
        payments.findPendingMoMo(invoiceId).ifPresent(cu -> cu.setStatus("FAILED"));

        // Dung inv.getCode() (VD "INV-2026-0001", toi da 30 ky tu) chu KHONG dung invoiceId
        // (UUID 36 ky tu): our_order_id la VARCHAR(50), ghep voi UUID se vuot qua 50 ky tu va
        // INSERT loi that su tren Postgres (mock khong bat duoc vi khong ep do dai cot).
        String orderId = "ORD-" + inv.getCode() + "-" + System.currentTimeMillis();
        Payment p = payments.save(new Payment(invoiceId, inv.getTotalAmount(), "MOMO", "PENDING", orderId));
        p.setExpiresAt(Instant.now().plus(HAN_DON));
        inv.setStatus("PROCESSING");
        return p;
    }

    @Transactional
    String luuPayUrl(UUID paymentId, PaymentGateway.CreateResult res) {
        Payment p = payments.findById(paymentId).orElseThrow();
        p.setPayUrl(res.payUrl());
        p.setRawResponse(res.rawResponse());
        p.setExpiresAt(Instant.now().plus(HAN_DON));
        return res.payUrl();
    }

    @Transactional
    public PaymentResponse confirm(String orderId) {
        Payment p = payments.findByOurOrderId(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay giao dich"));
        var r = momo.queryStatus(orderId);
        settle(p, r);
        return toResponse(p);
    }

    @Transactional
    public void handleIpn(java.util.Map<String, String> body) {
        String orderId = body.get("orderId");
        Payment p = payments.findByOurOrderId(orderId).orElse(null);
        if (p == null) return;   // IPN cho giao dich la -> bo qua, MoMo van nhan 204
        settle(p, momo.verifyIpn(body));
    }

    /** Dung chung boi confirm (query) va handleIpn. Idempotent: chi chuyen PENDING mot lan. */
    void settle(Payment p, PaymentGateway.MoMoResult r) {
        if (!"PENDING".equals(p.getStatus())) return;               // da chot -> no-op
        if (!r.verified()) throw new ApiException(HttpStatus.BAD_REQUEST, "chu ky MoMo khong hop le");
        p.setRawResponse(r.rawResponse());
        if (r.amount() != p.getAmount()) {
            // KHONG throw: throw se rollback ca transaction va mat luon update FAILED nay.
            // Ghi nhan FAILED de doi soat, KHONG chot hoa don.
            p.setStatus("FAILED");
            return;
        }
        if (r.resultCode() == 0) {
            p.setStatus("SUCCEEDED");
            p.setProviderTxnId(r.transId());
            p.setPaidAt(Instant.now());
            Invoice inv = invoices.findById(p.getInvoiceId()).orElseThrow();
            chotHoaDonNeuDuTien(inv, p);
        } else if (DANG_XU_LY.contains(r.resultCode())) {
            // Chua quyet dinh — giu PENDING de lan confirm/IPN sau con chot duoc.
            return;
        } else {
            p.setStatus("FAILED");
        }
    }

    static PaymentResponse toResponse(Payment p) {
        return new PaymentResponse(p.getId(), p.getAmount(), p.getMethod(), p.getStatus(),
                p.getProviderTxnId(), p.getPaidAt());
    }
}
