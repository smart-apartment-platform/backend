package vn.edu.srp.residence.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.exception.ApiExceptionHandler;
import vn.edu.srp.residence.dto.ResidentChangeRequestDto;
import vn.edu.srp.residence.service.ResidentChangeRequestService;

@WebMvcTest(ResidentChangeRequestController.class)
@ContextConfiguration(classes = { ResidentChangeRequestController.class, ApiExceptionHandler.class })
class ResidentChangeRequestControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean ResidentChangeRequestService service;

    private final UUID id = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final ResidentChangeRequestDto.ChangeRequest dto = new ResidentChangeRequestDto.ChangeRequest(
            id, UUID.randomUUID(), "Nguyen Thi Hoa", "A1-101", Map.of("phone", "0909999999"),
            Map.of("phone", "0901111111"), "Doi so", "PENDING", null, Instant.parse("2026-10-25T01:00:00Z"), null);

    @Test
    void cuDanXemTaoHuy() throws Exception {
        when(service.mine(userId)).thenReturn(List.of(dto));
        mockMvc.perform(get("/resident/change-requests").header("X-User-Id", userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].changes.phone").value("0909999999"))
                .andExpect(jsonPath("$[0].oldValues.phone").value("0901111111"))
                .andExpect(jsonPath("$[0].residentName").value("Nguyen Thi Hoa"))
                .andExpect(jsonPath("$[0].createdAt").value("2026-10-25T01:00:00Z"));

        when(service.create(eq(userId), any())).thenReturn(dto);
        mockMvc.perform(post("/resident/change-requests").header("X-User-Id", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"changes\":{\"phone\":\"0909999999\"},\"reason\":\"Doi so\"}"))
                .andExpect(status().isCreated());
        verify(service).create(userId, new ResidentChangeRequestDto.Create(Map.of("phone", "0909999999"), "Doi so"));

        mockMvc.perform(delete("/resident/change-requests/" + id).header("X-User-Id", userId))
                .andExpect(status().isNoContent());
        verify(service).cancel(userId, id);
    }

    @Test
    void khoaLaTraVe400() throws Exception {
        when(service.create(eq(userId), any())).thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "truong khong duoc doi"));
        mockMvc.perform(post("/resident/change-requests").header("X-User-Id", userId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"changes\":{\"idCard\":\"1\"}}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void quanLyDanhSachVaDuyetBodyRongHoacKhongBody() throws Exception {
        when(service.adminList("MANAGER", null)).thenReturn(List.of(dto));
        mockMvc.perform(get("/resident/admin/change-requests").header("X-Roles", "MANAGER"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("PENDING"));
        verify(service).adminList(eq("MANAGER"), isNull());

        when(service.approve(eq(id), isNull(), eq(userId), eq("MANAGER"))).thenReturn(dto);
        mockMvc.perform(post("/resident/admin/change-requests/" + id + "/approve")
                        .header("X-User-Id", userId).header("X-Roles", "MANAGER")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/resident/admin/change-requests/" + id + "/approve")
                        .header("X-User-Id", userId).header("X-Roles", "MANAGER"))
                .andExpect(status().isOk());
    }

    @Test
    void tuChoiBatBuocLyDo() throws Exception {
        mockMvc.perform(post("/resident/admin/change-requests/" + id + "/reject")
                        .header("X-User-Id", userId).header("X-Roles", "MANAGER")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\" \"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/resident/admin/change-requests/" + id + "/reject")
                        .header("X-User-Id", userId).header("X-Roles", "MANAGER")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"" + "x".repeat(1001) + "\"}"))
                .andExpect(status().isBadRequest());
        verify(service, never()).reject(any(), any(), any(), any());

        when(service.reject(id, "Thieu giay to", userId, "MANAGER")).thenReturn(dto);
        mockMvc.perform(post("/resident/admin/change-requests/" + id + "/reject")
                        .header("X-User-Id", userId).header("X-Roles", "MANAGER")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Thieu giay to\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void cuDanGoiDuyet403() throws Exception {
        when(service.approve(any(), any(), any(), eq("RESIDENT"))).thenThrow(new ApiException(HttpStatus.FORBIDDEN, "x"));
        mockMvc.perform(post("/resident/admin/change-requests/" + id + "/approve")
                        .header("X-User-Id", userId).header("X-Roles", "RESIDENT")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
    }
}
