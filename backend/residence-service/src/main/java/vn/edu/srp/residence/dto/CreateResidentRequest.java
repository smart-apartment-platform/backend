package vn.edu.srp.residence.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record CreateResidentRequest(
        @NotBlank @Size(max = 100) String fullName,
        @NotBlank @Size(max = 10) String block,
        @NotBlank @Size(max = 20) String apartmentCode,

        // So dien thoai Viet Nam: 10 chu so, bat dau bang 0.
        @Pattern(regexp = "^$|^0\\d{9}$", message = "so dien thoai phai gom 10 chu so va bat dau bang 0")
        String phone,

        @Email @Size(max = 150) String email,

        // CCCD 12 so (hoac CMND 9 so cu).
        @NotBlank @Pattern(regexp = "^\\d{9}$|^\\d{12}$", message = "CCCD phai co 12 chu so (hoac CMND 9 chu so)")
        String idCard,

        @NotBlank String gender,
        @NotBlank String status,
        @NotNull LocalDate joinDate,
        @Size(max = 500) String avatarUrl) {
}
