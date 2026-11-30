package vn.edu.srp.residence;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.residence.repository.ApartmentRepository;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.repository.FacilityBookingRepository;
import vn.edu.srp.residence.repository.FacilityRepository;
import vn.edu.srp.residence.repository.HouseholdRepository;
import vn.edu.srp.residence.repository.NotificationReadRepository;
import vn.edu.srp.residence.repository.ResidentNotificationRepository;
import vn.edu.srp.residence.dto.ResidentPortalDto;
import vn.edu.srp.residence.service.ResidentPortalService;
import vn.edu.srp.residence.repository.ResidentRepository;
import vn.edu.srp.residence.entity.ResidentServiceRequest;
import vn.edu.srp.residence.repository.ResidentServiceRequestRepository;
import vn.edu.srp.residence.repository.ResidentVehicleRepository;
import vn.edu.srp.residence.repository.ServiceRequestAttachmentRepository;
import vn.edu.srp.residence.service.ServiceRequestDetailService;
import vn.edu.srp.residence.entity.ServiceRequestHistory;
import vn.edu.srp.residence.repository.ServiceRequestHistoryRepository;
import vn.edu.srp.residence.repository.VisitorRepository;

/** P0-3: phan cong / uu tien / han xu ly yeu cau dich vu. */
@ExtendWith(MockitoExtension.class)
class ServiceRequestAssignmentTest {

    @Mock ResidentRepository residents;
    @Mock ApartmentRepository apartments;
    @Mock HouseholdRepository households;
    @Mock ResidentVehicleRepository vehicles;
    @Mock ResidentServiceRequestRepository requests;
    @Mock ResidentNotificationRepository notifications;
    @Mock NotificationReadRepository notificationReads;
    @Mock FacilityRepository facilities;
    @Mock FacilityBookingRepository bookings;
    @Mock VisitorRepository visits;
    @Mock ServiceRequestAttachmentRepository requestAttachments;
    @Mock ServiceRequestHistoryRepository requestHistory;

    ResidentPortalService service;
    private final UUID managerId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new ResidentPortalService(residents, apartments, households, vehicles, requests, notifications,
                notificationReads, facilities, bookings, visits,
                new ServiceRequestDetailService(requestAttachments, requestHistory, requests));
    }

    private ResidentServiceRequest request(String status) {
        ResidentServiceRequest r = new ResidentServiceRequest(UUID.randomUUID(), "A1-101", "Hong den", "DIEN", null);
        if (!"NEW".equals(status)) r.setStatus(status);
        return r;
    }

    @Test
    void phanCongGhiNguoiUuTienHanVaDongLichSu() {
        ResidentServiceRequest r = request("PROCESSING");
        UUID staff = UUID.randomUUID();
        Instant due = Instant.parse("2026-11-01T03:00:00Z");
        when(requests.findById(r.getId())).thenReturn(Optional.of(r));

        ResidentPortalDto.AdminServiceRequest dto = service.assignRequest(r.getId(),
                new ResidentPortalDto.AssignServiceRequest(staff, "Nguyen Van A", "high", due), managerId, "MANAGER");

        assertThat(dto.assigneeId()).isEqualTo(staff);
        assertThat(dto.assigneeName()).isEqualTo("Nguyen Van A");
        assertThat(dto.priority()).isEqualTo("HIGH");
        assertThat(dto.dueAt()).isEqualTo(due);
        ArgumentCaptor<ServiceRequestHistory> h = ArgumentCaptor.forClass(ServiceRequestHistory.class);
        verify(requestHistory).save(h.capture());
        assertThat(h.getValue().getStatus()).isEqualTo("PROCESSING");
        assertThat(h.getValue().getActorRole()).isEqualTo("MANAGER");
        // 03:00Z = 10:00 gio Viet Nam
        assertThat(h.getValue().getNote()).isEqualTo("Phân công: Nguyen Van A · Ưu tiên: Cao · Hạn: 01/11/2026 10:00");
    }

    @Test
    void assigneeIdNullLaBoPhanCong() {
        ResidentServiceRequest r = request("NEW");
        r.assign(UUID.randomUUID(), "Cu", "URGENT", Instant.now());
        when(requests.findById(r.getId())).thenReturn(Optional.of(r));

        ResidentPortalDto.AdminServiceRequest dto = service.assignRequest(r.getId(),
                new ResidentPortalDto.AssignServiceRequest(null, "Bi bo qua", "NORMAL", null), managerId, "ADMIN,MANAGER,SECURITY");

        assertThat(dto.assigneeId()).isNull();
        assertThat(dto.assigneeName()).isNull();
        assertThat(dto.dueAt()).isNull();
        ArgumentCaptor<ServiceRequestHistory> h = ArgumentCaptor.forClass(ServiceRequestHistory.class);
        verify(requestHistory).save(h.capture());
        assertThat(h.getValue().getNote()).isEqualTo("Phân công: bỏ phân công · Ưu tiên: Bình thường");
        assertThat(h.getValue().getActorRole()).isEqualTo("ADMIN");
    }

    @Test
    void cuDanKhongDuocPhanCong() {
        assertThatThrownBy(() -> service.assignRequest(UUID.randomUUID(),
                new ResidentPortalDto.AssignServiceRequest(null, null, "HIGH", null), managerId, "RESIDENT"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus().value()).isEqualTo(403));
        verify(requests, never()).findById(any());
    }

    @Test
    void uuTienSaiLa400() {
        assertThatThrownBy(() -> service.assignRequest(UUID.randomUUID(),
                new ResidentPortalDto.AssignServiceRequest(null, null, "GAP", null), managerId, "MANAGER"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus().value()).isEqualTo(400));
    }

    @Test
    void yeuCauDaKetThucKhongPhanCongDuoc() {
        ResidentServiceRequest r = request("PROCESSING");
        r.setStatus("DONE");
        when(requests.findById(r.getId())).thenReturn(Optional.of(r));
        assertThatThrownBy(() -> service.assignRequest(r.getId(),
                new ResidentPortalDto.AssignServiceRequest(null, null, "HIGH", null), managerId, "MANAGER"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus().value()).isEqualTo(409));
    }

    @Test
    void baoVeDuocGiaoXemVaHoanTatYeuCauCuaMinh() {
        UUID guard = UUID.randomUUID();
        ResidentServiceRequest r = request("PROCESSING");
        r.assign(guard, "Le Van Thanh", "HIGH", null);
        when(requests.findAllByAssigneeIdOrderByCreatedAtDesc(guard)).thenReturn(List.of(r));
        when(requests.findById(r.getId())).thenReturn(Optional.of(r));

        assertThat(service.assignedRequests(guard)).extracting(ResidentPortalDto.AdminServiceRequest::id)
                .containsExactly(r.getId());
        ResidentPortalDto.AdminServiceRequest dto = service.updateAssignedRequestStatus(r.getId(),
                new ResidentPortalDto.UpdateServiceRequestStatus("DONE", "Da thay voi"), guard, "SECURITY");

        assertThat(dto.status()).isEqualTo("DONE");
        ArgumentCaptor<ServiceRequestHistory> h = ArgumentCaptor.forClass(ServiceRequestHistory.class);
        verify(requestHistory).save(h.capture());
        assertThat(h.getValue().getActorRole()).isEqualTo("SECURITY");
    }

    @Test
    void khongSuaDuocYeuCauGiaoChoNguoiKhac() {
        ResidentServiceRequest r = request("PROCESSING");
        r.assign(UUID.randomUUID(), "Nguoi khac", "NORMAL", null);
        when(requests.findById(r.getId())).thenReturn(Optional.of(r));

        assertThatThrownBy(() -> service.updateAssignedRequestStatus(r.getId(),
                new ResidentPortalDto.UpdateServiceRequestStatus("DONE", null), UUID.randomUUID(), "SECURITY"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus().value()).isEqualTo(404));
        assertThat(r.getStatus()).isEqualTo("PROCESSING");
    }

    @Test
    void overdueChiKhiQuaHanVaChuaKetThuc() {
        Instant past = Instant.now().minus(Duration.ofHours(1));
        Instant future = Instant.now().plus(Duration.ofHours(1));
        ResidentServiceRequest quaHan = request("PROCESSING");
        quaHan.assign(null, null, "NORMAL", past);
        ResidentServiceRequest conHan = request("NEW");
        conHan.assign(null, null, "NORMAL", future);
        ResidentServiceRequest xongRoi = request("PROCESSING");
        xongRoi.setStatus("DONE");
        xongRoi.assign(null, null, "NORMAL", past);
        ResidentServiceRequest khongHan = request("NEW");
        when(requests.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(quaHan, conHan, xongRoi, khongHan));

        List<ResidentPortalDto.AdminServiceRequest> list = service.adminRequests();

        assertThat(list).extracting(ResidentPortalDto.AdminServiceRequest::overdue)
                .containsExactly(true, false, false, false);
        assertThat(list.get(3).priority()).isEqualTo("NORMAL");
    }
}
