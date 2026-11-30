package vn.edu.srp.residence.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.exception.ApiExceptionHandler;
import vn.edu.srp.residence.entity.Lease;
import vn.edu.srp.residence.dto.LeaseDto;
import vn.edu.srp.residence.service.LeaseService;

@WebMvcTest(LeaseController.class)
@ContextConfiguration(classes = { LeaseController.class, ApiExceptionHandler.class })
class LeaseControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean LeaseService service;

    private final UUID id = UUID.randomUUID();
    private final LeaseDto.Lease dto = new LeaseDto.Lease(id, "A1-101", null, "Tran Van B", "0901234567",
            LocalDate.parse("2026-01-01"), LocalDate.parse("2026-11-10"), 8_000_000L, 16_000_000L, "ACTIVE",
            null, null, 16L, true);

    private static final String BODY = "{\"apartmentCode\":\"A1-101\",\"tenantName\":\"Tran Van B\","
            + "\"startDate\":\"2026-01-01\",\"endDate\":\"2026-11-10\",\"monthlyRent\":8000000,\"deposit\":16000000}";

    @Test
    void danhSachTruyenThamSoLocVaTraDungJson() throws Exception {
        when(service.list("MANAGER", "ACTIVE", "A1-101", 30, "tran")).thenReturn(List.of(dto));
        mockMvc.perform(get("/leases").header("X-Roles", "MANAGER")
                        .param("status", "ACTIVE").param("apartmentCode", "A1-101")
                        .param("expiringWithinDays", "30").param("q", "tran"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(id.toString()))
                .andExpect(jsonPath("$[0].apartmentCode").value("A1-101"))
                .andExpect(jsonPath("$[0].startDate").value("2026-01-01"))
                .andExpect(jsonPath("$[0].monthlyRent").value(8000000))
                .andExpect(jsonPath("$[0].deposit").value(16000000))
                .andExpect(jsonPath("$[0].daysLeft").value(16))
                .andExpect(jsonPath("$[0].expiringSoon").value(true))
                .andExpect(jsonPath("$[0].tenantResidentId").isEmpty());
    }

    @Test
    void danhSachKhongThamSoLaTatCa() throws Exception {
        when(service.list("MANAGER", null, null, null, null)).thenReturn(List.of(dto));
        mockMvc.perform(get("/leases").header("X-Roles", "MANAGER")).andExpect(status().isOk());
        verify(service).list(eq("MANAGER"), isNull(), isNull(), isNull(), isNull());
    }

    @Test
    void cuDanDoc403() throws Exception {
        when(service.list(eq("RESIDENT"), any(), any(), any(), any()))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "khong du quyen"));
        mockMvc.perform(get("/leases").header("X-Roles", "RESIDENT")).andExpect(status().isForbidden());
    }

    @Test
    void taoTra201() throws Exception {
        when(service.create(eq("MANAGER"), any())).thenReturn(dto);
        mockMvc.perform(post("/leases").header("X-Roles", "MANAGER")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void thieuTruongBatBuocLa400() throws Exception {
        mockMvc.perform(post("/leases").header("X-Roles", "MANAGER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"apartmentCode\":\"A1-101\",\"startDate\":\"2026-01-01\",\"endDate\":\"2026-11-10\",\"monthlyRent\":-1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.tenantName").exists())
                .andExpect(jsonPath("$.errors.monthlyRent").exists());
        verify(service, never()).create(any(), any());
    }

    @Test
    void chongThoiGian409() throws Exception {
        when(service.create(eq("MANAGER"), any())).thenThrow(new ApiException(HttpStatus.CONFLICT, "trung"));
        mockMvc.perform(post("/leases").header("X-Roles", "MANAGER")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isConflict());
    }

    @Test
    void suaVaChamDut() throws Exception {
        when(service.update(eq("MANAGER"), eq(id), any())).thenReturn(dto);
        mockMvc.perform(put("/leases/" + id).header("X-Roles", "MANAGER")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk());

        when(service.terminate("MANAGER", id, new LeaseDto.Terminate(LocalDate.parse("2026-10-25"), "Chuyen di")))
                .thenReturn(dto);
        mockMvc.perform(post("/leases/" + id + "/terminate").header("X-Roles", "MANAGER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"terminatedAt\":\"2026-10-25\",\"note\":\"Chuyen di\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/leases/" + id + "/terminate").header("X-Roles", "MANAGER")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"x\"}"))
                .andExpect(status().isBadRequest());
    }
}
