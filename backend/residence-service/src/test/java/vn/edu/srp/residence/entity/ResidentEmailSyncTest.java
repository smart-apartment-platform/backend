package vn.edu.srp.residence.entity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.edu.srp.common.event.DomainEvent;
import vn.edu.srp.common.event.Topics;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.residence.dto.UpdateResidentRequest;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.residence.repository.ApartmentRepository;
import vn.edu.srp.residence.service.ApartmentService;
import vn.edu.srp.residence.service.OcrService;
import vn.edu.srp.residence.repository.ResidentRepository;
import vn.edu.srp.residence.service.ResidentService;

/** Dong bo email ho so -> tai khoan: resident.email_changed chi phat khi email THAT SU doi va co userId. */
@ExtendWith(MockitoExtension.class)
class ResidentEmailSyncTest {

    @Mock ResidentRepository residents;
    @Mock ApartmentRepository apartments;
    @Mock OutboxRecorder outbox;
    @Mock ApartmentService apartmentService;
    @Mock OcrService ocrService;

    ResidentService service;
    final UUID userId = UUID.randomUUID();
    Resident hoa;

    @BeforeEach
    void setUp() {
        service = new ResidentService(residents, apartments, outbox, apartmentService, ocrService);
        hoa = new Resident("Nguyen Thi Hoa", "A1", "A1-101", "0901111111", "hoa@srp.local",
                "001234567890", "FEMALE", "ACTIVE", LocalDate.of(2022, 3, 15), null);
        hoa.setUserId(userId);
        lenient().when(residents.findById(hoa.getId())).thenReturn(Optional.of(hoa));
        lenient().when(residents.findByUserId(userId)).thenReturn(Optional.of(hoa));
    }

    static UpdateResidentRequest email(String e) {
        return new UpdateResidentRequest(null, null, null, null, e, null, null, null, null);
    }

    List<DomainEvent> events() {
        ArgumentCaptor<DomainEvent> c = ArgumentCaptor.forClass(DomainEvent.class);
        verify(outbox, atLeast(0)).record(c.capture());
        return c.getAllValues();
    }

    List<DomainEvent> emailChanged() {
        return events().stream().filter(e -> "resident.email_changed".equals(e.eventType())).toList();
    }

    @Test @DisplayName("update doi email -> dung mot resident.email_changed, payload residentId/userId/email da trim")
    void updateDoiEmail() {
        service.update(hoa.getId(), email("  Hoa.Moi@srp.local "));

        List<DomainEvent> ev = emailChanged();
        assertThat(ev).hasSize(1);
        DomainEvent e = ev.get(0);
        assertThat(e.topic()).isEqualTo(Topics.RESIDENT_EVENTS);
        assertThat(e.aggregateId()).isEqualTo(hoa.getId().toString());
        JsonNode data = new ObjectMapper().valueToTree(e).path("data");
        assertThat(data.path("residentId").asText()).isEqualTo(hoa.getId().toString());
        assertThat(data.path("userId").asText()).isEqualTo(userId.toString());
        assertThat(data.path("email").asText()).isEqualTo("Hoa.Moi@srp.local");
        assertThat(hoa.getEmail()).isEqualTo("Hoa.Moi@srp.local");
        // su kien cu van phat, va KHONG lo email
        assertThat(events()).extracting(DomainEvent::eventType).contains("resident.updated");
        DomainEvent updated = events().stream().filter(x -> "resident.updated".equals(x.eventType())).findFirst().orElseThrow();
        assertThat(new ObjectMapper().valueToTree(updated).path("data").has("email")).isFalse();
    }

    @Test @DisplayName("xoa email (chuoi rong) -> email_changed voi email null")
    void xoaEmail() {
        service.update(hoa.getId(), email(""));

        List<DomainEvent> ev = emailChanged();
        assertThat(ev).hasSize(1);
        assertThat(new ObjectMapper().valueToTree(ev.get(0)).path("data").path("email").isNull()).isTrue();
        assertThat(hoa.getEmail()).isNull();
    }

    @Test @DisplayName("email chi khac hoa thuong/khoang trang -> khong phat")
    void chiKhacHoaThuong() {
        service.update(hoa.getId(), email("  HOA@SRP.local  "));
        assertThat(emailChanged()).isEmpty();
    }

    @Test @DisplayName("khong gui email (null) -> khong phat")
    void khongGuiEmail() {
        service.update(hoa.getId(), new UpdateResidentRequest(null, null, null, "0909999999", null, null, null, null, null));
        assertThat(emailChanged()).isEmpty();
    }

    @Test @DisplayName("null <-> chuoi rong coi nhu bang nhau -> khong phat")
    void nullVaRong() {
        Resident r = new Resident("B", "A1", "A1-101", null, null, "001234567891", "MALE", "ACTIVE", LocalDate.of(2022, 1, 1), null);
        r.setUserId(UUID.randomUUID());
        when(residents.findById(r.getId())).thenReturn(Optional.of(r));
        service.update(r.getId(), email("   "));
        assertThat(emailChanged()).isEmpty();
    }

    @Test @DisplayName("ho so khong co userId -> khong phat")
    void khongCoUserId() {
        hoa.setUserId(null);
        service.update(hoa.getId(), email("khac@srp.local"));
        assertThat(emailChanged()).isEmpty();
        assertThat(hoa.getEmail()).isEqualTo("khac@srp.local");
    }

    @Test @DisplayName("cu dan tu sua /me doi email -> phat")
    void updateMe() {
        service.updateMe(userId, email("me@srp.local"));
        assertThat(emailChanged()).hasSize(1);
    }

    @Test @DisplayName("identity bao email moi -> cap nhat ho so qua update (phat ca resident.updated)")
    void dongBoTuTaiKhoan() {
        service.syncEmailFromAccount(userId, "moi@srp.local");

        assertThat(hoa.getEmail()).isEqualTo("moi@srp.local");
        assertThat(events()).extracting(DomainEvent::eventType).contains("resident.updated", "resident.email_changed");
    }

    @Test @DisplayName("identity bao email null -> xoa email ho so")
    void dongBoTuTaiKhoanNull() {
        service.syncEmailFromAccount(userId, null);
        assertThat(hoa.getEmail()).isNull();
    }

    @Test @DisplayName("identity bao email giong (khac hoa thuong) -> khong ghi gi")
    void dongBoTuTaiKhoanGiong() {
        service.syncEmailFromAccount(userId, " HOA@srp.local");

        assertThat(hoa.getEmail()).isEqualTo("hoa@srp.local");
        verify(outbox, never()).record(any());
    }

    @Test @DisplayName("identity bao email cho userId khong co ho so -> bo qua")
    void dongBoTuTaiKhoanKhongCoHoSo() {
        UUID khac = UUID.randomUUID();
        when(residents.findByUserId(khac)).thenReturn(Optional.empty());

        service.syncEmailFromAccount(khac, "x@srp.local");

        verify(outbox, never()).record(any());
    }
}
