package vn.edu.srp.access.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.access.exception.AccessExceptionHandler;
import vn.edu.srp.access.exception.ApiExceptionHandler;
import vn.edu.srp.access.service.FaceScanService;
import vn.edu.srp.access.entity.GateCamera;
import vn.edu.srp.access.repository.GateCameraRepository;

/** GET /security/face/pending (contract C6): luot cho tu camera RTSP kem ten camera. */
class FaceScanControllerTest {

    FaceScanService service = mock(FaceScanService.class);
    GateCameraRepository cameras = mock(GateCameraRepository.class);
    MockMvc mvc;

    @BeforeEach
    void dung() {
        mvc = MockMvcBuilders.standaloneSetup(new FaceScanController(service, cameras))
                .setControllerAdvice(new ApiExceptionHandler(), new AccessExceptionHandler()).build();
    }

    @Test
    void danhSachChoKemTenCamera() throws Exception {
        GateCamera cam = new GateCamera(UUID.randomUUID(), "Cam sanh A", GateCamera.RTSP,
                "rtsp://u:p@10.0.0.5:554/stream2", "IN", Instant.now());
        UUID pid = UUID.randomUUID();
        UUID mat = UUID.randomUUID();   // camera da bi xoa: van tra luot cho, ten null
        when(service.dangChoTuCamera()).thenReturn(List.of(
                new FaceScanService.LuotChoCamera(pid, cam.getId(), "SANH_A", "IN", "Nguyen Van A",
                        "A1-1203", "MOVED_OUT", 0.47, 0.91, Instant.parse("2026-10-19T09:12:03Z"), null),
                new FaceScanService.LuotChoCamera(UUID.randomUUID(), mat, "SANH_B", "OUT", null,
                        null, null, 0.42, 0.88, Instant.parse("2026-10-19T09:12:04Z"), null)));
        when(cameras.findAllById(org.mockito.ArgumentMatchers.anyIterable())).thenReturn(List.of(cam));

        mvc.perform(get("/security/face/pending"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].pendingId").value(pid.toString()))
                .andExpect(jsonPath("$[0].cameraId").value(cam.getId().toString()))
                .andExpect(jsonPath("$[0].cameraName").value("Cam sanh A"))
                .andExpect(jsonPath("$[0].gate").value("SANH_A"))
                .andExpect(jsonPath("$[0].direction").value("IN"))
                .andExpect(jsonPath("$[0].subjectName").value("Nguyen Van A"))
                .andExpect(jsonPath("$[0].apartmentCode").value("A1-1203"))
                .andExpect(jsonPath("$[0].residentStatus").value("MOVED_OUT"))
                .andExpect(jsonPath("$[0].similarity").value(0.47))
                .andExpect(jsonPath("$[0].liveness").value(0.91))
                .andExpect(jsonPath("$[0].taoLuc").exists())
                .andExpect(jsonPath("$[1].cameraName").doesNotExist());
    }
}
