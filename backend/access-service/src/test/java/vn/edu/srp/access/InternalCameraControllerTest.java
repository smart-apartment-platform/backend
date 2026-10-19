package vn.edu.srp.access;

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

/** Contract C1/C2 cua plan 2026-10-19 lat 2: ai-service hoi danh sach camera RTSP va bao ket noi. */
class InternalCameraControllerTest {

    SecurityCameraRepository cameras = mock(SecurityCameraRepository.class);
    MockMvc mvc;

    @BeforeEach
    void dung() {
        mvc = MockMvcBuilders.standaloneSetup(new InternalCameraController(cameras))
                .setControllerAdvice(new AccessExceptionHandler()).build();
    }

    private static SecurityCamera rtsp(String url) {
        SecurityCamera c = new SecurityCamera("Sanh A", "Sanh A", "ONLINE", "10.0.0.5", "HD", "Tapo");
        c.datLoiDi(SecurityCamera.TYPE_RTSP, url, "SANH_A", "IN", null);
        return c;
    }

    @Test
    void chiTraCameraRtspKhongBaoTriVaUrlDayDu() throws Exception {
        SecurityCamera c = rtsp("rtsp://admin:mat@khau@10.0.0.5:554/stream2");
        when(cameras.findByTypeAndStatusNot("RTSP", "MAINTENANCE")).thenReturn(List.of(c));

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
        when(cameras.findByTypeAndStatusNot("RTSP", "MAINTENANCE")).thenReturn(List.of());
        mvc.perform(get("/internal/cameras")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        verify(cameras).findByTypeAndStatusNot("RTSP", "MAINTENANCE");
    }

    @Test
    void typeKhacRtspTraRong() throws Exception {
        mvc.perform(get("/internal/cameras").param("type", "KIOSK")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        verify(cameras, never()).findByTypeAndStatusNot(any(), any());
    }

    @Test
    void patchKetNoiCapNhatHaiCot() throws Exception {
        SecurityCamera c = rtsp("rtsp://a:b@10.0.0.5:554/stream2");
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
        SecurityCamera c = rtsp("rtsp://a:b@10.0.0.5:554/stream2");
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
