package vn.edu.srp.residence.controller;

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.residence.exception.ApiExceptionHandler;
import vn.edu.srp.residence.dto.ResidentPortalDto;
import vn.edu.srp.residence.service.ResidentPortalService;

@WebMvcTest(ResidentPortalController.class)
@ContextConfiguration(classes = { ResidentPortalController.class, ApiExceptionHandler.class })
class ResidentPortalControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean ResidentPortalService service;

    @Test
    void traCuuCuDanTheoIdChoLuongQuetMat() throws Exception {
        UUID residentId = UUID.randomUUID();
        when(service.securityResidentById(residentId)).thenReturn(new ResidentPortalDto.SecurityResident(
                residentId, "Nguyen Van An", "001234567891", "A1", "A1-101", "0902222222",
                "MOVED_OUT", "VERIFIED"));

        mockMvc.perform(get("/resident/internal/security/residents/" + residentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Nguyen Van An"))
                .andExpect(jsonPath("$.apartmentCode").value("A1-101"))
                .andExpect(jsonPath("$.status").value("MOVED_OUT"));
    }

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

    @Test
    void capNhatTrangThaiYeuCauTruyenNguoiThucHienVaGhiChu() throws Exception {
        UUID managerId = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();
        when(service.updateRequestStatus(any(), any(), any(), any())).thenReturn(null);

        mockMvc.perform(patch("/resident/admin/requests/" + requestId)
                        .header("X-User-Id", managerId).header("X-Roles", "ADMIN,MANAGER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PROCESSING\",\"note\":\"Tho den chieu nay\"}"))
                .andExpect(status().isOk());
        verify(service).updateRequestStatus(requestId,
                new ResidentPortalDto.UpdateServiceRequestStatus("PROCESSING", "Tho den chieu nay"), managerId, "ADMIN,MANAGER");
    }

    @Test
    void danhSachLichDatTienIchQuanLy() throws Exception {
        when(service.adminBookings()).thenReturn(List.of(new ResidentPortalDto.AdminBooking(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "Phòng gym", "A1-101",
                java.time.LocalDate.of(2026, 9, 13), java.time.LocalTime.of(18, 0),
                java.time.LocalTime.of(19, 0), "PENDING", Instant.now())));

        mockMvc.perform(get("/resident/admin/bookings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].facility").value("Phòng gym"))
                .andExpect(jsonPath("$[0].status").value("PENDING"));
    }

    @Test
    void capNhatTrangThaiLichDat() throws Exception {
        UUID bookingId = UUID.randomUUID();
        when(service.updateBookingStatus(any(), any())).thenReturn(new ResidentPortalDto.AdminBooking(
                bookingId, UUID.randomUUID(), UUID.randomUUID(), "Phòng gym", "A1-101",
                java.time.LocalDate.of(2026, 9, 13), java.time.LocalTime.of(18, 0),
                java.time.LocalTime.of(19, 0), "CONFIRMED", Instant.now()));

        mockMvc.perform(patch("/resident/admin/bookings/{id}", bookingId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CONFIRMED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
        verify(service).updateBookingStatus(any(), any());
    }

    @Test
    void danhSachLichSuThongBaoQuanLy() throws Exception {
        when(service.adminNotifications()).thenReturn(List.of(new ResidentPortalDto.AdminNotification(
                UUID.randomUUID(), "PERSONAL", null, "A1-101", "Bảo trì thang máy",
                "Thang máy tòa A bảo trì lúc 14:00.", "ANNOUNCEMENT", Instant.parse("2026-09-14T10:00:00Z"))));

        mockMvc.perform(get("/resident/admin/notifications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].audience").value("PERSONAL"))
                .andExpect(jsonPath("$[0].apartmentCode").value("A1-101"))
                .andExpect(jsonPath("$[0].title").value("Bảo trì thang máy"));
    }

    @Test
    void troLyNghiepVuQuanLy() throws Exception {
        when(service.adminAnswer(any())).thenReturn(new ResidentPortalDto.AssistantResponse(
                "Có 2 yêu cầu dịch vụ đang mở."));

        mockMvc.perform(post("/resident/admin/assistant")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Có yêu cầu nào chưa hoàn tất?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("Có 2 yêu cầu dịch vụ đang mở."));
        verify(service).adminAnswer(any());
    }
}
