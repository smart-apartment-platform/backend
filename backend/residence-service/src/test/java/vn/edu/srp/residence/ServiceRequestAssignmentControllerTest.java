package vn.edu.srp.residence;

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
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.exception.ApiExceptionHandler;
import vn.edu.srp.residence.controller.ResidentPortalController;
import vn.edu.srp.residence.dto.ResidentPortalDto;
import vn.edu.srp.residence.service.ResidentPortalService;

@WebMvcTest(ResidentPortalController.class)
@ContextConfiguration(classes = { ResidentPortalController.class, ApiExceptionHandler.class })
class ServiceRequestAssignmentControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean ResidentPortalService service;

    private ResidentPortalDto.AdminServiceRequest dto(UUID id, UUID staff) {
        return new ResidentPortalDto.AdminServiceRequest(id, "Hong den", "DIEN", null, "A1-101",
                Instant.parse("2026-10-20T01:00:00Z"), Instant.parse("2026-10-20T01:00:00Z"), "NEW",
                List.of(), List.of(), null, null, null,
                staff, "Nguyen Van A", "HIGH", Instant.parse("2026-11-01T10:00:00Z"), true);
    }

    @Test
    void danhSachCoTruongPhanCong() throws Exception {
        UUID id = UUID.randomUUID(), staff = UUID.randomUUID();
        when(service.adminRequests()).thenReturn(List.of(dto(id, staff)));

        mockMvc.perform(get("/resident/admin/requests"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].assigneeId").value(staff.toString()))
                .andExpect(jsonPath("$[0].assigneeName").value("Nguyen Van A"))
                .andExpect(jsonPath("$[0].priority").value("HIGH"))
                .andExpect(jsonPath("$[0].dueAt").value("2026-11-01T10:00:00Z"))
                .andExpect(jsonPath("$[0].overdue").value(true))
                .andExpect(jsonPath("$[0].apartmentCode").value("A1-101"));
    }

    @Test
    void patchAssignmentChuyenHeaderVaBody() throws Exception {
        UUID id = UUID.randomUUID(), staff = UUID.randomUUID(), manager = UUID.randomUUID();
        when(service.assignRequest(eq(id), any(), eq(manager), eq("MANAGER"))).thenReturn(dto(id, staff));

        mockMvc.perform(patch("/resident/admin/requests/" + id + "/assignment")
                        .header("X-User-Id", manager).header("X-Roles", "MANAGER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assigneeId\":\"" + staff + "\",\"assigneeName\":\"Nguyen Van A\","
                                + "\"priority\":\"HIGH\",\"dueAt\":\"2026-11-01T10:00:00Z\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.priority").value("HIGH"));
        verify(service).assignRequest(eq(id), eq(new ResidentPortalDto.AssignServiceRequest(staff, "Nguyen Van A", "HIGH",
                Instant.parse("2026-11-01T10:00:00Z"))), eq(manager), eq("MANAGER"));
    }

    @Test
    void cuDanBi403() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.assignRequest(eq(id), any(), any(), eq("RESIDENT")))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "khong du quyen"));
        mockMvc.perform(patch("/resident/admin/requests/" + id + "/assignment")
                        .header("X-User-Id", UUID.randomUUID()).header("X-Roles", "RESIDENT")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"priority\":\"HIGH\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void tenQuaDaiBi400() throws Exception {
        mockMvc.perform(patch("/resident/admin/requests/" + UUID.randomUUID() + "/assignment")
                        .header("X-User-Id", UUID.randomUUID()).header("X-Roles", "MANAGER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assigneeName\":\"" + "x".repeat(121) + "\",\"priority\":\"HIGH\"}"))
                .andExpect(status().isBadRequest());
        verify(service, never()).assignRequest(any(), any(), any(), any());
    }
}
