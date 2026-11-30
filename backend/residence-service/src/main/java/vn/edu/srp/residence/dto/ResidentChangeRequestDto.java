package vn.edu.srp.residence.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public final class ResidentChangeRequestDto {
    private ResidentChangeRequestDto() {}

    public record ChangeRequest(UUID id, UUID residentId, String residentName, String apartmentCode,
                         Map<String, String> changes, Map<String, String> oldValues, String reason, String status,
                         String reviewNote, Instant createdAt, Instant reviewedAt) {}

    /** Khoa trong changes duoc kiem o service (khoa la -> 400). */
    public record Create(Map<String, String> changes, @Size(max = 1000) String reason) {}

    public record Approve(@Size(max = 1000) String note) {}

    public record Reject(@NotBlank @Size(max = 1000) String note) {}
}
