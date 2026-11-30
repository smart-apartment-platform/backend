package vn.edu.srp.identity.controller;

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
import vn.edu.srp.identity.exception.ApiException;
import vn.edu.srp.identity.exception.ApiExceptionHandler;
import vn.edu.srp.identity.service.AuthService;
import vn.edu.srp.identity.service.PasswordResetService;
import vn.edu.srp.identity.config.SecurityConfig;

/** Tang HTTP auth: ma trang thai, ProblemDetail va audit username. */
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
    @DisplayName("login sai mat khau -> 401 khong kem thong tin khoa tai khoan")
    void loginWrongPassword() throws Exception {
        when(authService.login(any())).thenThrow(new ApiException(HttpStatus.UNAUTHORIZED, "sai tai khoan hoac mat khau"));
        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"cudan01\",\"password\":\"x\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.remainingAttempts").doesNotExist())
                .andExpect(jsonPath("$.lockedUntil").doesNotExist())
                .andExpect(header().string("X-Audit-Username", "cudan01"));
    }

}
