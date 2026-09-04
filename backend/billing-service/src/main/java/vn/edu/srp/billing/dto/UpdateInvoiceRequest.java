package vn.edu.srp.billing.dto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
public record UpdateInvoiceRequest(
        LocalDate dueDate,
        @Valid List<ItemRequest> items,   // null = giu nguyen; co gia tri = thay ca danh sach
        @Size(max = 500) String note,
        String status) { }                 // chi cho phep CANCELLED
