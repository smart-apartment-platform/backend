package vn.edu.srp.access.client;

import org.junit.jupiter.api.Test;
import vn.edu.srp.access.dto.AlertResponse;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.access.event.AlertChanged;
import vn.edu.srp.access.entity.DoorDevice;
import vn.edu.srp.access.repository.DoorDeviceRepository;
import vn.edu.srp.access.entity.Gate;
import vn.edu.srp.access.repository.GateRepository;

class Esp32FaceSignalServiceTest {

    private final GateRepository gates = mock(GateRepository.class);
    private final DoorDeviceRepository doors = mock(DoorDeviceRepository.class);
    private final DoorActuator actuator = mock(DoorActuator.class);
    private final Esp32FaceSignalService service = new Esp32FaceSignalService("", gates, doors, actuator);

    private static AlertChanged canhBao(String type, String loai, String cong) {
        Instant t = Instant.now();
        return new AlertChanged(type, new AlertResponse(UUID.randomUUID(), loai, "CAO", "UNKNOWN", null, null,
                cong, null, null, 1, t, t, "MOI", null, null, null));
    }

    @Test
    void nguoiLaTaiCongCoCuaThiBaoDongDungCua() {
        DoorDevice cua = new DoorDevice("ESP32-220258", Instant.now());
        when(gates.findByMa("CONG_123")).thenReturn(Optional.of(new Gate("cổng 123", "CONG_123", cua.getId(), Instant.now())));
        when(doors.findById(cua.getId())).thenReturn(Optional.of(cua));

        service.khiPhatHienNguoiLa(canhBao(AlertChanged.MOI, "NGUOI_LA", "CONG_123"));

        verify(actuator, timeout(1000)).alarm(cua, Duration.ofSeconds(3));
    }

    @Test
    void anhGiaCungBaoDong() {
        DoorDevice cua = new DoorDevice("ESP32-220258", Instant.now());
        when(gates.findByMa("CONG_123")).thenReturn(Optional.of(new Gate("cổng 123", "CONG_123", cua.getId(), Instant.now())));
        when(doors.findById(cua.getId())).thenReturn(Optional.of(cua));

        service.khiPhatHienNguoiLa(canhBao(AlertChanged.MOI, "ANH_GIA", "CONG_123"));

        verify(actuator, timeout(1000)).alarm(cua, Duration.ofSeconds(3));
    }

    @Test
    void khongPhaiNguoiLaHoacCongKhongCoCuaThiBoQua() {
        when(gates.findByMa("CONG_X")).thenReturn(Optional.of(new Gate("X", "CONG_X", null, Instant.now())));

        service.khiPhatHienNguoiLa(canhBao(AlertChanged.MOI, "KHONG_DU_QUYEN", "CONG_X"));
        service.khiPhatHienNguoiLa(canhBao(AlertChanged.CAP_NHAT, "NGUOI_LA", "CONG_X"));
        service.khiPhatHienNguoiLa(canhBao(AlertChanged.MOI, "NGUOI_LA", "CONG_X"));
        service.khiPhatHienNguoiLa(canhBao(AlertChanged.MOI, "NGUOI_LA", null));

        verify(actuator, after(300).never()).alarm(any(), any());
    }
}
