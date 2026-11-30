package vn.edu.srp.access.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import vn.edu.srp.access.exception.AccessApiException;
import vn.edu.srp.access.dto.AccessDto;
import vn.edu.srp.access.repository.AccessEventRepository;
import vn.edu.srp.access.client.DoorActuator;
import vn.edu.srp.access.event.DoorChanged;
import vn.edu.srp.access.entity.DoorDevice;
import vn.edu.srp.access.repository.DoorDeviceRepository;
import vn.edu.srp.access.entity.Gate;
import vn.edu.srp.access.entity.GateCamera;
import vn.edu.srp.access.repository.GateCameraRepository;
import vn.edu.srp.access.repository.GateRepository;
import vn.edu.srp.access.event.LuotDuocVao;
import vn.edu.srp.access.event.TrangThaiCuaNhan;

@ExtendWith(MockitoExtension.class)
class DoorServiceTest {

    @Mock DoorDeviceRepository doors;
    @Mock GateRepository gates;
    @Mock GateCameraRepository gateCameras;
    @Mock AccessEventRepository events;
    @Mock DoorActuator actuator;
    @Mock AlertService alerts;
    @Mock ApplicationEventPublisher publisher;
    DoorService service;

    private static final Duration GIU = Duration.ofMillis(3000);

    @BeforeEach
    void tao() {
        service = new DoorService(doors, gates, gateCameras, events, actuator, alerts, publisher, new ObjectMapper(), 3000);
    }

    private static DoorDevice cua(String trangThai, boolean online) {
        DoorDevice d = new DoorDevice("ESP32-AAAAAA", Instant.now());
        if (!DoorDevice.CHO_DUYET.equals(trangThai)) d.doiTenVaTrangThai("Cửa sảnh A", trangThai, Instant.now());
        d.ghiTrangThai(online, true, false, "1.0.0", "10.0.0.60", Instant.now());
        return d;
    }

    private Gate ghepVaoSanhA(DoorDevice d) {
        Gate g = new Gate("Sảnh A", "SANH_A", d.getId(), Instant.now());
        when(gates.findByMa("SANH_A")).thenReturn(Optional.of(g));
        when(doors.findById(d.getId())).thenReturn(Optional.of(d));
        return g;
    }

    // --- mo tu dong -------------------------------------------------------

    @Test
    void luotDuocVaoMoCuaCuaCong() {
        DoorDevice d = cua(DoorDevice.HOAT_DONG, true);
        ghepVaoSanhA(d);
        service.khiDuocVao(new LuotDuocVao("SANH_A", "IN"));
        verify(actuator).open(d, GIU);
    }

    @Test
    void chieuRaCungMoCuaCuaCong() {
        DoorDevice d = cua(DoorDevice.HOAT_DONG, true);
        ghepVaoSanhA(d);
        service.khiDuocVao(new LuotDuocVao("SANH_A", "OUT"));
        verify(actuator).open(d, GIU);
    }

    @Test
    void congChuaCoCuaThiKhongLamGi() {
        when(gates.findByMa("SANH_C")).thenReturn(Optional.of(new Gate("Sảnh C", "SANH_C", null, Instant.now())));
        service.moTuDong("SANH_C", "IN");
        verifyNoInteractions(actuator, alerts);
    }

    @Test
    void cuaChuaDuyetKhongMoTuDong() {
        DoorDevice d = cua(DoorDevice.CHO_DUYET, true);
        ghepVaoSanhA(d);
        service.moTuDong("SANH_A", "IN");
        verify(actuator, never()).open(any(), any());
    }

    @Test
    void cuaOfflineThiCanhBaoKhongMo() {
        DoorDevice d = cua(DoorDevice.HOAT_DONG, false);
        ghepVaoSanhA(d);
        service.moTuDong("SANH_A", "IN");
        verify(actuator, never()).open(any(), any());
        verify(alerts).cuaMatKetNoiAnToan(eq("ESP32-AAAAAA"), eq("Cửa sảnh A"), anyString());
    }

    @Test
    void congKhongTonTaiThiKhongLamGi() {
        when(gates.findByMa("SANH_B")).thenReturn(Optional.empty());
        service.moTuDong("SANH_B", "IN");
        verifyNoInteractions(actuator, alerts);
    }

    @Test
    void guiLenhLoiKhongNemRaLuongQuetMat() {
        DoorDevice d = cua(DoorDevice.HOAT_DONG, true);
        ghepVaoSanhA(d);
        doThrow(new AccessApiException(HttpStatus.SERVICE_UNAVAILABLE, "mqtt")).when(actuator).open(any(), any());
        assertThatCode(() -> service.moTuDong("SANH_A", "IN")).doesNotThrowAnyException();
        verify(alerts).cuaMatKetNoiAnToan(eq("ESP32-AAAAAA"), any(), anyString());
    }

    @Test
    void dbLoiCungKhongNemRaLuongQuetMat() {
        when(gates.findByMa("SANH_A")).thenThrow(new IllegalStateException("db"));
        assertThatCode(() -> service.moTuDong("SANH_A", "IN")).doesNotThrowAnyException();
    }

    // --- mo tu xa ---------------------------------------------------------

    @Test
    void moTayGhiNhatKyRoiMoi() {
        DoorDevice d = cua(DoorDevice.HOAT_DONG, true);
        when(doors.findById(d.getId())).thenReturn(Optional.of(d));
        UUID baoVe = UUID.randomUUID();

        service.moTay(d.getId(), "  khách quên mã QR ", baoVe);

        InOrder thuTu = inOrder(events, actuator);
        thuTu.verify(events).saveAndFlush(argThat(e -> "MANUAL_OPEN".equals(e.getAccessMethod())
                && baoVe.equals(e.getOperatorId()) && "khách quên mã QR".equals(e.getNote())
                && "ALLOWED".equals(e.getDecision()) && "ESP32-AAAAAA".equals(e.getIdentifier())
                && "Cửa sảnh A".equals(e.getSubjectName())));
        thuTu.verify(actuator).open(d, GIU);
    }

    @Test
    void moTayGhiMaCongDangGanCua() {
        DoorDevice d = cua(DoorDevice.HOAT_DONG, true);
        Gate g = new Gate("Sảnh A", "SANH_A", d.getId(), Instant.now());
        when(doors.findById(d.getId())).thenReturn(Optional.of(d));
        when(gates.findByDoorId(d.getId())).thenReturn(Optional.of(g));
        when(gateCameras.findByGateIdOrderByTaoLucAsc(g.getId())).thenReturn(List.of(
                new GateCamera(g.getId(), "Kiosk sảnh A", GateCamera.KIOSK, null, "IN", Instant.now())));

        AccessDto.DoorResponse r = service.moTay(d.getId(), null, UUID.randomUUID());

        verify(events).saveAndFlush(argThat(e -> "SANH_A".equals(e.getGate())));
        assertThat(r.cameras()).containsExactly("Kiosk sảnh A");
    }

    @Test
    void moThuCuaChoDuyetDuoc() {
        DoorDevice d = cua(DoorDevice.CHO_DUYET, true);
        when(doors.findById(d.getId())).thenReturn(Optional.of(d));
        service.moTay(d.getId(), null, UUID.randomUUID());
        verify(events).saveAndFlush(argThat(e -> "ESP32-AAAAAA".equals(e.getSubjectName())));
        verify(actuator).open(d, GIU);
    }

    @Test
    void moTayCuaOfflineBao409() {
        DoorDevice d = cua(DoorDevice.HOAT_DONG, false);
        when(doors.findById(d.getId())).thenReturn(Optional.of(d));
        assertThatThrownBy(() -> service.moTay(d.getId(), null, UUID.randomUUID()))
                .isInstanceOf(AccessApiException.class).hasMessageContaining("mất kết nối");
        verifyNoInteractions(events, actuator);
    }

    @Test
    void moTayCuaVoHieuBao409() {
        DoorDevice d = cua(DoorDevice.VO_HIEU, true);
        when(doors.findById(d.getId())).thenReturn(Optional.of(d));
        assertThatThrownBy(() -> service.moTay(d.getId(), null, UUID.randomUUID()))
                .isInstanceOf(AccessApiException.class).hasMessageContaining("vô hiệu");
        verifyNoInteractions(events, actuator);
    }

    // --- trang thai tu thiet bi --------------------------------------------

    @Test
    void thietBiLaTuKhaiBaoChoDuyet() {
        when(doors.findByDeviceId("ESP32-BBBBBB")).thenReturn(Optional.empty());
        when(doors.save(any(DoorDevice.class))).thenAnswer(i -> i.getArgument(0));

        service.khiNhanTrangThai(new TrangThaiCuaNhan("ESP32-BBBBBB", "{\"online\":true,\"locked\":true,\"fw\":\"1.0.0\"}"));

        verify(doors, atLeastOnce()).save(argThat(d -> d.getDeviceId().equals("ESP32-BBBBBB")
                && d.getTrangThai().equals(DoorDevice.CHO_DUYET) && d.isTrucTuyen()
                && "1.0.0".equals(d.getFirmware())));
        verify(publisher).publishEvent(any(DoorChanged.class));
        verifyNoInteractions(alerts);
    }

    @Test
    void lwtCuaHoatDongThiCanhBaoVaGiuTrangThaiKhoaCu() {
        DoorDevice d = cua(DoorDevice.HOAT_DONG, true);
        when(doors.findByDeviceId("ESP32-AAAAAA")).thenReturn(Optional.of(d));
        when(doors.save(any(DoorDevice.class))).thenAnswer(i -> i.getArgument(0));

        service.nhanTrangThai("ESP32-AAAAAA", "{\"online\":false}");

        assertThat(d.isTrucTuyen()).isFalse();
        assertThat(d.getDangKhoa()).isTrue();
        verify(alerts).cuaMatKetNoiAnToan(eq("ESP32-AAAAAA"), eq("Cửa sảnh A"), anyString());
    }

    @Test
    void lwtCuaChoDuyetKhongCanhBao() {
        DoorDevice d = cua(DoorDevice.CHO_DUYET, true);
        when(doors.findByDeviceId("ESP32-AAAAAA")).thenReturn(Optional.of(d));
        when(doors.save(any(DoorDevice.class))).thenAnswer(i -> i.getArgument(0));
        service.nhanTrangThai("ESP32-AAAAAA", "{\"online\":false}");
        verifyNoInteractions(alerts);
    }

    @Test
    void deviceIdBayHoacJsonHongThiBoQua() {
        service.nhanTrangThai("../../etc", "{\"online\":true}");
        service.nhanTrangThai("ESP32-CCCCCC", "khong-phai-json");
        service.nhanTrangThai("ESP32-CCCCCC", "[1,2]");
        verifyNoInteractions(doors, publisher, alerts);
    }

    // --- duyet ------------------------------------------------------------

    @Test
    void duyetPhaiCoTen() {
        DoorDevice d = cua(DoorDevice.CHO_DUYET, true);
        when(doors.findById(d.getId())).thenReturn(Optional.of(d));
        assertThatThrownBy(() -> service.capNhat(d.getId(), new AccessDto.DoorUpdateRequest(" ", "HOAT_DONG")))
                .isInstanceOf(AccessApiException.class).hasMessageContaining("tên");
    }

    @Test
    void duyetDatTenVaPhatTrangThai() {
        DoorDevice d = cua(DoorDevice.CHO_DUYET, true);
        when(doors.findById(d.getId())).thenReturn(Optional.of(d));
        when(doors.save(any(DoorDevice.class))).thenAnswer(i -> i.getArgument(0));
        AccessDto.DoorResponse r = service.capNhat(d.getId(), new AccessDto.DoorUpdateRequest("Cửa sảnh B", "hoat_dong"));
        assertThat(r.trangThai()).isEqualTo(DoorDevice.HOAT_DONG);
        assertThat(r.ten()).isEqualTo("Cửa sảnh B");
        verify(publisher).publishEvent(any(DoorChanged.class));
    }
}
