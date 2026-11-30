package vn.edu.srp.billing.controller;

import org.junit.jupiter.api.Test;
import vn.edu.srp.billing.dto.PaymentResponse;
import vn.edu.srp.billing.dto.PendingBankTransferResponse;
import vn.edu.srp.billing.dto.ReviewBankTransferRequest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.entity.BankTransferChannel;
import vn.edu.srp.billing.config.BankTransferProperties;
import vn.edu.srp.billing.service.IdempotencyService;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.service.PaymentService;
import vn.edu.srp.billing.service.ResidentService;

class BankTransferControllerTest {
    BankTransferProperties settings = new BankTransferProperties();
    ResidentService residents = mock(ResidentService.class);
    InvoiceRepository invoices = mock(InvoiceRepository.class);
    PaymentService payments = mock(PaymentService.class);
    IdempotencyService idempotency = mock(IdempotencyService.class);
    BankTransferController controller = new BankTransferController(
            settings, residents, invoices, payments, idempotency);

    @Test
    void residentCannotReadTheManagementReviewQueue() {
        assertThatThrownBy(() -> controller.pending("RESIDENT"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("không đủ quyền");
        verifyNoInteractions(payments);
    }

    @Test
    void managerCanListPendingTransfersAndApproveOne() {
        UUID paymentId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        var queueItem = new PendingBankTransferResponse(
                paymentId, invoiceId, "INV-2026-0001", "A1-101", 100_000, Instant.now(), BankTransferChannel.MOMO_WALLET);
        when(payments.pendingBankTransfers()).thenReturn(List.of(queueItem));
        var updated = new PaymentResponse(paymentId, 100_000, "BANK_TRANSFER", "SUCCEEDED", null, Instant.now());
        when(payments.reviewBankTransfer(paymentId, true)).thenReturn(updated);

        assertThat(controller.pending("MANAGER")).containsExactly(queueItem);
        assertThat(controller.review("MANAGER", paymentId, new ReviewBankTransferRequest(true)))
                .isEqualTo(updated);
    }
}
