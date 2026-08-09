package vn.edu.srp.identity.dto;

import jakarta.validation.constraints.NotBlank;

/** Dung chung cho /auth/refresh va /auth/logout — ca hai chi nhan mot truong. */
public record RefreshRequest(@NotBlank String refreshToken) {
}
