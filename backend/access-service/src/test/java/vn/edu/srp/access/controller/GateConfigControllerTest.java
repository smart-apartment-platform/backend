package vn.edu.srp.access.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.access.exception.AccessApiException;
import vn.edu.srp.access.dto.AccessDto;
import vn.edu.srp.access.exception.AccessExceptionHandler;
import vn.edu.srp.access.exception.ApiExceptionHandler;
import vn.edu.srp.access.service.GateService;

/** REST /security/gates theo Contract plan 2026-10-19 cong-ra-vao: ten truong JSON va ma trang thai. */
class GateConfigControllerTest {

    GateService service = mock(GateService.class);
    MockMvc mvc;

    @BeforeEach
    void dung() {
        mvc = MockMvcBuilders.standaloneSetup(new GateConfigController(service))
                .setControllerAdvice(new ApiExceptionHandler(), new AccessExceptionHandler()).build();
    }

    private static AccessDto.GateResponse mau() {
        UUID camId = UUID.randomUUID();
        return new AccessDto.GateResponse(UUID.randomUUID(), "Cổng chính", "CONG_CHINH",
                new AccessDto.DoorResponse(UUID.randomUUID(), "ESP32-AAAAAA", "Cổng chính", "HOAT_DONG", true,
                        true, false, "1.0.0", "10.0.0.60", null, List.of("Tapo")),
                new AccessDto.GateCameraResponse(camId, "Tapo", "RTSP", "rtsp://a:***@10.0.0.5:554/stream2",
                        "IN", true, Instant.parse("2026-10-19T09:12:03Z")));
    }

    @Test
    void getTraDungTenTruong() throws Exception {
        when(service.danhSach()).thenReturn(List.of(mau()));
        mvc.perform(get("/security/gates"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").exists())
                .andExpect(jsonPath("$[0].ten").value("Cổng chính"))
                .andExpect(jsonPath("$[0].ma").value("CONG_CHINH"))
                .andExpect(jsonPath("$[0].door.deviceId").value("ESP32-AAAAAA"))
                .andExpect(jsonPath("$[0].door.cameras[0]").value("Tapo"))
                .andExpect(jsonPath("$[0].camera.ten").value("Tapo"))
                .andExpect(jsonPath("$[0].camera.loai").value("RTSP"))
                .andExpect(jsonPath("$[0].camera.rtspUrl").value("rtsp://a:***@10.0.0.5:554/stream2"))
                .andExpect(jsonPath("$[0].camera.direction").value("IN"))
                .andExpect(jsonPath("$[0].camera.trucTuyen").value(true))
                .andExpect(jsonPath("$[0].camera.khungCuoiLuc").exists())
                .andExpect(jsonPath("$[0].cameras").doesNotExist());
    }

    @Test
    void postTra201VaDocDungBody() throws Exception {
        UUID door = UUID.randomUUID();
        when(service.tao(any())).thenReturn(mau());
        mvc.perform(post("/security/gates").contentType(MediaType.APPLICATION_JSON).content("""
                        {"ten":"Cổng chính","doorId":"%s",
                         "camera":{"ten":"Tapo","loai":"RTSP","rtspUrl":"rtsp://a:b@10.0.0.5:554/stream2","direction":"IN"}}
                        """.formatted(door)))
                .andExpect(status().isCreated());
        verify(service).tao(org.mockito.ArgumentMatchers.argThat(r -> "Cổng chính".equals(r.ten())
                && door.equals(r.doorId()) && r.camera() != null && "RTSP".equals(r.camera().loai())));
    }

    @Test
    void postThieuTenTra400() throws Exception {
        mvc.perform(post("/security/gates").contentType(MediaType.APPLICATION_JSON).content("{\"ten\":\" \"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void putTraVeCongDaSua() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.capNhat(eq(id), any())).thenReturn(mau());
        mvc.perform(put("/security/gates/{id}", id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ten\":\"Cổng chính\",\"doorId\":null,\"camera\":null}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ma").value("CONG_CHINH"));
    }

    @Test
    void loiNghiepVuTraDungMaVaThongBao() throws Exception {
        when(service.tao(any())).thenThrow(new AccessApiException(HttpStatus.CONFLICT, "cửa đã gắn với cổng khác"));
        mvc.perform(post("/security/gates").contentType(MediaType.APPLICATION_JSON).content("{\"ten\":\"Cổng A\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("cửa đã gắn với cổng khác"));
    }

    @Test
    void deleteTra204() throws Exception {
        UUID id = UUID.randomUUID();
        mvc.perform(delete("/security/gates/{id}", id)).andExpect(status().isNoContent());
        verify(service).xoa(id);
    }
}
