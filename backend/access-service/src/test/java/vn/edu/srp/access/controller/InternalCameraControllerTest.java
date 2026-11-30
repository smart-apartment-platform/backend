package vn.edu.srp.access.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.access.exception.AccessExceptionHandler;
import vn.edu.srp.access.exception.ApiExceptionHandler;
import vn.edu.srp.access.entity.Gate;
import vn.edu.srp.access.entity.GateCamera;
import vn.edu.srp.access.repository.GateCameraRepository;
import vn.edu.srp.access.repository.GateRepository;

/**
 * Contract C1/C2 cua plan 2026-10-19 lat 2: ai-service hoi danh sach camera RTSP va bao ket noi.
 * Tu V10 nguon la gate_camera, gate = ma cong.
 */
class InternalCameraControllerTest {

    GateCameraRepository cameras = mock(GateCameraRepository.class);
    GateRepository gates = mock(GateRepository.class);
    Gate cong = new Gate("Sảnh A", "SANH_A", null, Instant.now());
    MockMvc mvc;

    @BeforeEach
    void dung() {
        mvc = MockMvcBuilders.standaloneSetup(new InternalCameraController(cameras, gates))
                .setControllerAdvice(new ApiExceptionHandler(), new AccessExceptionHandler()).build();
    }

    private GateCamera rtsp(String url) {
        return new GateCamera(cong.getId(), "Sanh A", GateCamera.RTSP, url, "IN", Instant.now());
    }

    @Test
    void traCameraRtspCuaCongKemMaCongVaUrlDayDu() throws Exception {
        GateCamera c = rtsp("rtsp://admin:mat@khau@10.0.0.5:554/stream2");
        when(cameras.findByLoai("RTSP")).thenReturn(List.of(c));
        when(gates.findAllById(any())).thenReturn(List.of(cong));

        mvc.perform(get("/internal/cameras").param("type", "RTSP"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(c.getId().toString()))
                .andExpect(jsonPath("$[0].rtspUrl").value("rtsp://admin:mat@khau@10.0.0.5:554/stream2"))
                .andExpect(jsonPath("$[0].gate").value("SANH_A"))
                .andExpect(jsonPath("$[0].direction").value("IN"));
    }

    @Test
    void khongTruyenTypeVanChiTraRtsp() throws Exception {
        when(cameras.findByLoai("RTSP")).thenReturn(List.of());
        mvc.perform(get("/internal/cameras")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        verify(cameras).findByLoai("RTSP");
    }

    @Test
    void typeKhacRtspTraRong() throws Exception {
        mvc.perform(get("/internal/cameras").param("type", "KIOSK")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        verify(cameras, never()).findByLoai(any());
    }

    @Test
    void patchKetNoiCapNhatHaiCot() throws Exception {
        GateCamera c = rtsp("rtsp://a:b@10.0.0.5:554/stream2");
        when(cameras.findById(c.getId())).thenReturn(Optional.of(c));

        mvc.perform(patch("/internal/cameras/{id}/ket-noi", c.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"online\":true,\"lastFrameAt\":\"2026-10-19T09:12:03Z\"}"))
                .andExpect(status().isNoContent());

        assertThat(c.isTrucTuyen()).isTrue();
        assertThat(c.getKhungCuoiLuc()).isEqualTo(Instant.parse("2026-10-19T09:12:03Z"));
        verify(cameras).save(c);
    }

    @Test
    void patchOfflineKhongLastFrameAtGiuMocCu() throws Exception {
        GateCamera c = rtsp("rtsp://a:b@10.0.0.5:554/stream2");
        c.ghiKetNoi(true, Instant.parse("2026-10-19T09:00:00Z"));
        when(cameras.findById(c.getId())).thenReturn(Optional.of(c));

        mvc.perform(patch("/internal/cameras/{id}/ket-noi", c.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"online\":false,\"lastFrameAt\":null}"))
                .andExpect(status().isNoContent());

        assertThat(c.isTrucTuyen()).isFalse();
        assertThat(c.getKhungCuoiLuc()).isEqualTo(Instant.parse("2026-10-19T09:00:00Z"));
    }

    @Test
    void patchIdLaTra404() throws Exception {
        UUID id = UUID.randomUUID();
        when(cameras.findById(id)).thenReturn(Optional.empty());
        mvc.perform(patch("/internal/cameras/{id}/ket-noi", id)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"online\":true}"))
                .andExpect(status().isNotFound());
        verify(cameras, never()).save(any());
    }

    @Test
    void patchThieuOnlineTra400() throws Exception {
        mvc.perform(patch("/internal/cameras/{id}/ket-noi", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }
}
