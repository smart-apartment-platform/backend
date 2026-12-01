package vn.edu.srp.identity.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * residence-service goi khi ban quan ly tao tai khoan cho mot ho so cu dan da co. Vai tro co
 * dinh RESIDENT; ho ten/email lay tu ho so nen residence gui sang, nguoi dung khong nhap.
 */
public record TaoTaiKhoanCuDanRequest(
        @NotBlank @Size(min = 3, max = 50) String username,
        @NotBlank String password,
        @NotBlank @Size(max = 100) String fullName,
        @Email @Size(max = 150) String email) {
}
