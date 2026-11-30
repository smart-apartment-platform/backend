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
import vn.edu.srp.identity.dto.PermissionInfo;
import vn.edu.srp.identity.dto.UserPermissionsResponse;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.identity.exception.ApiException;
import vn.edu.srp.identity.exception.ApiExceptionHandler;
import vn.edu.srp.identity.service.PermissionService;
import vn.edu.srp.identity.config.SecurityConfig;

/** Tang HTTP cua phan quyen chi tiet. Chi ADMIN goi duoc — gateway chan o /identity/**. */
@WebMvcTest(PermissionController.class)
@ContextConfiguration(classes = { PermissionController.class, ApiExceptionHandler.class, SecurityConfig.class })
class PermissionControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean PermissionService service;

    private static final UUID CALLER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-0000000000bb");

    @Test
    @DisplayName("GET /permissions -> mang {code, label, description, grantableTo}")
    void catalog() throws Exception {
        when(service.catalog()).thenReturn(List.of(
                new PermissionInfo("DOOR_CONTROL", "Mở cửa từ xa", "mo ta", List.of("MANAGER"))));

        mockMvc.perform(get("/permissions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("DOOR_CONTROL"))
                .andExpect(jsonPath("$[0].label").value("Mở cửa từ xa"))
                .andExpect(jsonPath("$[0].description").value("mo ta"))
                .andExpect(jsonPath("$[0].grantableTo[0]").value("MANAGER"));
    }

    @Test
    @DisplayName("GET /users/{id}/permissions -> {userId, roles, permissions}")
    void getUserPermissions() throws Exception {
        when(service.get(USER_ID)).thenReturn(
                new UserPermissionsResponse(USER_ID, List.of("SECURITY"), List.of("REQUEST_MANAGE")));

        mockMvc.perform(get("/users/{id}/permissions", USER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(USER_ID.toString()))
                .andExpect(jsonPath("$.roles[0]").value("SECURITY"))
                .andExpect(jsonPath("$.permissions[0]").value("REQUEST_MANAGE"));
    }

    @Test
    @DisplayName("PUT /users/{id}/permissions -> goi service voi danh sach va nguoi cap tu X-User-Id")
    void replace() throws Exception {
        when(service.replace(eq(USER_ID), any(), eq(CALLER_ID))).thenReturn(
                new UserPermissionsResponse(USER_ID, List.of("SECURITY"), List.of("REQUEST_MANAGE", "NOTIFICATION_SEND")));

        mockMvc.perform(put("/users/{id}/permissions", USER_ID)
                        .header("X-User-Id", CALLER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"permissions":["REQUEST_MANAGE","NOTIFICATION_SEND"]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.permissions.length()").value(2));

        verify(service).replace(USER_ID, List.of("REQUEST_MANAGE", "NOTIFICATION_SEND"), CALLER_ID);
    }

    @Test
    @DisplayName("PUT thieu truong permissions -> 400")
    void missingPermissions() throws Exception {
        mockMvc.perform(put("/users/{id}/permissions", USER_ID)
                        .header("X-User-Id", CALLER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.permissions").exists());
    }

    @Test
    @DisplayName("loi nghiep vu (quyen khong cap duoc) -> 400 giu nguyen thong diep")
    void businessError() throws Exception {
        when(service.replace(any(), any(), any()))
                .thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "quyen DOOR_CONTROL khong cap duoc cho vai tro [SECURITY]"));

        mockMvc.perform(put("/users/{id}/permissions", USER_ID)
                        .header("X-User-Id", CALLER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"permissions":["DOOR_CONTROL"]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("quyen DOOR_CONTROL khong cap duoc cho vai tro [SECURITY]"));
    }
}
