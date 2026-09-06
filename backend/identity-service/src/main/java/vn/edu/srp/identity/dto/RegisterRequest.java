package vn.edu.srp.identity.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank @Size(min = 3, max = 50) String username,
        @NotBlank @Size(min = 8) String password,
        @NotBlank @Size(max = 100) String fullName,
        @Email @Size(max = 150) String email,
        @NotBlank @Size(max = 20) String idCard,
        @NotBlank @Size(max = 20) String apartmentCode,
        @NotBlank @Size(max = 10) String block,
        @NotBlank @Size(max = 10) String gender) {
}
