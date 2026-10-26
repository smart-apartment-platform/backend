package vn.edu.srp.identity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Tang HTTP cua #1 va #7: ma trang thai va cac property mo rong cua ProblemDetail. */
@WebMvcTest(AuthController.class)
@ContextConfiguration(classes = { AuthController.class, ApiExceptionHandler.class, SecurityConfig.class })
class AuthControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean AuthService authService;
    @MockitoBean PasswordResetService passwordResetService;

    @Test
    @DisplayName("forgot-password -> 202 body rong")
    void forgot() throws Exception {
        mockMvc.perform(post("/auth/forgot-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"cudan01\"}"))
                .andExpect(status().isAccepted())
                .andExpect(content().string(""));
        verify(passwordResetService).forgot("cudan01");
    }

    @Test
    @DisplayName("forgot-password thieu login -> van 202")
    void forgotBlank() throws Exception {
        mockMvc.perform(post("/auth/forgot-password").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isAccepted());
    }

    @Test
    @DisplayName("reset-password -> 204")
    void reset() throws Exception {
        mockMvc.perform(post("/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"abc\",\"newPassword\":\"MatKhauMoi9\"}"))
                .andExpect(status().isNoContent());
        verify(passwordResetService).reset("abc", "MatKhauMoi9");
    }

    @Test
    @DisplayName("reset-password token hong -> 400 ProblemDetail")
    void resetInvalid() throws Exception {
        doThrow(new ApiException(HttpStatus.BAD_REQUEST, "Liên kết đặt lại mật khẩu không hợp lệ hoặc đã hết hạn"))
                .when(passwordResetService).reset("x", "MatKhauMoi9");
        mockMvc.perform(post("/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"x\",\"newPassword\":\"MatKhauMoi9\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Liên kết đặt lại mật khẩu không hợp lệ hoặc đã hết hạn"));
    }

    @Test
    @DisplayName("login bi khoa -> 423 kem lockedUntil")
    void loginLocked() throws Exception {
        when(authService.login(any())).thenThrow(new ApiException(HttpStatus.LOCKED, "Tài khoản tạm khóa")
                .with("lockedUntil", "2026-10-26T01:15:00Z"));
        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"cudan01\",\"password\":\"x\"}"))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.status").value(423))
                .andExpect(jsonPath("$.lockedUntil").value("2026-10-26T01:15:00Z"));
    }

    @Test
    @DisplayName("login sai mat khau -> 401 kem remainingAttempts")
    void loginWrongPassword() throws Exception {
        when(authService.login(any())).thenThrow(new ApiException(HttpStatus.UNAUTHORIZED, "sai tai khoan hoac mat khau")
                .with("remainingAttempts", 3));
        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"cudan01\",\"password\":\"x\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.remainingAttempts").value(3))
                .andExpect(header().string("X-Audit-Username", "cudan01"));
    }

    @Test
    @DisplayName("login bi khoa van gan ten dang nhap cho nhat ky thao tac o gateway")
    void loginLockedCoHeaderAudit() throws Exception {
        when(authService.login(any())).thenThrow(new ApiException(HttpStatus.LOCKED, "Tài khoản tạm khóa"));
        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\" baove01 \",\"password\":\"x\"}"))
                .andExpect(status().isLocked())
                .andExpect(header().string("X-Audit-Username", "baove01"));
    }
}
