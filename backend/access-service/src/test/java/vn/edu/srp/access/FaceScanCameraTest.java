package vn.edu.srp.access;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.access.dto.AccessDto;
import vn.edu.srp.access.repository.AccessEventRepository;
import vn.edu.srp.access.service.AlertService;
import vn.edu.srp.access.event.FaceDecided;
import vn.edu.srp.access.service.FaceScanService;
import vn.edu.srp.access.service.FaceScanServiceTest;
import vn.edu.srp.access.event.LuotDuocVao;

/**
 * Lat 2: loi quyet dinh xuLy dung chung cho kiosk va camera RTSP, luot cho co cameraId,
 * va su kien FaceDecided khi bao ve chot. Cung khuon dung FaceScanServiceTest.
 */
@ExtendWith(MockitoExtension.class)
class FaceScanCameraTest {

    @Mock AccessEventRepository events;
    @Mock AlertService alerts;
    @Mock ApplicationEventPublisher publisher;
    FaceScanService service;

    private static final String MA_CU_DAN = "a1b2c3d4-0000-0000-0000-000000000001";
    private static final UUID CAMERA = UUID.fromString("c0000000-0000-0000-0000-000000000001");

    @BeforeEach
    void datNguong() {
        service = spy(new FaceScanService(events, 2000, alerts, publisher));
        ReflectionTestUtils.setField(service, "nguongChoPhep", 0.55);
        ReflectionTestUtils.setField(service, "nguongHoiBaoVe", 0.40);
        ReflectionTestUtils.setField(service, "nguongLiveness", 0.60);
        ReflectionTestUtils.setField(service, "cuaSoChongLapGiay", 30L);
        ReflectionTestUtils.setField(service, "ttlChoXacNhanGiay", 120L);
        ReflectionTestUtils.setField(service, "ttlDemHoSoGiay", 60L);
        ReflectionTestUtils.setField(service, "residenceUri", "http://127.0.0.1:1");
    }

    private void residenceTraVe() {
        doReturn(new AccessDto.ResidentLookup(UUID.fromString(MA_CU_DAN), "Nguyen Van A", "001234567890",
                "A1", "A1-1203", "0901111111", "MOVED_OUT", "VERIFIED"))
                .when(service).traHoSoCuDan(MA_CU_DAN);
    }

    private static List<FaceScanService.MatNhanDuoc> mat(double similarity) {
        return List.of(new FaceScanService.MatNhanDuoc(new int[]{1, 2, 3, 4}, MA_CU_DAN, similarity, 0.9));
    }

    @Test
    void xuLyKhongGoiAiVaChoPhepVanGhiNhatKyVaMoCua() {
        when(events.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));

        var kq = service.xuLy(mat(0.9), "SANH_A", "IN", CAMERA);

        assertThat(kq).singleElement().extracting(AccessDto.FaceResult::decision).isEqualTo("ALLOWED");
        verify(service, never()).goiAiNhanDang(any(), anyString());
        verify(publisher).publishEvent(new LuotDuocVao("SANH_A", "IN"));
    }

    @Test
    void xuLyBaThamSoLaKioskKhongCoCameraId() {
        residenceTraVe();
        var kq = service.xuLy(mat(0.47), "SANH_A", "IN");

        assertThat(kq.get(0).decision()).isEqualTo("PENDING");
        assertThat(service.dangChoTuCamera()).isEmpty();
    }

    @Test
    void luotChoTuCameraHienTrongDanhSachVoiDuThongTin() {
        residenceTraVe();
        String pendingId = service.xuLy(mat(0.47), "SANH_A", "IN", CAMERA).get(0).pendingId();

        assertThat(service.dangChoTuCamera()).singleElement().satisfies(l -> {
            assertThat(l.pendingId().toString()).isEqualTo(pendingId);
            assertThat(l.cameraId()).isEqualTo(CAMERA);
            assertThat(l.gate()).isEqualTo("SANH_A");
            assertThat(l.direction()).isEqualTo("IN");
            assertThat(l.subjectName()).isEqualTo("Nguyen Van A");
            assertThat(l.apartmentCode()).isEqualTo("A1-1203");
            assertThat(l.residentStatus()).isEqualTo("MOVED_OUT");
            assertThat(l.similarity()).isEqualTo(0.47);
            assertThat(l.liveness()).isEqualTo(0.9);
            assertThat(l.taoLuc()).isNotNull();
        });
        AccessDto.FacePendingResponse dto = service.dangChoTuCamera().get(0).voiTenCamera("Cam sanh A");
        assertThat(dto.pendingId()).isEqualTo(pendingId);
        assertThat(dto.cameraName()).isEqualTo("Cam sanh A");
        assertThat(dto.cameraId()).isEqualTo(CAMERA);
    }

    @Test
    void nhieuKhungCungNguoiVanMotLuotCho() {
        residenceTraVe();
        String p1 = service.xuLy(mat(0.47), "SANH_A", "IN", CAMERA).get(0).pendingId();
        String p2 = service.xuLy(mat(0.45), "SANH_A", "IN", CAMERA).get(0).pendingId();
        assertThat(p2).isEqualTo(p1);
        assertThat(service.dangChoTuCamera()).hasSize(1);
    }

    @Test
    void luotChoHetHanKhongHien() {
        residenceTraVe();
        service.xuLy(mat(0.47), "SANH_A", "IN", CAMERA);
        ReflectionTestUtils.setField(service, "ttlChoXacNhanGiay", -1L);
        assertThat(service.dangChoTuCamera()).isEmpty();
    }

    @Test
    void baoVeChotPhatFaceDecidedVaGoKhoiDanhSach() {
        residenceTraVe();
        when(events.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        String pendingId = service.xuLy(mat(0.47), "SANH_A", "IN", CAMERA).get(0).pendingId();

        service.xacNhan(UUID.fromString(pendingId), false, UUID.randomUUID());

        verify(publisher).publishEvent(new FaceDecided(pendingId, "DENIED"));
        assertThat(service.dangChoTuCamera()).isEmpty();
    }

    @Test
    void baoVeChoVaoPhatFaceDecidedAllowed() {
        residenceTraVe();
        when(events.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        String pendingId = service.xuLy(mat(0.47), "SANH_A", "IN", CAMERA).get(0).pendingId();

        service.xacNhan(UUID.fromString(pendingId), true, UUID.randomUUID());

        verify(publisher).publishEvent(new FaceDecided(pendingId, "ALLOWED"));
    }
}
