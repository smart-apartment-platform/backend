package vn.edu.srp.residence;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ResidentPortalController.class)
@ContextConfiguration(classes = { ResidentPortalController.class, ApiExceptionHandler.class })
class ResidentPortalControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean ResidentPortalService service;

    @Test
    void danhSachPhuongTienQuanLyTraChuXe() throws Exception {
        UUID userId = UUID.randomUUID();
        when(service.adminVehicles()).thenReturn(List.of(new ResidentPortalDto.AdminVehicle(
                UUID.randomUUID(), userId, "Nguyen Thi Hoa", "A1-101", "MOTORBIKE", "Honda", "Do",
                "29A-123.45", "APPROVED", Instant.parse("2026-09-12T10:00:00Z"))));

        mockMvc.perform(get("/resident/admin/vehicles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].ownerName").value("Nguyen Thi Hoa"))
                .andExpect(jsonPath("$[0].apartmentCode").value("A1-101"))
                .andExpect(jsonPath("$[0].status").value("APPROVED"));
    }

    @Test
    void taoPhuongTienQuanLyChuyenDungRequest() throws Exception {
        UUID userId = UUID.randomUUID();
        when(service.createAdminVehicle(any())).thenReturn(new ResidentPortalDto.AdminVehicle(
                UUID.randomUUID(), userId, "Nguyen Thi Hoa", "A1-101", "CAR", "Toyota", "Trang",
                "30A-111.22", "PENDING", Instant.now()));

        mockMvc.perform(post("/resident/admin/vehicles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId":"%s","vehicleType":"CAR","brand":"Toyota","color":"Trang","licensePlate":"30A-111.22","status":"PENDING"}
                                """.formatted(userId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.licensePlate").value("30A-111.22"));
        verify(service).createAdminVehicle(any());
    }

    @Test
    void taoPhuongTienThieuTrangThaiBiTuChoi() throws Exception {
        mockMvc.perform(post("/resident/admin/vehicles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId":"%s","vehicleType":"CAR","licensePlate":"30A-111.22"}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.status").exists());
    }
}
