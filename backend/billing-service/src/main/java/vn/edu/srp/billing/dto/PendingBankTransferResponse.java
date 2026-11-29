package vn.edu.srp.billing.dto;

import java.time.Instant;
import java.util.UUID;

public record PendingBankTransferResponse(UUID paymentId, UUID invoiceId, String invoiceCode,
                                         String apartmentCode, long amount, Instant reportedAt) { }
