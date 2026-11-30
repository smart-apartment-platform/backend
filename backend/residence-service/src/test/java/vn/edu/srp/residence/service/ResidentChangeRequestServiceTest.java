package vn.edu.srp.residence.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.edu.srp.common.event.DomainEvent;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.residence.repository.ApartmentRepository;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.entity.ResidentChangeRequest;
import vn.edu.srp.residence.dto.ResidentChangeRequestDto;
import vn.edu.srp.residence.repository.ResidentChangeRequestRepository;
import vn.edu.srp.residence.entity.ResidentNotification;
import vn.edu.srp.residence.repository.ResidentNotificationRepository;
import vn.edu.srp.residence.repository.ResidentRepository;

/** P0-6. Duyet chay qua ResidentService THAT (chi mock repository/outbox) de chung minh co phat su kien. */
@ExtendWith(MockitoExtension.class)
class ResidentChangeRequestServiceTest {

    @Mock ResidentChangeRequestRepository changeRequests;
    @Mock ResidentRepository residents;
    @Mock ResidentNotificationRepository notifications;
    @Mock ApartmentRepository apartments;
    @Mock OutboxRecorder outbox;
    @Mock ApartmentService apartmentService;
    @Mock OcrService ocrService;

    ResidentChangeRequestService service;
    private final UUID userId = UUID.randomUUID();
    private final UUID managerId = UUID.randomUUID();
    private Resident hoa;

    @BeforeEach
    void setUp() {
        ResidentService residentService = new ResidentService(residents, apartments, outbox, apartmentService, ocrService);
        service = new ResidentChangeRequestService(changeRequests, residents, residentService, notifications);
        hoa = new Resident("Nguyen Thi Hoa", "A1", "A1-101", "0901111111", "hoa@srp.local",
                "001234567890", "FEMALE", "ACTIVE", LocalDate.of(2022, 3, 15), null);
        hoa.setUserId(userId);
        lenient().when(residents.findByUserId(userId)).thenReturn(Optional.of(hoa));
        lenient().when(residents.findById(hoa.getId())).thenReturn(Optional.of(hoa));
        lenient().when(residents.findAllById(any())).thenReturn(List.of(hoa));
        lenient().when(changeRequests.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private void assertStatus(Runnable r, int code) {
        assertThatThrownBy(r::run).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getStatus().value()).isEqualTo(code));
    }

    private ResidentChangeRequestDto.Create create(Map<String, String> changes) {
        return new ResidentChangeRequestDto.Create(changes, "Doi so");
    }

    private ResidentChangeRequest pending(Map<String, String> changes, Map<String, String> old) {
        return new ResidentChangeRequest(hoa.getId(), userId, "A1-101", changes, old, "ly do");
    }

    @Test
    void taoBoGiaTriTrungVaGhiGiaTriCu() {
        Map<String, String> changes = new HashMap<>();
        changes.put("phone", "0909999999");
        changes.put("email", "hoa@srp.local");      // trung hien tai -> bo
        changes.put("gender", "female");            // chuan hoa FEMALE -> trung -> bo
        when(changeRequests.existsByResidentIdAndStatus(hoa.getId(), "PENDING")).thenReturn(false);

        ResidentChangeRequestDto.ChangeRequest dto = service.create(userId, create(changes));

        assertThat(dto.changes()).containsExactly(Map.entry("phone", "0909999999"));
        assertThat(dto.oldValues()).containsExactly(Map.entry("phone", "0901111111"));
        assertThat(dto.status()).isEqualTo("PENDING");
        assertThat(dto.residentName()).isEqualTo("Nguyen Thi Hoa");
        assertThat(dto.apartmentCode()).isEqualTo("A1-101");
        assertThat(dto.reason()).isEqualTo("Doi so");
    }

    @Test
    void khoaLaLa400() {
        assertStatus(() -> service.create(userId, create(Map.of("idCard", "1"))), 400);
        assertStatus(() -> service.create(userId, create(Map.of("apartmentCode", "B1-101"))), 400);
        verify(changeRequests, never()).save(any());
    }

    @Test
    void rongSauKhiBoTrungLa400() {
        assertStatus(() -> service.create(userId, create(Map.of("fullName", "Nguyen Thi Hoa"))), 400);
        assertStatus(() -> service.create(userId, create(Map.of())), 400);
        assertStatus(() -> service.create(userId, new ResidentChangeRequestDto.Create(null, null)), 400);
    }

    @Test
    void giaTriSaiDinhDangLa400() {
        assertStatus(() -> service.create(userId, create(Map.of("phone", "123"))), 400);
        assertStatus(() -> service.create(userId, create(Map.of("dateOfBirth", "15/03/1990"))), 400);
        assertStatus(() -> service.create(userId, create(Map.of("gender", "OTHER"))), 400);
        assertStatus(() -> service.create(userId, create(Map.of("email", "khong-phai-email"))), 400);
        assertStatus(() -> service.create(userId, create(Map.of("fullName", "  "))), 400);
    }

    @Test
    void daCoDeNghiChoDuyetLa409() {
        when(changeRequests.existsByResidentIdAndStatus(hoa.getId(), "PENDING")).thenReturn(true);
        assertStatus(() -> service.create(userId, create(Map.of("phone", "0909999999"))), 409);
    }

    @Test
    void huyChiKhiConChoVaCuaMinh() {
        ResidentChangeRequest r = pending(Map.of("phone", "0909999999"), Map.of("phone", "0901111111"));
        when(changeRequests.findById(r.getId())).thenReturn(Optional.of(r));
        service.cancel(userId, r.getId());
        verify(changeRequests).delete(r);

        assertStatus(() -> service.cancel(UUID.randomUUID(), r.getId()), 404);
        r.review("REJECTED", managerId, "x");
        assertStatus(() -> service.cancel(userId, r.getId()), 409);
    }

    @Test
    void duyetApVaoHoSoPhatSuKienVaThongBao() {
        Map<String, String> changes = new HashMap<>();
        changes.put("phone", "0909999999");
        changes.put("dateOfBirth", "1990-03-15");
        changes.put("hometown", "Nam Dinh");
        changes.put("email", null);                  // xoa email
        ResidentChangeRequest r = pending(changes, Map.of("phone", "0901111111"));
        when(changeRequests.findByIdForUpdate(r.getId())).thenReturn(Optional.of(r));

        ResidentChangeRequestDto.ChangeRequest dto = service.approve(r.getId(), null, managerId, "MANAGER");

        assertThat(dto.status()).isEqualTo("APPROVED");
        assertThat(dto.reviewedAt()).isNotNull();
        assertThat(hoa.getPhone()).isEqualTo("0909999999");
        assertThat(hoa.getDateOfBirth()).isEqualTo(LocalDate.of(1990, 3, 15));
        assertThat(hoa.getHometown()).isEqualTo("Nam Dinh");
        assertThat(hoa.getEmail()).isNull();
        // Ho so co tai khoan va email bi xoa -> them resident.email_changed de identity dong bo.
        ArgumentCaptor<DomainEvent> ev = ArgumentCaptor.forClass(DomainEvent.class);
        verify(outbox, org.mockito.Mockito.times(2)).record(ev.capture());
        assertThat(ev.getAllValues()).extracting(DomainEvent::eventType)
                .containsExactlyInAnyOrder("resident.updated", "resident.email_changed");
        ArgumentCaptor<ResidentNotification> n = ArgumentCaptor.forClass(ResidentNotification.class);
        verify(notifications).save(n.capture());
        assertThat(n.getValue().getUserId()).isEqualTo(userId);
        assertThat(n.getValue().getAudience()).isEqualTo("PERSONAL");
    }

    @Test
    void duyetTenTrenHoSoDaXacThucCccdGhiChuRo() {
        hoa.setVerificationStatus("VERIFIED");
        ResidentChangeRequest r = pending(Map.of("fullName", "Nguyen Thi Hoa B"), Map.of("fullName", "Nguyen Thi Hoa"));
        when(changeRequests.findByIdForUpdate(r.getId())).thenReturn(Optional.of(r));

        ResidentChangeRequestDto.ChangeRequest dto = service.approve(r.getId(), "Ok", managerId, "ADMIN,MANAGER,SECURITY");

        assertThat(hoa.getFullName()).isEqualTo("Nguyen Thi Hoa B");
        assertThat(hoa.getVerificationStatus()).isEqualTo("VERIFIED");
        assertThat(dto.reviewNote()).startsWith("Ok").contains("CCCD");
    }

    @Test
    void tuChoiGhiLyDoVaThongBao() {
        ResidentChangeRequest r = pending(Map.of("phone", "0909999999"), Map.of("phone", "0901111111"));
        when(changeRequests.findByIdForUpdate(r.getId())).thenReturn(Optional.of(r));

        ResidentChangeRequestDto.ChangeRequest dto = service.reject(r.getId(), "Thieu giay to", managerId, "MANAGER");

        assertThat(dto.status()).isEqualTo("REJECTED");
        assertThat(dto.reviewNote()).isEqualTo("Thieu giay to");
        assertThat(hoa.getPhone()).isEqualTo("0901111111");
        verify(outbox, never()).record(any());
        verify(notifications).save(any());
    }

    @Test
    void duyetLaiYeuCauDaXuLyLa409() {
        ResidentChangeRequest r = pending(Map.of("phone", "0909999999"), Map.of("phone", "0901111111"));
        r.review("APPROVED", managerId, null);
        when(changeRequests.findByIdForUpdate(r.getId())).thenReturn(Optional.of(r));
        assertStatus(() -> service.approve(r.getId(), null, managerId, "MANAGER"), 409);
        assertStatus(() -> service.reject(r.getId(), "x", managerId, "MANAGER"), 409);
    }

    @Test
    void cuDanKhongDuyetDuoc403() {
        UUID id = UUID.randomUUID();
        assertStatus(() -> service.approve(id, null, userId, "RESIDENT"), 403);
        assertStatus(() -> service.reject(id, "x", userId, "RESIDENT"), 403);
        assertStatus(() -> service.adminList("RESIDENT", null), 403);
        verify(changeRequests, never()).findByIdForUpdate(any());
    }

    @Test
    void danhSachQuanLyKhongStatusLaTatCaCoStatusThiLoc() {
        ResidentChangeRequest r = pending(Map.of("phone", "0909999999"), Map.of("phone", "0901111111"));
        when(changeRequests.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(r));
        when(changeRequests.findAllByStatusOrderByCreatedAtDesc("PENDING")).thenReturn(List.of(r));

        assertThat(service.adminList("MANAGER", null)).hasSize(1);
        assertThat(service.adminList("MANAGER", "pending")).hasSize(1);
        assertStatus(() -> service.adminList("MANAGER", "XYZ"), 400);
    }

    @Test
    void cuDanChuaCoHoSoXemDanhSachRong() {
        UUID other = UUID.randomUUID();
        when(residents.findByUserId(other)).thenReturn(Optional.empty());
        assertThat(service.mine(other)).isEmpty();
    }
}
