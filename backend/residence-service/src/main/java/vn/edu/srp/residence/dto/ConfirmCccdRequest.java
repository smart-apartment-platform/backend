package vn.edu.srp.residence.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Yeu cau xac nhan thong tin CCCD sau khi cu dan da kiem tra ket qua OCR.
 *
 * <p>Frontend gui len chinh xac cac truong ma FPT.AI tra ve. Backend dung de
 * luu chinh thuc vao ho so cu dan va chuyen trang thai thanh VERIFIED.
 */
public record ConfirmCccdRequest(
        @NotBlank @Size(max = 20) String citizenId,
        @NotBlank @Size(max = 100) String fullName,
        LocalDate dateOfBirth,
        @Size(max = 10) String gender,
        @Size(max = 100) String nationality,
        @Size(max = 1000) String address,
        LocalDate issueDate,
        LocalDate expiryDate) {
}
