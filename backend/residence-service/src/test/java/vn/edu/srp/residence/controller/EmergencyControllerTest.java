package vn.edu.srp.residence.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import vn.edu.srp.residence.dto.EmergencyResponse;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.exception.ApiExceptionHandler;
import vn.edu.srp.residence.service.EmergencyService;
import vn.edu.srp.residence.entity.EmergencyStatus;
import vn.edu.srp.residence.entity.EmergencyType;

@WebMvcTest(EmergencyController.class)
@ContextConfiguration(classes = { EmergencyController.class, ApiExceptionHandler.class })
class EmergencyControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean EmergencyService service;

    private final UUID userId = UUID.randomUUID();

    private static EmergencyResponse response(EmergencyStatus status) {
        return new EmergencyResponse(UUID.randomUUID(), EmergencyType.FIRE, null, "A1-101", "A1",
                (short) 1, "Nguyen Van A", "0901111111", status, Instant.parse("2026-10-05T01:00:00Z"),
                null, null, null, null, null, null);
    }

    @Test
    void cuDanBaoKhanCap_201() throws Exception {
        when(service.raise(eq(userId), any())).thenReturn(response(EmergencyStatus.NEW));

        mockMvc.perform(post("/resident/emergencies").header("X-User-Id", userId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"FIRE\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.apartmentCode").value("A1-101"))
                .andExpect(jsonPath("$.status").value("NEW"));
    }

    @Test
    void thieuLoai_400KhongGoiService() throws Exception {
        mockMvc.perform(post("/resident/emergencies").header("X-User-Id", userId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"x\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void loaiKhongHopLe_400() throws Exception {
        mockMvc.perform(post("/resident/emergencies").header("X-User-Id", userId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"EARTHQUAKE\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void daCoCaDangMo_409() throws Exception {
        when(service.raise(eq(userId), any()))
                .thenThrow(new ApiException(HttpStatus.CONFLICT, "ban dang co mot ca khan cap chua xu ly xong"));

        mockMvc.perform(post("/resident/emergencies").header("X-User-Id", userId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"MEDICAL\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void caHienTai_khongCo_204() throws Exception {
        when(service.current(userId)).thenReturn(Optional.empty());

        mockMvc.perform(get("/resident/emergencies/active").header("X-User-Id", userId))
                .andExpect(status().isNoContent());
    }

    @Test
    void danhSachDangMoChoBaoVe() throws Exception {
        when(service.active()).thenReturn(List.of(response(EmergencyStatus.NEW)));

        mockMvc.perform(get("/emergencies/active"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].type").value("FIRE"))
                .andExpect(jsonPath("$[0].floor").value(1));
    }

    @Test
    void baoVeTiepNhanTruyenDungNguoi() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.acknowledge(id, userId)).thenReturn(response(EmergencyStatus.ACKNOWLEDGED));

        mockMvc.perform(post("/emergencies/" + id + "/acknowledge").header("X-User-Id", userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACKNOWLEDGED"));
        verify(service).acknowledge(id, userId);
    }

    @Test
    void dongCaKhongCanThan() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.resolve(id, userId, null)).thenReturn(response(EmergencyStatus.RESOLVED));

        mockMvc.perform(post("/emergencies/" + id + "/resolve").header("X-User-Id", userId))
                .andExpect(status().isOk());
        verify(service).resolve(id, userId, null);
    }
}
