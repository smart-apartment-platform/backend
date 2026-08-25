package vn.edu.srp.residence.dto;

import java.time.LocalDate;
import java.util.UUID;

/** Mot cu dan tra ve cho man hinh danh ba. */
public record ResidentResponse(
        UUID id,
        String fullName,
        String block,
        String apartmentCode,
        String phone,
        String email,
        String idCard,
        String gender,
        String status,
        LocalDate joinDate,
        String avatarUrl) {
}
