package vn.edu.srp.residence.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.entity.MaintenanceSchedule;
import vn.edu.srp.residence.dto.MaintenanceScheduleDto;
import vn.edu.srp.residence.repository.MaintenanceScheduleRepository;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.entity.ResidentNotification;
import vn.edu.srp.residence.repository.ResidentNotificationRepository;
import vn.edu.srp.residence.repository.ResidentRepository;

@ExtendWith(MockitoExtension.class)
class MaintenanceScheduleServiceTest {

    @Mock MaintenanceScheduleRepository schedules;
    @Mock ResidentRepository residents;
    @Mock ResidentNotificationRepository notifications;
    @InjectMocks MaintenanceScheduleService service;

    private final UUID managerId = UUID.randomUUID();
    private final Instant batDau = Instant.now().plus(1, ChronoUnit.DAYS);
    private final Instant ketThuc = batDau.plus(4, ChronoUnit.HOURS);

    @BeforeEach
    void setUp() {
        org.mockito.Mockito.lenient().when(schedules.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private MaintenanceScheduleDto.Create req(String phamVi, String toa, String can) {
        return new MaintenanceScheduleDto.Create("CAT_NUOC", "Cắt nước vệ sinh bể", null, batDau, ketThuc, phamVi, toa, can);
    }

    @Test
    void phamViToaThieuToaBiTuChoi() {
        assertThatThrownBy(() -> service.create(managerId, req("TOA", " ", null)))
                .isInstanceOf(ApiException.class).extracting("status").isEqualTo(org.springframework.http.HttpStatus.BAD_REQUEST);
        verify(schedules, never()).save(any());
    }

    @Test
    void toaKhongCoCanNaoBiTuChoi() {
        when(schedules.canonicalBlocks("Z9")).thenReturn(List.of());

        assertThatThrownBy(() -> service.create(managerId, req("TOA", "Z9", null)))
                .isInstanceOf(ApiException.class).hasMessage("toa khong ton tai");
        verify(schedules, never()).save(any());
    }

    @Test
    void khongHuyDuocLichDaKetThuc() {
        MaintenanceSchedule s = new MaintenanceSchedule("CAT_DIEN", "Cắt điện", null,
                Instant.now().minus(3, ChronoUnit.HOURS), Instant.now().minus(1, ChronoUnit.HOURS), "TOAN_TOA", null, null, managerId);
        when(schedules.findById(s.getId())).thenReturn(Optional.of(s));

        assertThatThrownBy(() -> service.cancel(s.getId())).isInstanceOf(ApiException.class)
                .extracting("status").isEqualTo(org.springframework.http.HttpStatus.CONFLICT);
        verify(notifications, never()).save(any());
    }

    @Test
    void phamViCanHoThieuMaHoacCanKhongTonTaiBiTuChoi() {
        assertThatThrownBy(() -> service.create(managerId, req("CAN_HO", null, null))).isInstanceOf(ApiException.class);
        when(schedules.apartmentExists("Z9-999")).thenReturn(false);
        assertThatThrownBy(() -> service.create(managerId, req("CAN_HO", null, "Z9-999")))
                .isInstanceOf(ApiException.class).hasMessage("can ho khong ton tai");
    }

    @Test
    void ketThucKhongSauBatDauBiTuChoi() {
        assertThatThrownBy(() -> service.create(managerId, new MaintenanceScheduleDto.Create(
                "BAO_TRI", "t", null, batDau, batDau, "TOAN_TOA", null, null)))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void loaiSaiBiTuChoi() {
        assertThatThrownBy(() -> service.create(managerId, new MaintenanceScheduleDto.Create(
                "XYZ", "t", null, batDau, ketThuc, "TOAN_TOA", null, null)))
                .isInstanceOf(ApiException.class).hasMessage("loai lich khong hop le");
    }

    @Test
    void toanToaSinhMotThongBaoChung() {
        service.create(managerId, req("TOAN_TOA", "A1", "A1-101"));

        ArgumentCaptor<ResidentNotification> captor = ArgumentCaptor.forClass(ResidentNotification.class);
        verify(notifications).save(captor.capture());
        assertThat(captor.getValue().getAudience()).isEqualTo("GENERAL");
        assertThat(captor.getValue().getType()).isEqualTo("LICH_BAO_TRI");
        // toa/can bi bo vi pham vi la toan toa
        ArgumentCaptor<MaintenanceSchedule> sc = ArgumentCaptor.forClass(MaintenanceSchedule.class);
        verify(schedules).save(sc.capture());
        assertThat(sc.getValue().getToa()).isNull();
        assertThat(sc.getValue().getApartmentCode()).isNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void phamViToaSinhMotThongBaoRiengMoiCanCuaToa() {
        when(schedules.canonicalBlocks("a1")).thenReturn(List.of("A1"));
        when(schedules.apartmentCodesOfBlock("A1")).thenReturn(List.of("A1-101", "A1-102", "A1-201"));

        service.create(managerId, req("TOA", " a1 ", null));

        ArgumentCaptor<Iterable<ResidentNotification>> captor = ArgumentCaptor.forClass(Iterable.class);
        verify(notifications).saveAll(captor.capture());
        List<ResidentNotification> saved = new java.util.ArrayList<>();
        captor.getValue().forEach(saved::add);
        assertThat(saved).hasSize(3).allSatisfy(n -> {
            assertThat(n.getAudience()).isEqualTo("PERSONAL");
            assertThat(n.getUserId()).isNull();
        });
        ArgumentCaptor<MaintenanceSchedule> sc = ArgumentCaptor.forClass(MaintenanceSchedule.class);
        verify(schedules).save(sc.capture());
        assertThat(sc.getValue().getToa()).isEqualTo("A1");   // luu ten toa chuan, khong phai chu nguoi go
        assertThat(saved).extracting(ResidentNotification::getApartmentCode).containsExactly("A1-101", "A1-102", "A1-201");
    }

    @Test
    void phamViCanHoSinhMotThongBaoChoCan() {
        when(schedules.apartmentExists("A1-101")).thenReturn(true);

        service.create(managerId, req("CAN_HO", null, "A1-101"));

        ArgumentCaptor<ResidentNotification> captor = ArgumentCaptor.forClass(ResidentNotification.class);
        verify(notifications).save(captor.capture());
        assertThat(captor.getValue().getAudience()).isEqualTo("PERSONAL");
        assertThat(captor.getValue().getApartmentCode()).isEqualTo("A1-101");
    }

    @Test
    void huyLichGhiThoiDiemVaBaoCungPhamVi() {
        MaintenanceSchedule s = new MaintenanceSchedule("CAT_DIEN", "Cắt điện", null, batDau, ketThuc, "TOAN_TOA", null, null, managerId);
        when(schedules.findById(s.getId())).thenReturn(Optional.of(s));

        service.cancel(s.getId());

        assertThat(s.getHuyLuc()).isNotNull();
        ArgumentCaptor<ResidentNotification> captor = ArgumentCaptor.forClass(ResidentNotification.class);
        verify(notifications).save(captor.capture());
        assertThat(captor.getValue().getTitle()).startsWith("Đã hủy lịch");
        assertThat(captor.getValue().getAudience()).isEqualTo("GENERAL");
        assertThatThrownBy(() -> service.cancel(s.getId())).isInstanceOf(ApiException.class)
                .extracting("status").isEqualTo(org.springframework.http.HttpStatus.CONFLICT);
    }

    @Test
    void cuDanLayLichTheoToaVaCanCuaMinh() {
        UUID userId = UUID.randomUUID();
        Resident r = new Resident("Nguyen Thi Hoa", "A1", "A1-101", "0901111111", null,
                "001234567890", "FEMALE", "ACTIVE", LocalDate.of(2022, 3, 15), null);
        when(residents.findByUserId(userId)).thenReturn(Optional.of(r));
        when(schedules.findUpcomingFor(any(), eq("A1"), eq("A1-101"))).thenReturn(List.of());

        assertThat(service.forResident(userId)).isEmpty();
        verify(schedules).findUpcomingFor(any(), eq("A1"), eq("A1-101"));
    }
}
