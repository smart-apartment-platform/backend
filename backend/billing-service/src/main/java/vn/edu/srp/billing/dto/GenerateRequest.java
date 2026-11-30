package vn.edu.srp.billing.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.LocalDate;
import java.util.List;

/**
 * Tao hoa don hang loat.
 *
 * <p>Giao dien gui THANG danh sach ma can, khong gui bo loc toa/tang. Ly do: ban doc
 * cuc bo `apartment_read` o billing khong co cot `floor` (payload apartment.events chi
 * mang apartmentId/code/status/monthlyFee, con `block` duoc suy ra tu tien to ma can),
 * nen loc tang o day se phai them cot + doi payload su kien xuyen hai dich vu.
 *
 * <p>Doi lai, giao dien co san danh muc can ho day du tu residence — no tu loc roi gui
 * ket qua. Khung xem truoc va thu thuc su duoc tao vi the LUON la mot danh sach.
 *
 * @param apartmentCodes de trong nghia la moi can dang o (giu hanh vi cu cua endpoint)
 */
public record GenerateRequest(
        @NotBlank @Pattern(regexp = "\\d{4}-(0[1-9]|1[0-2])", message = "period phai dang YYYY-MM") String period,
        @NotNull LocalDate dueDate,
        List<String> apartmentCodes) {
}
