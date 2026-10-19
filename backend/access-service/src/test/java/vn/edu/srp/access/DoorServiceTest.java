package vn.edu.srp.access;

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

@ExtendWith(MockitoExtension.class)
class DoorServiceTest {

    @Mock DoorDeviceRepository doors;
    @Mock SecurityCameraRepository cameras;
    @Mock AccessEventRepository events;
    @Mock DoorActuator actuator;
    @Mock AlertService alerts;
    @Mock ApplicationEventPublisher publisher;
    DoorService service;

    private static final Duration GIU = Duration.ofMillis(3000);

    @BeforeEach
    void tao() {
        service = new DoorService(doors, cameras, events, actuator, alerts, publisher, new ObjectMapper(), 3000);
    }

    private static DoorDevice cua(String trangThai, boolean online) {
        DoorDevice d = new DoorDevice("ESP32-AAAAAA", Instant.now());
        if (!DoorDevice.CHO_DUYET.equals(trangThai)) d.doiTenVaTrangThai("Cửa sảnh A", trangThai, Instant.now());
        d.ghiTrangThai(online, true, false, "1.0.0", "10.0.0.60", Instant.now());
        return d;
    }

    private void ghepVaoSanhA(DoorDevice d) {
        SecurityCamera c = new SecurityCamera("Cam A", "Sảnh A", "ONLINE", "10.0.0.5", "1080P", "Tapo");
        c.datLoiDi("RTSP", "rtsp://u:p@10.0.0.5/s", "SANH_A", "IN", d.getId());
        when(cameras.findByGateAndDirectionAndDoorIdIsNotNull("SANH_A", "IN")).thenReturn(List.of(c));
        when(doors.findById(d.getId())).thenReturn(Optional.of(d));
    }

    // --- mo tu dong -------------------------------------------------------

    @Test
    void luotDuocVaoMoCuaGhepVoiLoiDi() {
        DoorDevice d = cua(DoorDevice.HOAT_DONG, true);
        ghepVaoSanhA(d);
        service.khiDuocVao(new LuotDuocVao("SANH_A", "IN"));
        verify(actuator).open(d, GIU);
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
    void loiDiChuaGhepThiKhongLamGi() {
        when(cameras.findByGateAndDirectionAndDoorIdIsNotNull("SANH_B", "IN")).thenReturn(List.of());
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
        when(cameras.findByGateAndDirectionAndDoorIdIsNotNull("SANH_A", "IN")).thenThrow(new IllegalStateException("db"));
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
