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

import vn.edu.srp.common.web.PageResponse;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.identity.exception.ApiException;
import vn.edu.srp.identity.exception.ApiExceptionHandler;
import vn.edu.srp.identity.IdentityServiceApplication;
import vn.edu.srp.identity.config.SecurityConfig;
import vn.edu.srp.identity.service.UserService;
import vn.edu.srp.identity.service.UserServiceTest;

/**
 * Kiem thu tang HTTP: rang buoc du lieu vao, ma trang thai, va dinh dang loi RFC 7807.
 *
 * <p>Nghiep vu da co {@link UserServiceTest} lo, o day service duoc thay bang mock.
 */
@WebMvcTest(UserController.class)
// Nap dung SecurityConfig cua ung dung. Thieu dong nay thi slice test dung cau hinh mac
// dinh cua Spring Security (bat CSRF + httpBasic) -> POST/DELETE tra 403 va GET tra 401,
// khong phan anh cach dich vu chay that (tin gateway, moi request deu permitAll).
// Chi dinh context tuong minh de khong nap IdentityServiceApplication. Lop ung dung co
// @EnableJpaRepositories de nhan OutboxRepository, trong khi web slice khong khoi tao
// entityManagerFactory, khien test hong truoc khi chay request.
@ContextConfiguration(classes = { UserController.class, ApiExceptionHandler.class, SecurityConfig.class })
class UserControllerTest {

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    UserService userService;

    private static final UUID CALLER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Test
    @DisplayName("mat khau ngan hon 8 ky tu -> 400 kem danh sach loi tung truong")
    void passwordTooShort() throws Exception {
        mockMvc.perform(post("/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"letan","password":"123","fullName":"Le Tan","roles":["MANAGER"]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("du lieu gui len khong hop le"))
                .andExpect(jsonPath("$.errors.password").exists());
    }

    @Test
    @DisplayName("thieu vai tro -> 400, khong cham toi service")
    void missingRole() throws Exception {
        mockMvc.perform(post("/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"letan","password":"MatKhau12345","fullName":"Le Tan","roles":[]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.roles").exists());
    }

    @Test
    @DisplayName("email sai dinh dang -> 400")
    void invalidEmail() throws Exception {
        mockMvc.perform(post("/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"letan","password":"MatKhau12345","fullName":"Le Tan",
                                 "email":"khong-phai-email","roles":["MANAGER"]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").exists());
    }

    @Test
    @DisplayName("xoa thanh cong -> 204 va truyen dung id nguoi goi tu header")
    void deleteSucceeds() throws Exception {
        UUID targetId = UUID.randomUUID();

        mockMvc.perform(delete("/users/{id}", targetId).header("X-User-Id", CALLER_ID))
                .andExpect(status().isNoContent());

        // Gateway ghi header nay; thieu no thi khong chan duoc "tu xoa chinh minh".
        verify(userService).delete(eq(targetId), eq(CALLER_ID));
    }

    @Test
    @DisplayName("thieu header X-User-Id -> 400, khong am tham coi nguoi goi la vo danh")
    void missingCallerHeader() throws Exception {
        mockMvc.perform(delete("/users/{id}", UUID.randomUUID()))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("loi nghiep vu tu service -> giu nguyen ma trang thai va cau giai thich")
    void businessErrorPreserved() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new ApiException(HttpStatus.CONFLICT, "khong the tu xoa tai khoan cua chinh minh"))
                .when(userService).delete(any(), any());

        mockMvc.perform(delete("/users/{id}", id).header("X-User-Id", CALLER_ID))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("khong the tu xoa tai khoan cua chinh minh"))
                .andExpect(jsonPath("$.title").value("Conflict"));
    }

    @Test
    @DisplayName("liet ke -> 200 va tra ve mang JSON")
    void list() throws Exception {
        when(userService.list(null, null)).thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/users"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.total").value(0));
    }
}
