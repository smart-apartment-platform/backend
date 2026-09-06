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
        @com.fasterxml.jackson.annotation.JsonProperty("username") @NotBlank @Size(min = 3, max = 50) String username,
        @com.fasterxml.jackson.annotation.JsonProperty("password") @NotBlank @Size(min = 8) String password,
        @com.fasterxml.jackson.annotation.JsonProperty("fullName") @NotBlank @Size(max = 100) String fullName,
        @com.fasterxml.jackson.annotation.JsonProperty("email") @Email @Size(max = 150) String email,
        @com.fasterxml.jackson.annotation.JsonProperty("roles") @NotEmpty List<String> roles,
        @com.fasterxml.jackson.annotation.JsonProperty("idCard") @Size(max = 20) String idCard,
        @com.fasterxml.jackson.annotation.JsonProperty("apartmentCode") @Size(max = 20) String apartmentCode,
        @com.fasterxml.jackson.annotation.JsonProperty("block") @Size(max = 10) String block,
        @com.fasterxml.jackson.annotation.JsonProperty("gender") @Size(max = 10) String gender) {
}
