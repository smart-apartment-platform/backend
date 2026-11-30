package vn.edu.srp.billing.controller;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;
import vn.edu.srp.billing.dto.TransactionResponse;
import vn.edu.srp.billing.dto.MyInvoicesResponse;
import vn.edu.srp.billing.dto.InvoiceResponse;
import vn.edu.srp.billing.dto.PayResponse;
import vn.edu.srp.common.web.PageResponse;

import java.time.LocalDate;
import java.util.UUID;
import vn.edu.srp.billing.service.InvoiceService;
import vn.edu.srp.billing.service.ResidentPaymentService;

/**
 * Duong danh cho cu dan. Tien to /toi la CO Y: viec loc theo can ho nam trong chinh
 * duong dan, khong the quen goi ham loc nhu khi noi quyen tren endpoint quan tri.
 * X-User-Id do gateway ghi tu JWT (JwtClaimsRelayFilter xoa header client tu gui).
 */
@RestController
public class ResidentBillingController {

    private final InvoiceService service;
    private final ResidentPaymentService residentPaymentService;

    ResidentBillingController(InvoiceService service, ResidentPaymentService residentPaymentService) {
        this.service = service; this.residentPaymentService = residentPaymentService;
    }

    @GetMapping("/invoices/toi")
    MyInvoicesResponse myInvoices(@RequestHeader("X-User-Id") String userId,
                                  @RequestParam(required = false) String period,
                                  @RequestParam(required = false) String status,
                                  @RequestParam(required = false) Integer page,
                                  @RequestParam(required = false) Integer size) {
        return service.myInvoices(userId, period, status, page, size);
    }

    @GetMapping("/invoices/toi/{id}")
    InvoiceResponse myInvoiceDetail(@RequestHeader("X-User-Id") String userId, @PathVariable UUID id) {
        return service.myInvoiceDetail(userId, id);
    }

    /**
     * Cay 3.2. Idempotency-Key la {@code required = false} o tang HTTP de thieu header ra 400 cua
     * ta ("thieu hoac sai header Idempotency-Key") thay vi 400 tho cua Spring — client can biet
     * PHAI gui gi, va thong diep cua Spring khong noi dieu do.
     */
    @PostMapping("/invoices/toi/{id}/pay/momo")
    PayResponse pay(@RequestHeader("X-User-Id") String userId,
                        @RequestHeader(value = "Idempotency-Key", required = false) String idemKey,
                        @PathVariable UUID id) {
        return residentPaymentService.payMyInvoice(userId, id, idemKey);
    }

    /** Cay 3.3. from/to la ngay lich (yyyy-MM-dd); to duoc tinh HET ngay do. */
    @GetMapping("/payments/toi")
    PageResponse<TransactionResponse> paymentHistory(@RequestHeader("X-User-Id") String userId,
                                   @RequestParam(required = false)
                                   @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                   @RequestParam(required = false)
                                   @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                   @RequestParam(required = false) Integer page,
                                   @RequestParam(required = false) Integer size) {
        return residentPaymentService.myPaymentHistory(userId, from, to, page, size);
    }

    @GetMapping("/payments/toi/{id}")
    TransactionResponse transactionDetail(@RequestHeader("X-User-Id") String userId,
                                     @PathVariable UUID id) {
        return residentPaymentService.myTransactionDetail(userId, id);
    }
}
