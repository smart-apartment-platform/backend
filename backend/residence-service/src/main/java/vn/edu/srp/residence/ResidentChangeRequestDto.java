package vn.edu.srp.residence;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

final class ResidentChangeRequestDto {
    private ResidentChangeRequestDto() {}

    record ChangeRequest(UUID id, UUID residentId, String residentName, String apartmentCode,
                         Map<String, String> changes, Map<String, String> oldValues, String reason, String status,
                         String reviewNote, Instant createdAt, Instant reviewedAt) {}

    /** Khoa trong changes duoc kiem o service (khoa la -> 400). */
    record Create(Map<String, String> changes, @Size(max = 1000) String reason) {}

    record Approve(@Size(max = 1000) String note) {}

    record Reject(@NotBlank @Size(max = 1000) String note) {}
}
