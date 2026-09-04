package vn.edu.srp.billing.dto;
import java.time.Instant;
import java.util.UUID;
public record PaymentResponse(UUID id, long amount, String method, String status,
                              String providerTxnId, Instant paidAt) { }
