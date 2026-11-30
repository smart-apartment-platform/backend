package vn.edu.srp.residence.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.residence.dto.CreateEmergencyRequest;
import vn.edu.srp.residence.dto.EmergencyResponse;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.residence.entity.Apartment;
import vn.edu.srp.residence.repository.ApartmentRepository;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.entity.Emergency;
import vn.edu.srp.residence.event.EmergencyEvent;
import vn.edu.srp.residence.repository.EmergencyRepository;
import vn.edu.srp.residence.entity.EmergencyStatus;
import vn.edu.srp.residence.entity.EmergencyType;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.repository.ResidentRepository;

/**
 * Trong tam: can ho PHAI lay tu ho so server (khong tin client), mot nguoi mot ca dang mo,
 * va chi dung nguoi/dung trang thai moi chuyen duoc ca.
 */
@ExtendWith(MockitoExtension.class)
class EmergencyServiceTest {

    @Mock EmergencyRepository emergencies;
    @Mock ResidentRepository residents;
    @Mock ApartmentRepository apartments;
    @Mock OutboxRecorder outbox;
    @InjectMocks EmergencyService service;

    private final UUID userId = UUID.randomUUID();
    private final Resident residentA1101 = new Resident(
            "Nguyen Van A", "A1", "A1-101", "0901111111", null,
            "001234567890", "MALE", "ACTIVE", LocalDate.of(2022, 3, 15), null);
    private final Apartment apartmentA1101 = new Apartment("A1-101", "A1", (short) 1,
            new BigDecimal("70"), (short) 2, (short) 2, "OCCUPIED", 0L, null);

    private Emergency caCua(UUID reporter) {
        return new Emergency(EmergencyType.FIRE, null, "A1-101", "A1", (short) 1,
                reporter, "Nguyen Van A", "0901111111");
    }

    @Test
    void baoKhanCapLayCanHoTangTenSdtTuHoSo() {
        when(residents.findByUserId(userId)).thenReturn(Optional.of(residentA1101));
        when(apartments.findByCode("A1-101")).thenReturn(Optional.of(apartmentA1101));
        when(emergencies.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        EmergencyResponse r = service.raise(userId, new CreateEmergencyRequest(EmergencyType.FIRE, " bep "));

        assertThat(r.apartmentCode()).isEqualTo("A1-101");
        assertThat(r.block()).isEqualTo("A1");
        assertThat(r.floor()).isEqualTo((short) 1);
        assertThat(r.reporterName()).isEqualTo("Nguyen Van A");
        assertThat(r.reporterPhone()).isEqualTo("0901111111");
        assertThat(r.note()).isEqualTo("bep");
        assertThat(r.status()).isEqualTo(EmergencyStatus.NEW);
        verify(outbox).record(argThat(ev -> ev.eventType().equals("emergency.raised")));
    }

    @Test
    void khongCoHoSoCuDan_400() {
        when(residents.findByUserId(userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.raise(userId, new CreateEmergencyRequest(EmergencyType.FIRE, null)))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void hoSoKhongConHieuLuc_403() {
        Resident daChuyenDi = new Resident("Nguyen Van A", "A1", "A1-101", "0901111111", null,
                "001234567890", "MALE", "MOVED_OUT", LocalDate.of(2022, 3, 15), null);
        when(residents.findByUserId(userId)).thenReturn(Optional.of(daChuyenDi));

        assertThatThrownBy(() -> service.raise(userId, new CreateEmergencyRequest(EmergencyType.FIRE, null)))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void daCoCaDangMo_409KhongGhiGi() {
        when(residents.findByUserId(userId)).thenReturn(Optional.of(residentA1101));
        when(emergencies.existsByReporterUserIdAndStatusIn(userId, EmergencyStatus.OPEN)).thenReturn(true);

        assertThatThrownBy(() -> service.raise(userId, new CreateEmergencyRequest(EmergencyType.FIRE, null)))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT));
        verify(emergencies, never()).saveAndFlush(any());
        verify(outbox, never()).record(any());
    }

    @Test
    void huyCaCuaNguoiKhac_404() {
        Emergency e = caCua(UUID.randomUUID());
        when(emergencies.findByIdForUpdate(e.getId())).thenReturn(Optional.of(e));

        assertThatThrownBy(() -> service.cancel(e.getId(), userId))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        assertThat(e.getStatus()).isEqualTo(EmergencyStatus.NEW);
    }

    @Test
    void huyCaCuaMinhGhiSuKien() {
        Emergency e = caCua(userId);
        when(emergencies.findByIdForUpdate(e.getId())).thenReturn(Optional.of(e));

        EmergencyResponse r = service.cancel(e.getId(), userId);

        assertThat(r.status()).isEqualTo(EmergencyStatus.CANCELLED);
        verify(outbox).record(argThat(ev -> ev.eventType().equals("emergency.cancelled")));
    }

    @Test
    void tiepNhanRoiDongCa() {
        Emergency e = caCua(userId);
        UUID guard = UUID.randomUUID();
        when(emergencies.findByIdForUpdate(e.getId())).thenReturn(Optional.of(e));

        assertThat(service.acknowledge(e.getId(), guard).status()).isEqualTo(EmergencyStatus.ACKNOWLEDGED);
        EmergencyResponse r = service.resolve(e.getId(), guard, "xong");

        assertThat(r.status()).isEqualTo(EmergencyStatus.RESOLVED);
        assertThat(r.responseSeconds()).isNotNull();
        assertThat(r.handleSeconds()).isNotNull();
        ArgumentCaptor<EmergencyEvent> ev = ArgumentCaptor.forClass(EmergencyEvent.class);
        verify(outbox, org.mockito.Mockito.times(2)).record(ev.capture());
        assertThat(ev.getAllValues()).extracting(EmergencyEvent::eventType)
                .containsExactly("emergency.acknowledged", "emergency.resolved");
    }

    @Test
    void tiepNhanCaKhongTonTai_404() {
        UUID id = UUID.randomUUID();
        when(emergencies.findByIdForUpdate(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.acknowledge(id, UUID.randomUUID()))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void danhSachDangMo_NewTruocRoiCaChoLauNhatTruoc() throws Exception {
        Emergency cuNhat = caCua(UUID.randomUUID());
        Thread.sleep(5);
        Emergency daTiepNhan = caCua(UUID.randomUUID());
        daTiepNhan.acknowledge(UUID.randomUUID());
        Thread.sleep(5);
        Emergency moiNhat = caCua(UUID.randomUUID());
        when(emergencies.findAllByStatusIn(EmergencyStatus.OPEN))
                .thenReturn(List.of(moiNhat, daTiepNhan, cuNhat));

        List<EmergencyResponse> r = service.active();

        assertThat(r).extracting(EmergencyResponse::id)
                .containsExactly(cuNhat.getId(), moiNhat.getId(), daTiepNhan.getId());
    }

    @Test
    void caHienTaiCuaCuDan_caDaDongLauHon30PhutThiKhongTra() {
        Emergency e = caCua(userId);
        e.cancel();
        when(emergencies.findFirstByReporterUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.of(e));

        assertThat(service.current(userId)).isPresent(); // vua huy xong -> van hien

        assertThat(EmergencyService.stillVisible(e, e.getCancelledAt().plusSeconds(31 * 60))).isFalse();
    }
}
