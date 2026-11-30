package vn.edu.srp.identity.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import vn.edu.srp.identity.service.AuthService;

public record RegisterRequest(
        @NotBlank @Size(min = 3, max = 50) String username,
        @NotBlank @Size(min = 8) String password,
        @NotBlank @Size(max = 100) String fullName,
        @Email @Size(max = 150) String email,
        // Bat buoc khi KHONG co inviteCode — AuthService.register kiem.
        @Size(max = 20) String idCard,
        @Size(max = 20) String apartmentCode,
        @Size(max = 10) String block,
        @Size(max = 10) String gender,
        // Ma moi cua chu ho: lien ket voi ho so cu dan co san, khong can cac truong tren.
        @Size(max = 12) String inviteCode,
        // Bat buoc khi co inviteCode: residence chi lien ket khi khop ngay sinh trong so ho.
        @PastOrPresent LocalDate ngaySinh) {
}
