package vn.edu.srp.identity.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

/**
 * Nguoi dung tu sua ho so cua CHINH MINH. Truong nao null thi giu nguyen.
 *
 * <p>Khac {@code UpdateUserRequest} (quan tri vien sua nguoi khac) o hai diem:
 * khong sua duoc vai tro va trang thai khoa — tu nang quyen cho minh la lo hong kinh dien;
 * va doi mat khau BAT BUOC kem mat khau hien tai.
 */
public record UpdateMeRequest(
        @Size(max = 100) String fullName,
        @Email @Size(max = 150) String email,
        String currentPassword,
        @Size(min = 8) String newPassword) {
}
