package vn.edu.srp.billing.dto;
import jakarta.validation.constraints.Positive;
public record RecordPaymentRequest(@Positive long amount) { }
