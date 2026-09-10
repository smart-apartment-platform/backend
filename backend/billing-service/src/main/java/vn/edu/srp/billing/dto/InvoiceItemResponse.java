package vn.edu.srp.billing.dto;
import java.util.UUID;
public record InvoiceItemResponse(UUID id, String name, long amount, String feeTypeCode) { }
