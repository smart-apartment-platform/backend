package vn.edu.srp.billing.dto;
import jakarta.validation.constraints.*;
public record ItemRequest(@NotBlank @Size(max = 100) String name,
                          @PositiveOrZero long amount) { }
