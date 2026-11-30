package vn.edu.srp.identity.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Quan tri vien tao tai khoan ho nguoi khac.
 *
 * <p>Khac {@code RegisterRequest} (nguoi dung tu dang ky, luon ra vai tro RESIDENT) o
 * cho request nay CHON duoc vai tro — vi vay gateway chi cho ADMIN goi.
 */
public record CreateUserRequest(
        @NotBlank @Size(min = 3, max = 50) String username,
        @NotBlank @Size(min = 8) String password,
        @NotBlank @Size(max = 100) String fullName,
        @Email @Size(max = 150) String email,
        @NotEmpty List<String> roles,
        @Size(max = 20) String idCard,
        @Size(max = 20) String apartmentCode,
        @Size(max = 10) String block,
        @Size(max = 10) String gender) {
}
