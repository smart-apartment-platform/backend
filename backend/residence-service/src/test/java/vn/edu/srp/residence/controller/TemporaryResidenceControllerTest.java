package vn.edu.srp.residence.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import vn.edu.srp.residence.dto.RegisterTemporaryResidenceRequest;
import vn.edu.srp.residence.dto.TemporaryResidenceReadinessResponse;
import vn.edu.srp.residence.dto.TemporaryResidenceRegistrationResponse;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.exception.ApiExceptionHandler;
import vn.edu.srp.residence.service.TemporaryResidenceService;

@WebMvcTest(TemporaryResidenceController.class)
@ContextConfiguration(classes = { TemporaryResidenceController.class, ApiExceptionHandler.class })
class TemporaryResidenceControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean TemporaryResidenceService service;

    private static final String READINESS = "/residents/admin/temporary-residence/readiness";

    // --- GET /residents/admin/temporary-residence/readiness ---

    @Test
    void danhSachSanSangTruyenVaiTro() throws Exception {
        UUID residentId = UUID.randomUUID(), householdId = UUID.randomUUID();
        when(service.readiness("MANAGER")).thenReturn(List.of(new TemporaryResidenceReadinessResponse(
                residentId, null, "Tran Thi B", "A", "A1-101", "VERIFIED", false, true,
                List.of("cccd"), householdId)));

        mockMvc.perform(get(READINESS).header("X-Roles", "MANAGER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].residentId").value(residentId.toString()))
                .andExpect(jsonPath("$[0].residentName").value("Tran Thi B"))
                .andExpect(jsonPath("$[0].profileComplete").value(false))
                .andExpect(jsonPath("$[0].registered").value(true))
                .andExpect(jsonPath("$[0].missingFields[0]").value("cccd"))
                .andExpect(jsonPath("$[0].householdId").value(householdId.toString()));
        verify(service).readiness("MANAGER");
    }

    @Test
    void danhSachSanSangSaiVaiTroBi403() throws Exception {
        when(service.readiness("RESIDENT"))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "khong du quyen quan ly dang ky tam tru"));

        mockMvc.perform(get(READINESS).header("X-Roles", "RESIDENT"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.detail").value("khong du quyen quan ly dang ky tam tru"));
    }

    @Test
    void danhSachSanSangThieuHeaderVaiTroBi400() throws Exception {
        mockMvc.perform(get(READINESS))
                .andExpect(status().isBadRequest());
        verify(service, never()).readiness(anyString());
    }

    // --- POST /residents/{residentId}/temporary-residence ---

    @Test
    void dangKyTamTruTruyenVaiTroIdVaBody() throws Exception {
        UUID residentId = UUID.randomUUID(), householdId = UUID.randomUUID();
        when(service.register(eq("ADMIN"), eq(residentId), any())).thenReturn(new TemporaryResidenceRegistrationResponse(
                residentId, householdId, "A1-101", "APPROVED", LocalDate.parse("2026-11-01"), "da ghi nhan"));

        mockMvc.perform(post("/residents/" + residentId + "/temporary-residence").header("X-Roles", "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"moveInDate\":\"2026-11-01\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.householdId").value(householdId.toString()))
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.moveInDate").value("2026-11-01"));
        verify(service).register("ADMIN", residentId, new RegisterTemporaryResidenceRequest(LocalDate.parse("2026-11-01")));
    }

    @Test
    void dangKyTamTruThieuNgayBi400() throws Exception {
        mockMvc.perform(post("/residents/" + UUID.randomUUID() + "/temporary-residence").header("X-Roles", "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.moveInDate").exists());
        verify(service, never()).register(any(), any(), any());
    }

    @Test
    void dangKyTamTruThieuHeaderVaiTroBi400() throws Exception {
        mockMvc.perform(post("/residents/" + UUID.randomUUID() + "/temporary-residence")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"moveInDate\":\"2026-11-01\"}"))
                .andExpect(status().isBadRequest());
        verify(service, never()).register(any(), any(), any());
    }

    @Test
    void dangKyTamTruSaiVaiTroBi403() throws Exception {
        when(service.register(eq("RESIDENT"), any(), any()))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "khong du quyen quan ly dang ky tam tru"));

        mockMvc.perform(post("/residents/" + UUID.randomUUID() + "/temporary-residence").header("X-Roles", "RESIDENT")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"moveInDate\":\"2026-11-01\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void dangKyTamTruCuDanKhongTonTaiBi404() throws Exception {
        UUID residentId = UUID.randomUUID();
        when(service.register(eq("MANAGER"), eq(residentId), any()))
                .thenThrow(new ApiException(HttpStatus.NOT_FOUND, "khong tim thay cu dan"));

        mockMvc.perform(post("/residents/" + residentId + "/temporary-residence").header("X-Roles", "MANAGER")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"moveInDate\":\"2026-11-01\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").value("khong tim thay cu dan"));
    }

    @Test
    void dangKyTamTruDaGhiNhanCanHoKhacBi409() throws Exception {
        UUID residentId = UUID.randomUUID();
        when(service.register(eq("MANAGER"), eq(residentId), any()))
                .thenThrow(new ApiException(HttpStatus.CONFLICT, "cu dan da duoc ghi nhan tam tru tai can ho B2-202"));

        mockMvc.perform(post("/residents/" + residentId + "/temporary-residence").header("X-Roles", "MANAGER")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"moveInDate\":\"2026-11-01\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.detail").value("cu dan da duoc ghi nhan tam tru tai can ho B2-202"));
    }
}
