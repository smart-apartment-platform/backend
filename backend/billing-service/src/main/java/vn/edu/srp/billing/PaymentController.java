package vn.edu.srp.billing;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import vn.edu.srp.billing.dto.*;
import java.util.UUID;

@RestController
@RequestMapping("/invoices/{invoiceId}/payments")
public class PaymentController {
    private final PaymentService service;
    PaymentController(PaymentService service) { this.service = service; }

    @PostMapping
    PaymentResponse record(@RequestHeader("X-Roles") String roles,
                           @PathVariable UUID invoiceId, @Valid @RequestBody RecordPaymentRequest req) {
        InvoiceController.chanGhi(roles);
        return service.recordManual(invoiceId, req);
    }
}
