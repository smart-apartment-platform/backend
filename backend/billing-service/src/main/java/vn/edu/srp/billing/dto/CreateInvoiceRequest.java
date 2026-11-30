package vn.edu.srp.billing.dto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.List;
public record CreateInvoiceRequest(
        @NotBlank @Size(max = 20) String apartmentCode,
        @NotBlank @Pattern(regexp = "\\d{4}-(0[1-9]|1[0-2])", message = "period phai dang YYYY-MM") String period,
        @NotNull LocalDate dueDate,
        @NotEmpty @Valid List<ItemRequest> items,
        @Size(max = 500) String note) { }
