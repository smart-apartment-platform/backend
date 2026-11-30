package vn.edu.srp.identity.util;

import org.springframework.http.HttpStatus;
import vn.edu.srp.identity.exception.ApiException;

/**
 * Goi P1 #7: chinh sach mat khau, ap MOI LUC DAT mat khau moi (tao user, dang ky, doi mat khau
 * /auth/me, admin dat lai, reset qua email). KHONG ap khi dang nhap: mat khau seed cu van dung duoc.
 */
public final class PasswordPolicy {

    static final int MIN_LENGTH = 8;

    private PasswordPolicy() {
    }

    public static void validate(String username, String password) {
        if (password == null || password.length() < MIN_LENGTH) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Mật khẩu phải có ít nhất 8 ký tự");
        }
        boolean hasLetter = password.chars().anyMatch(Character::isLetter);
        boolean hasDigit = password.chars().anyMatch(Character::isDigit);
        if (!hasLetter || !hasDigit) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Mật khẩu phải có cả chữ và số");
        }
        if (username != null && password.equalsIgnoreCase(username)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Mật khẩu không được trùng tên đăng nhập");
        }
    }
}
