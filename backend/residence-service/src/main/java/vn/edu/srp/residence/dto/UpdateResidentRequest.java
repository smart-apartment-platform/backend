package vn.edu.srp.residence.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Cap nhat mot phan: truong nao null thi giu nguyen.
 *
 * <p>Khong co {@code idCard}: doi CCCD nghia la mot con nguoi khac chu khong phai sua
 * thong tin — truong hop do phai tao ban ghi moi.
 */
public record UpdateResidentRequest(
        // @Size khong chan duoc chuoi rong: PATCH {"fullName":""} se lot qua validate roi
        // ghi "" vao cot NOT NULL, va phat tiep ten rong qua su kien. @Pattern voi \S bat
        // buoc co it nhat mot ky tu khong phai khoang trang — van cho phep null (khong gui).
        @Pattern(regexp = ".*\\S.*", message = "khong duoc de trong") @Size(max = 100) String fullName,
        @Pattern(regexp = ".*\\S.*", message = "khong duoc de trong") @Size(max = 10) String block,
        @Pattern(regexp = ".*\\S.*", message = "khong duoc de trong") @Size(max = 20) String apartmentCode,
        @Pattern(regexp = "^$|^0\\d{9}$", message = "so dien thoai phai gom 10 chu so va bat dau bang 0")
        String phone,
        @Email @Size(max = 150) String email,
        String gender,
        String status,
        LocalDate joinDate,
        @Size(max = 500) String avatarUrl) {
}
