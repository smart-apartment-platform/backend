package vn.edu.srp.billing;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import vn.edu.srp.billing.dto.*;
import java.util.Map;
import java.util.UUID;

@RestController
public class MoMoPaymentController {
    private final PaymentService service;
    MoMoPaymentController(PaymentService service) { this.service = service; }

    @PostMapping("/invoices/{id}/pay/momo")
    PayResponse pay(@RequestHeader("X-Roles") String roles, @PathVariable UUID id) {
        InvoiceController.chanGhi(roles);
        return service.startMoMo(id);
    }

    @GetMapping("/payments/{orderId}/confirm")
    PaymentResponse confirm(@RequestHeader("X-Roles") String roles, @PathVariable String orderId) {
        InvoiceController.chanGhi(roles);
        return service.confirm(orderId);
    }

    // MoMo goi server-to-server, khong co JWT -> duong PUBLIC o gateway. Khong doc X-Roles.
    @PostMapping("/payments/momo/ipn")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void ipn(@RequestBody Map<String, String> body) { service.handleIpn(body); }
}
