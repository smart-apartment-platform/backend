package vn.edu.srp.residence.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** Bao ve ghi nhan hang cho MOT cu dan (spec 2026-10-04 muc 4). Khop CHECK cua V25. */
public record CreateParcelRequest(
        @NotNull UUID residentId,
        @NotNull @Min(1) @Max(99) Integer quantity,
        @Size(max = 255) String note) {
}
