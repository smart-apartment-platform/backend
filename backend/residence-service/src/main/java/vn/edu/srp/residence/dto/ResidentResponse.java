package vn.edu.srp.residence.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Mot cu dan tra ve cho man hinh danh ba va trang thai xac thuc CCCD. */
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
        String avatarUrl,
        // --- Trang thai xac thuc CCCD (tu V5__verification.sql) ---
        UUID userId,
        String verificationStatus,
        LocalDate dateOfBirth,
        String nationality,
        String hometown,
        String address,
        LocalDate issueDate,
        LocalDate expiryDate,
        Instant verifiedAt) {
}
