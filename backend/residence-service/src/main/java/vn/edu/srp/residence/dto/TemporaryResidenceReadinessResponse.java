package vn.edu.srp.residence.dto;

import java.util.List;
import java.util.UUID;

/** Trạng thái hồ sơ phục vụ đăng ký tạm trú nội bộ của ban quản lý. */
public record TemporaryResidenceReadinessResponse(
        UUID residentId,
        UUID userId,
        String residentName,
        String block,
        String apartment,
        String verificationStatus,
        boolean profileComplete,
        boolean registered,
        List<String> missingFields,
        UUID householdId
) {}
