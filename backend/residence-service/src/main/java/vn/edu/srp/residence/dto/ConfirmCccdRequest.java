package vn.edu.srp.residence.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Yeu cau xac nhan thong tin CCCD sau khi cu dan da kiem tra ket qua OCR.
 *
 * <p>Frontend gui len chinh xac cac truong ma OCR (AI Service) tra ve. Backend dung de
 * luu chinh thuc vao ho so cu dan va chuyen trang thai thanh VERIFIED.
 */
public record ConfirmCccdRequest(
        @NotBlank @Size(max = 20) @Pattern(regexp = "\\d{9}|\\d{12}", message = "CCCD phai co 9 hoac 12 chu so") String citizenId,
        @NotBlank @Size(max = 100) String fullName,
        LocalDate dateOfBirth,
        @Size(max = 10) String gender,
        @Size(max = 100) String nationality,
        @Size(max = 1000) String hometown,
        @Size(max = 1000) String address,
        LocalDate issueDate,
        LocalDate expiryDate) {
}
