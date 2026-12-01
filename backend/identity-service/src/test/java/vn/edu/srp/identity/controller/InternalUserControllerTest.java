package vn.edu.srp.identity.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import vn.edu.srp.identity.dto.TaiKhoanCuDanResponse;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.identity.config.SecurityConfig;
import vn.edu.srp.identity.exception.ApiExceptionHandler;
import vn.edu.srp.identity.service.UserService;

@WebMvcTest(InternalUserController.class)
@ContextConfiguration(classes = { InternalUserController.class, ApiExceptionHandler.class, SecurityConfig.class })
class InternalUserControllerTest {

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    UserService userService;

    @Test
    @DisplayName("POST /internal/users/resident -> 201 {userId, username}")
    void tao() throws Exception {
        UUID id = UUID.fromString("00000000-0000-0000-0000-0000000000bb");
        when(userService.taoTaiKhoanCuDan(any())).thenReturn(new TaiKhoanCuDanResponse(id, "khoa.nguyen"));

        mockMvc.perform(post("/internal/users/resident").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"khoa.nguyen\",\"password\":\"MatKhau123\",\"fullName\":\"Nguyen Minh Khoa\",\"email\":null}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(id.toString()))
                .andExpect(jsonPath("$.username").value("khoa.nguyen"));
    }

    @Test
    @DisplayName("thieu username -> 400, khong goi service")
    void thieuUsername() throws Exception {
        mockMvc.perform(post("/internal/users/resident").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"MatKhau123\",\"fullName\":\"A\"}"))
                .andExpect(status().isBadRequest());
        verify(userService, never()).taoTaiKhoanCuDan(any());
    }
}
