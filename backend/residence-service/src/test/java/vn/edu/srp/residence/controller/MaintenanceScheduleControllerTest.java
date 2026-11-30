package vn.edu.srp.residence.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.residence.exception.ApiExceptionHandler;
import vn.edu.srp.residence.service.MaintenanceScheduleService;

@WebMvcTest(MaintenanceScheduleController.class)
@ContextConfiguration(classes = { MaintenanceScheduleController.class, ApiExceptionHandler.class })
class MaintenanceScheduleControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean MaintenanceScheduleService service;

    @Test
    void taoLichTruyenNguoiTaoTuHeader() throws Exception {
        UUID managerId = UUID.randomUUID();
        mockMvc.perform(post("/resident/admin/schedules").header("X-User-Id", managerId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loai\":\"CAT_DIEN\",\"tieuDe\":\"Cat dien\",\"batDau\":\"2026-11-01T01:00:00Z\","
                                + "\"ketThuc\":\"2026-11-01T05:00:00Z\",\"phamVi\":\"TOAN_TOA\"}"))
                .andExpect(status().isCreated());
        verify(service).create(org.mockito.ArgumentMatchers.eq(managerId), any());
    }

    @Test
    void thieuTieuDeBiTuChoi() throws Exception {
        mockMvc.perform(post("/resident/admin/schedules").header("X-User-Id", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loai\":\"CAT_DIEN\",\"batDau\":\"2026-11-01T01:00:00Z\","
                                + "\"ketThuc\":\"2026-11-01T05:00:00Z\",\"phamVi\":\"TOAN_TOA\"}"))
                .andExpect(status().isBadRequest());
        verify(service, never()).create(any(), any());
    }
}
