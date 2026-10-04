package vn.edu.srp.residence.dto;

import java.time.LocalDate;
import java.util.UUID;

public record TemporaryResidenceRegistrationResponse(
        UUID residentId,
        UUID householdId,
        String apartment,
        String status,
        LocalDate moveInDate,
        String message
) {}
