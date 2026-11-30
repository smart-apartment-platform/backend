package vn.edu.srp.billing.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import vn.edu.srp.billing.dto.*;
import java.util.Map;
import java.util.UUID;
import vn.edu.srp.billing.service.MoMoCheckoutService;
import vn.edu.srp.billing.service.PaymentService;
import vn.edu.srp.billing.service.ResidentPaymentService;

@RestController
public class MoMoPaymentController {
    private final PaymentService service;
    private final MoMoCheckoutService checkout;
    private final ResidentPaymentService residentPaymentService;
    MoMoPaymentController(PaymentService service, MoMoCheckoutService checkout,
                          ResidentPaymentService residentPaymentService) {
        this.service = service; this.checkout = checkout; this.residentPaymentService = residentPaymentService;
    }

    @PostMapping("/invoices/{id}/pay/momo")
    PayResponse pay(@RequestHeader("X-Roles") String roles, @PathVariable UUID id) {
        InvoiceController.requireAdminAccess(roles);
        return checkout.startMoMo(id);
    }

    /**
     * Loi 4: truoc day day la InvoiceController.requireAdminAccess(roles) — chi ADMIN/MANAGER — nen cu dan tra tien xong, MoMo
     * da ve /billing/return, trang do goi confirm va nhan 403. Luong thanh toan cua cu dan dut
     * ngay o buoc cuoi. Nay RESIDENT goi duoc, nhung chi tren giao dich cua can ho minh; phep
     * kiem do nam trong ResidentPaymentService chu khong o day, de khong ai lo bo qua no.
     */
    @GetMapping("/payments/{orderId}/confirm")
    PaymentResponse confirm(@RequestHeader("X-Roles") String roles,
                            @RequestHeader(value = "X-User-Id", required = false) String userId,
                            @PathVariable String orderId) {
        return residentPaymentService.confirmForResident(roles, userId, orderId);
    }

    // MoMo goi server-to-server, khong co JWT -> duong PUBLIC o gateway. Khong doc X-Roles.
    @PostMapping("/payments/momo/ipn")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void ipn(@RequestBody Map<String, String> body) { service.handleIpn(body); }
}
