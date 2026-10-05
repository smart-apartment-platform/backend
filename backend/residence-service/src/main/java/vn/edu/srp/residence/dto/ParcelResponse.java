package vn.edu.srp.residence.dto;

import java.time.Instant;
import java.util.UUID;

/** Mot don hang ship. Ten truong la khoa JSON ma frontend dung (spec 2026-10-04 muc 4). */
public record ParcelResponse(
        UUID id,
        UUID residentId,
        UUID recipientUserId,
        String residentName,
        String apartmentCode,
        int quantity,
        String note,
        String status,
        Instant receivedAt,
        Instant requestedAt,
        Instant closedAt) {
}
