package vn.edu.srp.access.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import vn.edu.srp.access.dto.AccessDto;
import vn.edu.srp.access.service.FaceScanService;
import vn.edu.srp.access.entity.Gate;
import vn.edu.srp.access.entity.GateCamera;
import vn.edu.srp.access.repository.GateCameraRepository;
import vn.edu.srp.access.repository.GateRepository;

/** Consumer ai.recognition (contract C3 plan 2026-10-19 lat 2). Cung khuon VisitorEventListenerTest. */
class RecognitionListenerTest {

    GateCameraRepository cameras = mock(GateCameraRepository.class);
    GateRepository gates = mock(GateRepository.class);
    FaceScanService face = mock(FaceScanService.class);
    ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    RecognitionListener listener;
    GateCamera cam;

    @BeforeEach
    void dung() {
        listener = new RecognitionListener(cameras, gates, face, publisher, new ObjectMapper(), 3000L, 120L);
        Gate cong = new Gate("Sảnh A", "SANH_A", null, Instant.now());
        cam = new GateCamera(cong.getId(), "Cam sanh A", GateCamera.RTSP, "rtsp://u:p@10.0.0.5:554/stream2", "OUT",
                Instant.now());
        when(cameras.findById(cam.getId())).thenReturn(Optional.of(cam));
        when(gates.findById(cong.getId())).thenReturn(Optional.of(cong));
    }

    private static String tin(UUID cameraId, Instant frameTs, String residentId) {
        String rid = residentId == null ? "null" : "\"" + residentId + "\"";
        return """
            {"cameraId":"%s","frameTs":"%s",
             "faces":[{"bbox":[10,20,110,140],"residentId":%s,"similarity":0.82,"liveness":0.91}]}
            """.formatted(cameraId, frameTs, rid);
    }

    private static AccessDto.FaceResult ketQua(String decision, String pendingId) {
        return new AccessDto.FaceResult(new int[]{10, 20, 110, 140}, "r1", 0.47, 0.91, decision, null,
                pendingId, "Nguyen Van A", "A1-1203", "ACTIVE", false);
    }

    @Test
    @SuppressWarnings("unchecked")
    void tinHopLeGoiXuLyDungLoiDiCuaCamera() {
        when(face.xuLy(anyList(), anyString(), anyString(), any())).thenReturn(List.of(ketQua("ALLOWED", null)));

        listener.onMessage(tin(cam.getId(), Instant.now(), "r1"));

        ArgumentCaptor<List<FaceScanService.MatNhanDuoc>> mats = ArgumentCaptor.forClass(List.class);
        verify(face).xuLy(mats.capture(), eq("SANH_A"), eq("OUT"), eq(cam.getId()));
        FaceScanService.MatNhanDuoc m = mats.getValue().get(0);
        assertThat(m.bbox()).containsExactly(10, 20, 110, 140);
        assertThat(m.residentId()).isEqualTo("r1");
        assertThat(m.similarity()).isEqualTo(0.82);
        assertThat(m.liveness()).isEqualTo(0.91);
        // ALLOWED: mo cua di qua LuotDuocVao ben trong xuLy, listener khong phat face.pending.
        verify(publisher, never()).publishEvent(any(FacePending.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void residentIdNullLaNguoiLa() {
        when(face.xuLy(anyList(), anyString(), anyString(), any())).thenReturn(List.of());
        listener.onMessage(tin(cam.getId(), Instant.now(), null));
        ArgumentCaptor<List<FaceScanService.MatNhanDuoc>> mats = ArgumentCaptor.forClass(List.class);
        verify(face).xuLy(mats.capture(), any(), any(), any());
        assertThat(mats.getValue().get(0).residentId()).isNull();
    }

    @Test
    void tinCuBoQua() {
        listener.onMessage(tin(cam.getId(), Instant.now().minusSeconds(10), "r1"));
        verifyNoInteractions(face);
    }

    @Test
    void cameraLaBoQua() {
        UUID la = UUID.randomUUID();
        when(cameras.findById(la)).thenReturn(Optional.empty());
        listener.onMessage(tin(la, Instant.now(), "r1"));
        verifyNoInteractions(face);
    }

    @Test
    void jsonHongKhongNem() {
        assertThatCode(() -> listener.onMessage("{khong phai json")).doesNotThrowAnyException();
        assertThatCode(() -> listener.onMessage("{\"cameraId\":\"khong-phai-uuid\",\"frameTs\":\"x\"}"))
                .doesNotThrowAnyException();
        verifyNoInteractions(face);
    }

    @Test
    void facesRongBoQua() {
        listener.onMessage("{\"cameraId\":\"" + cam.getId() + "\",\"frameTs\":\"" + Instant.now() + "\",\"faces\":[]}");
        verifyNoInteractions(face);
    }

    @Test
    void xuLyNemLoiKhongNemRaNgoai() {
        when(face.xuLy(anyList(), anyString(), anyString(), any())).thenThrow(new RuntimeException("DB chet"));
        assertThatCode(() -> listener.onMessage(tin(cam.getId(), Instant.now(), "r1"))).doesNotThrowAnyException();
    }

    @Test
    void pendingPhatDungMotLanQuaNhieuKhung() {
        String pid = UUID.randomUUID().toString();
        when(face.xuLy(anyList(), anyString(), anyString(), any())).thenReturn(List.of(ketQua("PENDING", pid)));

        listener.onMessage(tin(cam.getId(), Instant.now(), "r1"));
        listener.onMessage(tin(cam.getId(), Instant.now(), "r1"));
        listener.onMessage(tin(cam.getId(), Instant.now(), "r1"));

        ArgumentCaptor<FacePending> bat = ArgumentCaptor.forClass(FacePending.class);
        verify(publisher, times(1)).publishEvent(bat.capture());
        AccessDto.FacePendingResponse d = bat.getValue().data();
        assertThat(d.pendingId()).isEqualTo(pid);
        assertThat(d.cameraId()).isEqualTo(cam.getId());
        assertThat(d.cameraName()).isEqualTo("Cam sanh A");
        assertThat(d.gate()).isEqualTo("SANH_A");
        assertThat(d.direction()).isEqualTo("OUT");
        assertThat(d.subjectName()).isEqualTo("Nguyen Van A");
        assertThat(d.apartmentCode()).isEqualTo("A1-1203");
        assertThat(d.residentStatus()).isEqualTo("ACTIVE");
        assertThat(d.similarity()).isEqualTo(0.47);
        assertThat(d.liveness()).isEqualTo(0.91);
        assertThat(d.taoLuc()).isNotNull();
    }

    @Test
    void haiPendingKhacNhauPhatHaiLan() {
        when(face.xuLy(anyList(), anyString(), anyString(), any()))
                .thenReturn(List.of(ketQua("PENDING", UUID.randomUUID().toString())))
                .thenReturn(List.of(ketQua("PENDING", UUID.randomUUID().toString())));
        listener.onMessage(tin(cam.getId(), Instant.now(), "r1"));
        listener.onMessage(tin(cam.getId(), Instant.now(), "r1"));
        verify(publisher, times(2)).publishEvent(any(FacePending.class));
    }
}
