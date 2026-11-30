package vn.edu.srp.billing.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import vn.edu.srp.billing.dto.BankTransferSettingsResponse;
import vn.edu.srp.billing.dto.PaymentResponse;
import vn.edu.srp.billing.dto.PendingBankTransferResponse;
import vn.edu.srp.billing.dto.ReviewBankTransferRequest;

import java.util.List;
import java.util.UUID;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.entity.BankTransferChannel;
import vn.edu.srp.billing.config.BankTransferProperties;
import vn.edu.srp.billing.service.IdempotencyService;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.service.PaymentService;
import vn.edu.srp.billing.service.ResidentService;

@RestController
public class BankTransferController {
    private final BankTransferProperties settings;
    private final ResidentService residents;
    private final InvoiceRepository invoices;
    private final PaymentService payments;
    private final IdempotencyService idempotency;

    BankTransferController(BankTransferProperties settings, ResidentService residents,
                           InvoiceRepository invoices, PaymentService payments,
                           IdempotencyService idempotency) {
        this.settings = settings;
        this.residents = residents;
        this.invoices = invoices;
        this.payments = payments;
        this.idempotency = idempotency;
    }

    @GetMapping("/bank-transfers/config")
    BankTransferSettingsResponse config(@RequestHeader("X-User-Id") String userId) {
        residents.myApartment(userId);
        return settings.response();
    }

    @PostMapping("/invoices/toi/{invoiceId}/bank-transfers")
    @ResponseStatus(HttpStatus.CREATED)
    PaymentResponse reportTransferred(@RequestHeader("X-User-Id") String userId,
                                      @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                      @PathVariable UUID invoiceId,
                                      @RequestParam(defaultValue = "BANK") BankTransferChannel channel) {
        String apartment = residents.myApartment(userId);
        Invoice invoice = invoices.findById(invoiceId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "không tìm thấy hóa đơn"));
        if (!apartment.equals(invoice.getApartmentCode())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "không tìm thấy hóa đơn");
        }
        settings.requireAvailable(channel);
        String fingerprint = channel == BankTransferChannel.BANK
                ? invoiceId.toString() : invoiceId + ":" + channel.name();
        return idempotency.run(key, "POST /invoices/toi/" + invoiceId + "/bank-transfers",
                fingerprint, HttpStatus.CREATED, PaymentResponse.class,
                () -> payments.requestBankTransfer(invoiceId, channel));
    }

    @GetMapping("/payments/bank-transfers/pending")
    List<PendingBankTransferResponse> pending(@RequestHeader("X-Roles") String roles) {
        requireManager(roles);
        return payments.pendingBankTransfers();
    }

    @PostMapping("/payments/bank-transfers/{paymentId}/review")
    PaymentResponse review(@RequestHeader("X-Roles") String roles,
                           @PathVariable UUID paymentId,
                           @Valid @RequestBody ReviewBankTransferRequest request) {
        requireManager(roles);
        return payments.reviewBankTransfer(paymentId, request.approved());
    }

    private static void requireManager(String roles) {
        if (!InvoiceController.isAdmin(roles)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "không đủ quyền xử lý chuyển khoản");
        }
    }
}
