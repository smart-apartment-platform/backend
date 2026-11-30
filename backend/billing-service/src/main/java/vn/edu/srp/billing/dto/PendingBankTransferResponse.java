package vn.edu.srp.billing.dto;

import java.time.Instant;
import java.util.UUID;
import vn.edu.srp.billing.entity.BankTransferChannel;

public record PendingBankTransferResponse(UUID paymentId, UUID invoiceId, String invoiceCode,
                                         String apartmentCode, long amount, Instant reportedAt,
                                         BankTransferChannel transferChannel) {
    public PendingBankTransferResponse {
        if (transferChannel == null) transferChannel = BankTransferChannel.BANK;
    }
}
