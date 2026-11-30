package vn.edu.srp.residence.dto;

import java.time.LocalDate;

/**
 * Ket qua OCR CCCD tu AI Service (PaddleOCR, OcrService goi ai.service.url), tra ve cho Frontend de cu dan kiem tra.
 *
 * <p>Day la du lieu TAM THOI — chua duoc luu chinh thuc vao ho so cu dan.
 * Chi luu sau khi cu dan bam nut "Xac nhan thong tin" va goi /confirm-cccd.
 */
public record CccdOcrResult(
        String citizenId,
        String fullName,
        LocalDate dateOfBirth,
        String gender,
        String nationality,
        String hometown,
        String address,
        LocalDate issueDate,
        LocalDate expiryDate) {
}
