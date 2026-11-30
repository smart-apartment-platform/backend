package vn.edu.srp.billing.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import vn.edu.srp.billing.dto.*;
import java.util.UUID;
import vn.edu.srp.billing.service.IdempotencyService;
import vn.edu.srp.billing.service.MoMoCheckoutService;
import vn.edu.srp.billing.service.PaymentService;

@RestController
@RequestMapping("/invoices/{invoiceId}/payments")
public class PaymentController {
    private final PaymentService service;
    private final IdempotencyService idem;
    public PaymentController(PaymentService service, IdempotencyService idem) {
        this.service = service; this.idem = idem;
    }

    /**
     * Loi 3 (spec 1.3): ke toan bam "ghi nhan da thu" hai lan — double-click, hoac trinh duyet
     * retry khi mang chap chon — truoc day tao HAI payment SUCCEEDED tren cung mot hoa don, tuc
     * la ghi nhan thu thua tien that. Nay bat buoc Idempotency-Key.
     *
     * <p>Cho boc idempotency nam O DAY chu khong trong PaymentService, va do la rang buoc ky
     * thuat: {@code idem.run(..., () -> recordManual(...))} viet ben trong PaymentService la
     * self-invocation — khong di qua AOP proxy — nen {@code @Transactional} cua recordManual im
     * lang bien mat, dung cai bay ma Task 6 da tach MoMoCheckoutService de tranh. Controller la
     * mot bean KHAC nen loi goi service.recordManual(...) o day van qua proxy.
     *
     * <p>requireAdminAccess() chay TRUOC khi chiem khoa: mot RESIDENT khong duoc phep tieu mot Idempotency-Key
     * chi de nhan 403.
     *
     * <p>THAY DOI HANH VI API: endpoint nay tra <b>201 CREATED</b>, truoc Task 10 no tra 200.
     * Ma nay cung la thu duoc ghi vao {@code idempotency_key.status_code} va phat lai o lan gui
     * trung khoa, nen client nao dang so khop {@code === 200} phai sua theo.
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentResponse record(@RequestHeader("X-Roles") String roles,
                           @RequestHeader(value = "Idempotency-Key", required = false) String idemKey,
                           @PathVariable UUID invoiceId, @Valid @RequestBody RecordPaymentRequest req) {
        InvoiceController.requireAdminAccess(roles);
        // Ma hoa don nam trong chuoi endpoint (khong chi trong request_hash, vi hash khong doc
        // nguoc duoc): nguoi doi soat mo bang idempotency_key phai thay duoc khoa nay da thu cho
        // hoa don nao. Do dai toi da 15 + 36 + 9 = 60 ky tu, con trong VARCHAR(100).
        //
        // So tien vao request_hash: gui lai CUNG khoa voi so tien KHAC la loi cua client (422),
        // khong duoc am tham tra ve khoan thu cu nhu the da ghi nhan dung so moi.
        return idem.run(idemKey, "POST /invoices/" + invoiceId + "/payments",
                invoiceId + ":" + req.amount(),
                HttpStatus.CREATED, PaymentResponse.class, () -> service.recordManual(invoiceId, req));
    }
}
