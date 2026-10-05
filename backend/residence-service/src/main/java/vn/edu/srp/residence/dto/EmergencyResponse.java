package vn.edu.srp.residence.dto;

import vn.edu.srp.residence.Emergency;
import vn.edu.srp.residence.EmergencyStatus;
import vn.edu.srp.residence.EmergencyType;

import java.time.Instant;
import java.util.UUID;

public record EmergencyResponse(UUID id, EmergencyType type, String note, String apartmentCode,
                                String block, Short floor, String reporterName, String reporterPhone,
                                EmergencyStatus status, Instant createdAt, Instant acknowledgedAt,
                                Instant resolvedAt, Instant cancelledAt, String resolutionNote,
                                Long responseSeconds, Long handleSeconds) {

    public static EmergencyResponse from(Emergency e) {
        return new EmergencyResponse(e.getId(), e.getType(), e.getNote(), e.getApartmentCode(),
                e.getBlock(), e.getFloor(), e.getReporterName(), e.getReporterPhone(), e.getStatus(),
                e.getCreatedAt(), e.getAcknowledgedAt(), e.getResolvedAt(), e.getCancelledAt(),
                e.getResolutionNote(), e.responseSeconds(), e.handleSeconds());
    }
}
