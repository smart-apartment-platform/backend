package vn.edu.srp.billing.dto;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
public record InvoiceResponse(UUID id, String code, String apartmentCode, String period,
                              String status, LocalDate issueDate, LocalDate dueDate,
                              long totalAmount, String note,
                              List<InvoiceItemResponse> items, List<PaymentResponse> payments) { }
