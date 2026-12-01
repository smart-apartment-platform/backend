package vn.edu.srp.residence.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Ban quan ly tao tai khoan dang nhap cho mot ho so cu dan. Quy tac mat khau kiem o identity. */
public record TaoTaiKhoanRequest(
        @NotBlank @Size(min = 3, max = 50) String username,
        @NotBlank String password) {
}
