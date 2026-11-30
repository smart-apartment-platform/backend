package vn.edu.srp.identity.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import vn.edu.srp.identity.exception.ApiException;

class PasswordPolicyTest {

    @Test
    @DisplayName("du 8 ky tu, co chu va so, khac username -> hop le")
    void valid() {
        assertThatCode(() -> PasswordPolicy.validate("cudan01", "MatKhau12")).doesNotThrowAnyException();
        assertThatCode(() -> PasswordPolicy.validate("cudan01", "mậtkhẩu9")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("ngan hon 8 ky tu -> 400")
    void tooShort() {
        assertThatThrownBy(() -> PasswordPolicy.validate("cudan01", "abc1234"))
                .isInstanceOf(ApiException.class)
                .hasMessage("Mật khẩu phải có ít nhất 8 ký tự")
                .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("thieu so hoac thieu chu -> 400")
    void needsLetterAndDigit() {
        assertThatThrownBy(() -> PasswordPolicy.validate("cudan01", "chiCoChuThoi"))
                .isInstanceOf(ApiException.class).hasMessage("Mật khẩu phải có cả chữ và số");
        assertThatThrownBy(() -> PasswordPolicy.validate("cudan01", "12345678"))
                .isInstanceOf(ApiException.class).hasMessage("Mật khẩu phải có cả chữ và số");
    }

    @Test
    @DisplayName("trung username (khong phan biet hoa thuong) -> 400")
    void notUsername() {
        assertThatThrownBy(() -> PasswordPolicy.validate("cudan0123", "CuDan0123"))
                .isInstanceOf(ApiException.class).hasMessage("Mật khẩu không được trùng tên đăng nhập");
    }

    @Test
    @DisplayName("null -> 400 thay vi NPE")
    void nullPassword() {
        assertThatThrownBy(() -> PasswordPolicy.validate("cudan01", null))
                .isInstanceOf(ApiException.class).hasMessage("Mật khẩu phải có ít nhất 8 ký tự");
    }
}
