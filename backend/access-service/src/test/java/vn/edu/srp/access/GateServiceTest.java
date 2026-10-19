package vn.edu.srp.access;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class GateServiceTest {

    @Mock GateRepository gates;
    @Mock GateCameraRepository cameras;
    @Mock DoorDeviceRepository doors;
    @Mock ApplicationEventPublisher publisher;
    GateService service;

    @BeforeEach
    void tao() {
        service = new GateService(gates, cameras, doors, publisher);
        when(gates.save(any(Gate.class))).thenAnswer(i -> i.getArgument(0));
        when(gates.findByTenIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(gates.findByDoorId(any())).thenReturn(Optional.empty());
        when(doors.save(any(DoorDevice.class))).thenAnswer(i -> i.getArgument(0));
    }

    private static AccessDto.GateCameraRequest kiosk(String ten, String chieu) {
        return new AccessDto.GateCameraRequest(null, ten, "KIOSK", null, chieu);
    }

    private static AccessDto.GateCameraRequest rtsp(UUID id, String ten, String url) {
        return new AccessDto.GateCameraRequest(id, ten, "RTSP", url, "IN");
    }

    private static DoorDevice cua(String trangThai) {
        DoorDevice d = new DoorDevice("ESP32-AAAAAA", Instant.now());
        if (!DoorDevice.CHO_DUYET.equals(trangThai)) d.doiTenVaTrangThai("Cửa cũ", trangThai, Instant.now());
        return d;
    }

    @SuppressWarnings("unchecked")
    private List<GateCamera> camDaLuu() {
        ArgumentCaptor<Collection<GateCamera>> bat = ArgumentCaptor.forClass(Collection.class);
        verify(cameras).saveAll(bat.capture());
        return new ArrayList<>(bat.getValue());
    }

    // --- tao ------------------------------------------------------------

    @Test
    void taoSinhMaTuTenVaCheMatKhau() {
        AccessDto.GateResponse r = service.tao(new AccessDto.GateRequest(" Cổng chính ", null, List.of(
                kiosk("Kiosk sảnh", "in"),
                rtsp(null, "Tapo cổng", "rtsp://admin:bi@mat@10.0.0.5:554/stream2"))));

        assertThat(r.ten()).isEqualTo("Cổng chính");
        assertThat(r.ma()).isEqualTo("CONG_CHINH");
        assertThat(r.door()).isNull();
        assertThat(r.cameras()).extracting(AccessDto.GateCameraResponse::loai).containsExactly("KIOSK", "RTSP");
        assertThat(r.cameras().get(0).direction()).isEqualTo("IN");
        assertThat(r.cameras().get(0).rtspUrl()).isNull();
        assertThat(r.cameras().get(1).rtspUrl()).isEqualTo("rtsp://admin:***@10.0.0.5:554/stream2");
        // DB van luu URL day du cho ai-service.
        assertThat(camDaLuu().get(1).getRtspUrl()).isEqualTo("rtsp://admin:bi@mat@10.0.0.5:554/stream2");
    }

    @Test
    void maTrungThiThemDuoi() {
        when(gates.existsByMa("CONG_CHINH")).thenReturn(true);
        assertThat(service.tao(new AccessDto.GateRequest("Cổng chính", null, null)).ma()).isEqualTo("CONG_CHINH_2");
    }

    @Test
    void tenTrungBao409() {
        when(gates.findByTenIgnoreCase("Cổng chính"))
                .thenReturn(Optional.of(new Gate("cổng chính", "CONG_CHINH", null, Instant.now())));
        assertThatThrownBy(() -> service.tao(new AccessDto.GateRequest("Cổng chính", null, null)))
                .isInstanceOf(AccessApiException.class).hasMessage("tên cổng đã tồn tại")
                .extracting(e -> ((AccessApiException) e).getStatus()).isEqualTo(HttpStatus.CONFLICT);
        verify(gates, never()).save(any());
    }

    @Test
    void cuaKhongTonTaiBao400() {
        UUID la = UUID.randomUUID();
        when(doors.findById(la)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.tao(new AccessDto.GateRequest("Cổng A", la, null)))
                .isInstanceOf(AccessApiException.class)
                .extracting(e -> ((AccessApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void cuaVoHieuBao400() {
        DoorDevice d = cua(DoorDevice.VO_HIEU);
        when(doors.findById(d.getId())).thenReturn(Optional.of(d));
        assertThatThrownBy(() -> service.tao(new AccessDto.GateRequest("Cổng A", d.getId(), null)))
                .isInstanceOf(AccessApiException.class).hasMessageContaining("vô hiệu")
                .extracting(e -> ((AccessApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void cuaDaThuocCongKhacBao409() {
        DoorDevice d = cua(DoorDevice.HOAT_DONG);
        when(doors.findById(d.getId())).thenReturn(Optional.of(d));
        when(gates.findByDoorId(d.getId())).thenReturn(Optional.of(new Gate("Cổng B", "CONG_B", d.getId(), Instant.now())));
        assertThatThrownBy(() -> service.tao(new AccessDto.GateRequest("Cổng A", d.getId(), null)))
                .isInstanceOf(AccessApiException.class).hasMessage("cửa đã gắn với cổng khác")
                .extracting(e -> ((AccessApiException) e).getStatus()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void rtspThieuHoacSaiUrlBao400() {
        assertThatThrownBy(() -> service.tao(new AccessDto.GateRequest("Cổng A", null, List.of(rtsp(null, "Tapo", null)))))
                .isInstanceOf(AccessApiException.class).hasMessageContaining("rtsp://");
        assertThatThrownBy(() -> service.tao(new AccessDto.GateRequest("Cổng A", null,
                List.of(rtsp(null, "Tapo", "http://10.0.0.5/stream")))))
                .isInstanceOf(AccessApiException.class).hasMessageContaining("rtsp://");
        verify(gates, never()).save(any());
    }

    @Test
    void tenCameraTrongBao400() {
        assertThatThrownBy(() -> service.tao(new AccessDto.GateRequest("Cổng A", null, List.of(kiosk("  ", "IN")))))
                .isInstanceOf(AccessApiException.class).hasMessage("tên camera không được để trống");
    }

    @Test
    void loaiVaChieuCameraSaiBao400() {
        assertThatThrownBy(() -> service.tao(new AccessDto.GateRequest("Cổng A", null,
                List.of(new AccessDto.GateCameraRequest(null, "Cam", "USB", null, "IN")))))
                .isInstanceOf(AccessApiException.class).hasMessage("loại camera không hợp lệ");
        assertThatThrownBy(() -> service.tao(new AccessDto.GateRequest("Cổng A", null, List.of(kiosk("Cam", "LEN")))))
                .isInstanceOf(AccessApiException.class).hasMessageContaining("chiều");
    }

    @Test
    void ganCuaLaDuyetCuaVaDatTenCuaTheoCong() {
        DoorDevice d = cua(DoorDevice.CHO_DUYET);
        when(doors.findById(d.getId())).thenReturn(Optional.of(d));

        AccessDto.GateResponse r = service.tao(new AccessDto.GateRequest("Cổng chính", d.getId(),
                List.of(kiosk("Kiosk sảnh", "IN"))));

        assertThat(d.getTrangThai()).isEqualTo(DoorDevice.HOAT_DONG);
        assertThat(d.getTen()).isEqualTo("Cổng chính");
        assertThat(r.door().id()).isEqualTo(d.getId());
        assertThat(r.door().cameras()).containsExactly("Kiosk sảnh");
        verify(doors).save(d);
        verify(publisher).publishEvent(argThat((Object e) -> e instanceof DoorChanged c
                && c.data().id().equals(d.getId()) && "HOAT_DONG".equals(c.data().trangThai())));
    }

    // --- sua -------------------------------------------------------------

    @Test
    void suaThayToanBoCameraVaGiuMatKhauCuaChinhCameraDo() {
        Gate g = new Gate("Cổng chính", "CONG_CHINH", null, Instant.now());
        GateCamera giu = new GateCamera(g.getId(), "Tapo 1", "RTSP", "rtsp://admin:mk1@10.0.0.5:554/stream2", "IN", Instant.now());
        GateCamera khac = new GateCamera(g.getId(), "Tapo 2", "RTSP", "rtsp://admin:mk2@10.0.0.6:554/stream2", "IN", Instant.now());
        GateCamera bo = new GateCamera(g.getId(), "Kiosk cũ", "KIOSK", null, "IN", Instant.now());
        when(gates.findById(g.getId())).thenReturn(Optional.of(g));
        when(cameras.findByGateIdOrderByTaoLucAsc(g.getId())).thenReturn(List.of(giu, khac, bo));

        AccessDto.GateResponse r = service.capNhat(g.getId(), new AccessDto.GateRequest("Cổng chính mới", null, List.of(
                rtsp(giu.getId(), "Tapo 1 sửa", "rtsp://admin:***@10.0.0.5:554/stream1"),
                rtsp(khac.getId(), "Tapo 2", "rtsp://admin:***@10.0.0.6:554/stream2"),
                kiosk("Kiosk mới", "OUT"))));

        assertThat(giu.getTen()).isEqualTo("Tapo 1 sửa");
        assertThat(giu.getRtspUrl()).isEqualTo("rtsp://admin:mk1@10.0.0.5:554/stream1");
        assertThat(khac.getRtspUrl()).isEqualTo("rtsp://admin:mk2@10.0.0.6:554/stream2");
        verify(cameras).deleteAll(argThat((Iterable<GateCamera> it) -> {
            List<GateCamera> l = new ArrayList<>();
            it.forEach(l::add);
            return l.size() == 1 && l.get(0) == bo;
        }));
        List<GateCamera> luu = camDaLuu();
        assertThat(luu).hasSize(3);
        assertThat(luu.get(2).getTen()).isEqualTo("Kiosk mới");
        assertThat(luu.get(2).getGateId()).isEqualTo(g.getId());
        assertThat(r.ten()).isEqualTo("Cổng chính mới");
        assertThat(r.ma()).isEqualTo("CONG_CHINH");   // ma khong doi theo ten
        assertThat(r.cameras()).extracting(AccessDto.GateCameraResponse::id)
                .startsWith(giu.getId(), khac.getId());
    }

    @Test
    void cameraMoiGuiUrlCheMaKhongCoMatKhauCuBao400() {
        assertThatThrownBy(() -> service.tao(new AccessDto.GateRequest("Cổng A", null,
                List.of(rtsp(null, "Tapo", "rtsp://admin:***@10.0.0.5:554/stream2")))))
                .isInstanceOf(AccessApiException.class).hasMessageContaining("mật khẩu");
    }

    @Test
    void idCameraCuaCongKhacThiTaoMoiKhongDungVao() {
        Gate g = new Gate("Cổng A", "CONG_A", null, Instant.now());
        when(gates.findById(g.getId())).thenReturn(Optional.of(g));
        when(cameras.findByGateIdOrderByTaoLucAsc(g.getId())).thenReturn(List.of());
        UUID cuaCongKhac = UUID.randomUUID();

        service.capNhat(g.getId(), new AccessDto.GateRequest("Cổng A", null,
                List.of(new AccessDto.GateCameraRequest(cuaCongKhac, "Cam", "KIOSK", null, "IN"))));

        GateCamera moi = camDaLuu().get(0);
        assertThat(moi.getId()).isNotEqualTo(cuaCongKhac);
        assertThat(moi.getGateId()).isEqualTo(g.getId());
    }

    @Test
    void suaTenTrungCongKhacBao409NhungGiuTenCuaMinhDuoc() {
        Gate g = new Gate("Cổng A", "CONG_A", null, Instant.now());
        when(gates.findById(g.getId())).thenReturn(Optional.of(g));
        when(gates.findByTenIgnoreCase("cổng a")).thenReturn(Optional.of(g));
        when(gates.findByTenIgnoreCase("Cổng B"))
                .thenReturn(Optional.of(new Gate("Cổng B", "CONG_B", null, Instant.now())));

        assertThat(service.capNhat(g.getId(), new AccessDto.GateRequest("cổng a", null, null)).ten()).isEqualTo("cổng a");
        assertThatThrownBy(() -> service.capNhat(g.getId(), new AccessDto.GateRequest("Cổng B", null, null)))
                .isInstanceOf(AccessApiException.class).hasMessage("tên cổng đã tồn tại");
    }

    @Test
    void suaGiuNguyenCuaCuaChinhMinhKhongBao409() {
        DoorDevice d = cua(DoorDevice.HOAT_DONG);
        Gate g = new Gate("Cổng A", "CONG_A", d.getId(), Instant.now());
        when(gates.findById(g.getId())).thenReturn(Optional.of(g));
        when(doors.findById(d.getId())).thenReturn(Optional.of(d));
        when(gates.findByDoorId(d.getId())).thenReturn(Optional.of(g));

        AccessDto.GateResponse r = service.capNhat(g.getId(), new AccessDto.GateRequest("Cổng A", d.getId(), null));

        assertThat(r.door().ten()).isEqualTo("Cổng A");
    }

    @Test
    void doiCuaThiCuaCuHetGanCongNhungGiuTrangThai() {
        DoorDevice cu = cua(DoorDevice.HOAT_DONG);
        DoorDevice moi = new DoorDevice("ESP32-BBBBBB", Instant.now());
        Gate g = new Gate("Cổng A", "CONG_A", cu.getId(), Instant.now());
        when(gates.findById(g.getId())).thenReturn(Optional.of(g));
        when(doors.findById(cu.getId())).thenReturn(Optional.of(cu));
        when(doors.findById(moi.getId())).thenReturn(Optional.of(moi));

        service.capNhat(g.getId(), new AccessDto.GateRequest("Cổng A", moi.getId(), null));

        assertThat(g.getDoorId()).isEqualTo(moi.getId());
        assertThat(cu.getTrangThai()).isEqualTo(DoorDevice.HOAT_DONG);
        assertThat(moi.getTrangThai()).isEqualTo(DoorDevice.HOAT_DONG);
        verify(publisher).publishEvent(argThat((Object e) -> e instanceof DoorChanged c
                && c.data().id().equals(cu.getId()) && c.data().cameras().isEmpty()));
    }

    @Test
    void suaCongKhongTonTaiBao404() {
        UUID la = UUID.randomUUID();
        when(gates.findById(la)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.capNhat(la, new AccessDto.GateRequest("Cổng A", null, null)))
                .isInstanceOf(AccessApiException.class)
                .extracting(e -> ((AccessApiException) e).getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    // --- xoa / danh sach -------------------------------------------------

    @Test
    void xoaCongXoaCameraVaGiuCua() {
        DoorDevice d = cua(DoorDevice.HOAT_DONG);
        Gate g = new Gate("Cổng A", "CONG_A", d.getId(), Instant.now());
        GateCamera c = new GateCamera(g.getId(), "Kiosk", "KIOSK", null, "IN", Instant.now());
        when(gates.findById(g.getId())).thenReturn(Optional.of(g));
        when(cameras.findByGateIdOrderByTaoLucAsc(g.getId())).thenReturn(List.of(c));
        when(doors.findById(d.getId())).thenReturn(Optional.of(d));

        service.xoa(g.getId());

        verify(cameras).deleteAll(List.of(c));
        verify(gates).delete(g);
        assertThat(d.getTrangThai()).isEqualTo(DoorDevice.HOAT_DONG);
        verify(doors, never()).delete(any());
    }

    @Test
    void danhSachKemCuaVaCameraTheoCong() {
        DoorDevice d = cua(DoorDevice.HOAT_DONG);
        Gate a = new Gate("Cổng A", "CONG_A", d.getId(), Instant.now());
        Gate b = new Gate("Cổng B", "CONG_B", null, Instant.now());
        GateCamera ca = new GateCamera(a.getId(), "Kiosk A", "KIOSK", null, "IN", Instant.now());
        when(gates.findAllByOrderByTenAsc()).thenReturn(List.of(a, b));
        when(cameras.findByGateIdIn(any())).thenReturn(List.of(ca));
        when(doors.findAllById(any())).thenReturn(List.of(d));

        List<AccessDto.GateResponse> ds = service.danhSach();

        assertThat(ds).extracting(AccessDto.GateResponse::ma).containsExactly("CONG_A", "CONG_B");
        assertThat(ds.get(0).door().id()).isEqualTo(d.getId());
        assertThat(ds.get(0).door().cameras()).containsExactly("Kiosk A");
        assertThat(ds.get(0).cameras()).hasSize(1);
        assertThat(ds.get(1).door()).isNull();
        assertThat(ds.get(1).cameras()).isEmpty();
    }
}
