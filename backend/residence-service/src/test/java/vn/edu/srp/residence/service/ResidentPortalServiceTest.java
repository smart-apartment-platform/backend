package vn.edu.srp.residence.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.residence.repository.ApartmentRepository;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.entity.Facility;
import vn.edu.srp.residence.entity.FacilityBooking;
import vn.edu.srp.residence.repository.FacilityBookingRepository;
import vn.edu.srp.residence.repository.FacilityRepository;
import vn.edu.srp.residence.repository.HouseholdRepository;
import vn.edu.srp.residence.entity.NotificationRead;
import vn.edu.srp.residence.repository.NotificationReadRepository;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.entity.ResidentNotification;
import vn.edu.srp.residence.repository.ResidentNotificationRepository;
import vn.edu.srp.residence.dto.ResidentPortalDto;
import vn.edu.srp.residence.repository.ResidentRepository;
import vn.edu.srp.residence.entity.ResidentServiceRequest;
import vn.edu.srp.residence.repository.ResidentServiceRequestRepository;
import vn.edu.srp.residence.entity.ResidentVehicle;
import vn.edu.srp.residence.dto.ResidentVehicleDto;
import vn.edu.srp.residence.repository.ResidentVehicleRepository;
import vn.edu.srp.residence.entity.ServiceRequestAttachment;
import vn.edu.srp.residence.repository.ServiceRequestAttachmentRepository;
import vn.edu.srp.residence.entity.ServiceRequestHistory;
import vn.edu.srp.residence.repository.ServiceRequestHistoryRepository;
import vn.edu.srp.residence.entity.Visitor;
import vn.edu.srp.residence.repository.VisitorRepository;

@ExtendWith(MockitoExtension.class)
class ResidentPortalServiceTest {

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

    private final UUID userId = UUID.randomUUID();
    private Resident owner;

    @BeforeEach
    void setUp() {
        service = new ResidentPortalService(residents, apartments, households, vehicles, requests, notifications,
                notificationReads, facilities, bookings, visits,
                new ServiceRequestDetailService(requestAttachments, requestHistory, requests));
        owner = new Resident("Nguyen Thi Hoa", "A1", "A1-101", "0901111111", "hoa@srp.local",
                "001234567890", "FEMALE", "ACTIVE", LocalDate.of(2022, 3, 15), null);
        owner.setUserId(userId);
    }

    @Test
    void docTatCaChiGhiThongBaoChuaDoc() {
        ResidentNotification daDoc = new ResidentNotification("GENERAL", null, null, "Cu", "Da doc roi", "ANNOUNCEMENT");
        ResidentNotification chuaDoc1 = new ResidentNotification("PERSONAL", userId, null, "Moi 1", "a", "VISITOR_DECISION");
        ResidentNotification chuaDoc2 = new ResidentNotification("PERSONAL", null, "A1-101", "Moi 2", "b", "VISITOR_CONFIRMATION");
        when(residents.findByUserId(userId)).thenReturn(Optional.of(owner));
        when(notifications.findVisible(userId, "A1-101")).thenReturn(List.of(daDoc, chuaDoc1, chuaDoc2));
        when(notificationReads.existsById(new NotificationRead.Key(daDoc.getId(), userId))).thenReturn(true);
        when(notificationReads.existsById(new NotificationRead.Key(chuaDoc1.getId(), userId))).thenReturn(false);
        when(notificationReads.existsById(new NotificationRead.Key(chuaDoc2.getId(), userId))).thenReturn(false);

        int marked = service.markAllNotificationsRead(userId);

        // Chi ghi dong chua co: ghi lai dong da doc la thua va co the dung khoa chinh.
        assertThat(marked).isEqualTo(2);
        verify(notificationReads).saveAll(argThat((Iterable<NotificationRead> rows) -> {
            List<UUID> ids = new java.util.ArrayList<>();
            rows.forEach(r -> { if (userId.equals(r.getUserId())) ids.add(r.getNotificationId()); });
            return ids.size() == 2 && ids.containsAll(List.of(chuaDoc1.getId(), chuaDoc2.getId()));
        }));
    }

    @Test
    void docTatCaKhiKhongConGiChuaDocThiKhongGhi() {
        ResidentNotification daDoc = new ResidentNotification("GENERAL", null, null, "Cu", "Da doc roi", "ANNOUNCEMENT");
        when(residents.findByUserId(userId)).thenReturn(Optional.of(owner));
        when(notifications.findVisible(userId, "A1-101")).thenReturn(List.of(daDoc));
        when(notificationReads.existsById(new NotificationRead.Key(daDoc.getId(), userId))).thenReturn(true);

        assertThat(service.markAllNotificationsRead(userId)).isZero();
        verify(notificationReads, never()).saveAll(anyIterable());
    }

    @Test
    void traCuuTheoIdTraCaCuDanDaChuyenDi() {
        Resident daChuyenDi = new Resident("Nguyen Van An", "A1", "A1-101", "0902222222",
                "an@srp.local", "001234567891", "MALE", "MOVED_OUT", LocalDate.of(2021, 1, 5), null);
        when(residents.findById(daChuyenDi.getId())).thenReturn(Optional.of(daChuyenDi));

        ResidentPortalDto.SecurityResident result = service.securityResidentById(daChuyenDi.getId());

        // CO Y khong loc theo status: nguoi da chuyen di ma dang dung truoc cong chinh
        // la ca bao ve can biet nhat, va phai biet kem trang thai de khong cho vao.
        assertThat(result.fullName()).isEqualTo("Nguyen Van An");
        assertThat(result.apartmentCode()).isEqualTo("A1-101");
        assertThat(result.status()).isEqualTo("MOVED_OUT");
    }

    @Test
    void traCuuTheoIdKhongCoThiBao404() {
        UUID khongCo = UUID.randomUUID();
        when(residents.findById(khongCo)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.securityResidentById(khongCo))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("khong tim thay cu dan");
    }

    @Test
    void adminListGhepDungChuXeVaDuLieuThat() {
        ResidentVehicle vehicle = new ResidentVehicle(userId, owner.getApartmentCode(), "MOTORBIKE", "Honda", "Do", "29A-123.45");
        when(residents.findAll()).thenReturn(List.of(owner));
        when(vehicles.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(vehicle));

        List<ResidentPortalDto.AdminVehicle> result = service.adminVehicles();

        assertThat(result).singleElement().satisfies(item -> {
            assertThat(item.userId()).isEqualTo(userId);
            assertThat(item.ownerName()).isEqualTo("Nguyen Thi Hoa");
            assertThat(item.apartmentCode()).isEqualTo("A1-101");
            assertThat(item.color()).isEqualTo("Do");
            assertThat(item.licensePlate()).isEqualTo("29A-123.45");
        });
    }

    @Test
    void adminCreateChuanHoaVaDuaVaoDanhSachChoDuyet() {
        when(residents.findByUserId(userId)).thenReturn(Optional.of(owner));
        when(vehicles.existsByLicensePlate("29A-123.45")).thenReturn(false);
        when(vehicles.save(any(ResidentVehicle.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ResidentPortalDto.AdminVehicle result = service.createAdminVehicle(
                new ResidentPortalDto.CreateAdminVehicleRequest(userId, "motorbike", " Honda ", " Đỏ ", " 29a-123.45 ", "pending"));

        assertThat(result.ownerName()).isEqualTo("Nguyen Thi Hoa");
        assertThat(result.status()).isEqualTo("PENDING");
        ArgumentCaptor<ResidentVehicle> captor = ArgumentCaptor.forClass(ResidentVehicle.class);
        verify(vehicles).save(captor.capture());
        assertThat(captor.getValue().getVehicleType()).isEqualTo("MOTORBIKE");
        assertThat(captor.getValue().getBrand()).isEqualTo("Honda");
        assertThat(captor.getValue().getColor()).isEqualTo("Đỏ");
        assertThat(captor.getValue().getLicensePlate()).isEqualTo("29A-123.45");
    }

    @Test
    void cuDanTaoXeDapKhongCanBienSo() {
        when(residents.findByUserId(userId)).thenReturn(Optional.of(owner));
        when(vehicles.save(any(ResidentVehicle.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ResidentPortalDto.Vehicle result = service.createVehicle(userId,
                new ResidentVehicleDto.CreateRequest("BICYCLE", "Giant", null));

        ArgumentCaptor<ResidentVehicle> captor = ArgumentCaptor.forClass(ResidentVehicle.class);
        verify(vehicles).save(captor.capture());
        assertThat(captor.getValue().getVehicleType()).isEqualTo("BICYCLE");
        assertThat(captor.getValue().getLicensePlate()).isNull();
        assertThat(result.licensePlate()).isNull();
    }

    @Test
    void cuDanDangKyBienVangVaMauXe() {
        when(residents.findByUserId(userId)).thenReturn(Optional.of(owner));
        when(vehicles.existsByLicensePlate("30A-111.22")).thenReturn(false);
        when(vehicles.save(any(ResidentVehicle.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ResidentPortalDto.Vehicle result = service.createVehicle(userId,
                new ResidentVehicleDto.CreateRequest("CAR", "Toyota", "Đen", "30a-111.22", "yellow"));

        ArgumentCaptor<ResidentVehicle> captor = ArgumentCaptor.forClass(ResidentVehicle.class);
        verify(vehicles).save(captor.capture());
        assertThat(captor.getValue().getColor()).isEqualTo("Đen");
        assertThat(captor.getValue().getLicensePlateColor()).isEqualTo("YELLOW");
        assertThat(result.color()).isEqualTo("Đen");
        assertThat(result.licensePlateColor()).isEqualTo("YELLOW");
    }

    @Test
    void cuDanSuaPhuongTienBiTuChoiVaGuiLai() {
        UUID vehicleId = UUID.randomUUID();
        ResidentVehicle vehicle = new ResidentVehicle(userId, owner.getApartmentCode(), "CAR", "Toyota", "Đen", "30A-111.22");
        vehicle.setStatus("REJECTED");
        when(vehicles.findById(vehicleId)).thenReturn(Optional.of(vehicle));
        when(vehicles.existsByLicensePlate("30A-999.99")).thenReturn(false);
        when(vehicles.save(any(ResidentVehicle.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ResidentPortalDto.Vehicle result = service.updateVehicle(userId, vehicleId,
                new ResidentVehicleDto.CreateRequest("CAR", "Mazda", "Bạc", "30a-999.99", "YELLOW"));

        assertThat(result.status()).isEqualTo("PENDING");
        assertThat(result.licensePlate()).isEqualTo("30A-999.99");
        assertThat(result.licensePlateColor()).isEqualTo("YELLOW");
        assertThat(vehicle.getStatus()).isEqualTo("PENDING");
        assertThat(vehicle.getBrand()).isEqualTo("Mazda");
    }

    @Test
    void cuDanTaoOtoKhongCoBienSoBiTuChoi() {
        when(residents.findByUserId(userId)).thenReturn(Optional.of(owner));

        assertThatThrownBy(() -> service.createVehicle(userId,
                new ResidentVehicleDto.CreateRequest("CAR", "Toyota", null)))
                .isInstanceOf(ApiException.class)
                .hasMessage("bien so xe khong duoc de trong");
        verify(vehicles, never()).save(any());
    }

    @Test
    void adminCreateTrungBienSoBiTuChoi() {
        when(residents.findByUserId(userId)).thenReturn(Optional.of(owner));
        when(vehicles.existsByLicensePlate("29A-123.45")).thenReturn(true);

        assertThatThrownBy(() -> service.createAdminVehicle(new ResidentPortalDto.CreateAdminVehicleRequest(
                userId, "CAR", "Toyota", "Trắng", "29A-123.45", "PENDING")))
                .isInstanceOf(ApiException.class)
                .hasMessage("bien so xe da ton tai");
        verify(vehicles, never()).save(any());
    }

    @Test
    void adminUpdateDongBoLaiCanHoTheoChuXe() {
        UUID vehicleId = UUID.randomUUID();
        ResidentVehicle vehicle = new ResidentVehicle(userId, "A1-101", "CAR", "Toyota", "Trắng", "29A-123.45");
        when(vehicles.findById(vehicleId)).thenReturn(Optional.of(vehicle));
        when(residents.findByUserId(userId)).thenReturn(Optional.of(owner));
        when(vehicles.existsByLicensePlate("30A-999.99")).thenReturn(false);
        when(vehicles.save(any(ResidentVehicle.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ResidentPortalDto.AdminVehicle result = service.updateAdminVehicle(vehicleId,
                new ResidentPortalDto.UpdateAdminVehicleRequest(userId, "CAR", "Mazda", "Đen", "30A-999.99", "PENDING"));

        assertThat(result.status()).isEqualTo("PENDING");
        assertThat(vehicle.getApartmentCode()).isEqualTo("A1-101");
        assertThat(vehicle.getBrand()).isEqualTo("Mazda");
        assertThat(vehicle.getColor()).isEqualTo("Đen");
        assertThat(vehicle.getLicensePlate()).isEqualTo("30A-999.99");
    }

    @Test
    void adminDuyetPhuongTienChoVaGuiThongBaoChoCuDan() {
        UUID vehicleId = UUID.randomUUID();
        ResidentVehicle vehicle = new ResidentVehicle(userId, owner.getApartmentCode(), "MOTORBIKE", "Honda", "Đỏ", "29A-123.45");
        when(vehicles.findById(vehicleId)).thenReturn(Optional.of(vehicle));
        when(residents.findByUserId(userId)).thenReturn(Optional.of(owner));
        when(vehicles.save(any(ResidentVehicle.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ResidentPortalDto.AdminVehicle result = service.updateAdminVehicleStatus(vehicleId,
                new ResidentPortalDto.UpdateAdminVehicleStatusRequest("approved"));

        assertThat(result.status()).isEqualTo("APPROVED");
        assertThat(vehicle.getStatus()).isEqualTo("APPROVED");
        verify(notifications).save(any(ResidentNotification.class));
    }

    @Test
    void adminKhongDuocTaoPhuongTienDaDuyetNgay() {
        when(residents.findByUserId(userId)).thenReturn(Optional.of(owner));
        when(vehicles.existsByLicensePlate("29A-123.45")).thenReturn(false);

        assertThatThrownBy(() -> service.createAdminVehicle(new ResidentPortalDto.CreateAdminVehicleRequest(
                userId, "MOTORBIKE", "Honda", "Đỏ", "29A-123.45", "APPROVED")))
                .isInstanceOf(ApiException.class)
                .hasMessage("phuong tien moi phai o trang thai cho duyet");
        verify(vehicles, never()).save(any());
    }

    @Test
    void adminKhongDuocDuyetLaiPhuongTienDaXuLy() {
        UUID vehicleId = UUID.randomUUID();
        ResidentVehicle vehicle = new ResidentVehicle(userId, owner.getApartmentCode(), "CAR", "Toyota", "Trắng", "30A-123.45");
        vehicle.setStatus("APPROVED");
        when(vehicles.findById(vehicleId)).thenReturn(Optional.of(vehicle));

        assertThatThrownBy(() -> service.updateAdminVehicleStatus(vehicleId,
                new ResidentPortalDto.UpdateAdminVehicleStatusRequest("REJECTED")))
                .isInstanceOf(ApiException.class)
                .hasMessage("phuong tien da duoc xu ly, khong the cap nhat quyet dinh");
        verify(notifications, never()).save(any());
    }

    @Test
    void adminTuChoiPhuongTienBatBuocPhaiCoLyDo() {
        UUID vehicleId = UUID.randomUUID();
        ResidentVehicle vehicle = new ResidentVehicle(userId, owner.getApartmentCode(), "CAR", "Toyota", "Trắng", "30A-123.45");
        when(vehicles.findById(vehicleId)).thenReturn(Optional.of(vehicle));

        assertThatThrownBy(() -> service.updateAdminVehicleStatus(vehicleId,
                new ResidentPortalDto.UpdateAdminVehicleStatusRequest("REJECTED")))
                .isInstanceOf(ApiException.class)
                .hasMessage("tu choi phuong tien phai co ly do");
        verify(vehicles, never()).save(any());
        verify(notifications, never()).save(any());
    }

    @Test
    void adminDeleteXoaDuocCaPhuongTienDaDuyet() {
        UUID vehicleId = UUID.randomUUID();
        ResidentVehicle vehicle = new ResidentVehicle(userId, "A1-101", "CAR", "Toyota", "Trắng", "29A-123.45");
        when(vehicles.findById(vehicleId)).thenReturn(Optional.of(vehicle));

        service.deleteAdminVehicle(vehicleId);

        verify(vehicles).delete(vehicle);
    }

    @Test
    void adminDuyetLichDatTienIch() {
        Facility facility = new Facility("Phòng gym", "", "Tầng 1", LocalTime.of(6, 0),
                LocalTime.of(22, 0), true, "");
        FacilityBooking booking = new FacilityBooking(facility, userId, owner.getApartmentCode(),
                LocalDate.now().plusDays(1), LocalTime.of(18, 0), LocalTime.of(19, 0));
        when(bookings.findAllByOrderByBookingDateAscStartTimeAscCreatedAtAsc()).thenReturn(List.of(booking));
        when(bookings.findById(booking.getId())).thenReturn(Optional.of(booking));

        assertThat(service.adminBookings()).singleElement().satisfies(item -> {
            assertThat(item.facility()).isEqualTo("Phòng gym");
            assertThat(item.apartmentCode()).isEqualTo("A1-101");
            assertThat(item.status()).isEqualTo("PENDING");
        });

        ResidentPortalDto.AdminBooking updated = service.updateBookingStatus(booking.getId(),
                new ResidentPortalDto.UpdateBookingStatusRequest("confirmed"));

        assertThat(updated.status()).isEqualTo("CONFIRMED");
        assertThat(booking.getStatus()).isEqualTo("CONFIRMED");
    }

    @Test
    void cuDanKhongDatLichTrongQuaKhu() {
        when(residents.findByUserId(userId)).thenReturn(Optional.of(owner));
        UUID facilityId = UUID.randomUUID();
        Facility facility = new Facility("Phòng gym", "", "Tầng 1", LocalTime.of(6, 0),
                LocalTime.of(22, 0), true, "");
        when(facilities.findById(facilityId)).thenReturn(Optional.of(facility));

        assertThatThrownBy(() -> service.createBooking(userId, facilityId,
                new ResidentPortalDto.CreateBookingRequest(LocalDate.now().minusDays(1),
                        LocalTime.of(18, 0), LocalTime.of(19, 0))))
                .isInstanceOf(ApiException.class)
                .hasMessage("khong the dat khung gio da qua");
        verify(bookings, never()).save(any(FacilityBooking.class));
    }

    @Test
    void thongBaoCaNhanCoTheGuiTheoMaCanHo() {
        when(notifications.save(any(ResidentNotification.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ResidentPortalDto.Notification result = service.createNotification(
                new ResidentPortalDto.CreateNotificationRequest("PERSONAL", null, " A1-101 ",
                        "Bảo trì", "Thang máy bảo trì lúc 22h", "ANNOUNCEMENT"));

        assertThat(result.title()).isEqualTo("Bảo trì");
        ArgumentCaptor<ResidentNotification> captor = ArgumentCaptor.forClass(ResidentNotification.class);
        verify(notifications).save(captor.capture());
        assertThat(captor.getValue().getApartmentCode()).isEqualTo("A1-101");
    }

    @Test
    void adminKhongChoHoanTatYeuCauMoiTao() {
        UUID requestId = UUID.randomUUID();
        ResidentServiceRequest request = new ResidentServiceRequest(userId, owner.getApartmentCode(),
                "Vòi nước bị hư", "Kỹ thuật", "Kiểm tra giúp cư dân");
        when(requests.findById(requestId)).thenReturn(Optional.of(request));

        assertThatThrownBy(() -> service.updateRequestStatus(requestId, new ResidentPortalDto.UpdateServiceRequestStatus("DONE"), UUID.randomUUID(), "MANAGER"))
                .isInstanceOf(ApiException.class)
                .hasMessage("khong the chuyen yeu cau tu NEW sang DONE");
        assertThat(request.getStatus()).isEqualTo("NEW");
    }

    @Test
    void adminChiHoanTatYeuCauDangXuLy() {
        UUID requestId = UUID.randomUUID();
        ResidentServiceRequest request = new ResidentServiceRequest(userId, owner.getApartmentCode(),
                "Vòi nước bị hư", "Kỹ thuật", "Kiểm tra giúp cư dân");
        request.setStatus("PROCESSING");
        when(requests.findById(requestId)).thenReturn(Optional.of(request));

        ResidentPortalDto.AdminServiceRequest result = service.updateRequestStatus(requestId, new ResidentPortalDto.UpdateServiceRequestStatus("DONE"), UUID.randomUUID(), "MANAGER");

        assertThat(result.status()).isEqualTo("DONE");
        assertThat(request.getStatus()).isEqualTo("DONE");
    }

    @Test
    void adminDoiTrangThaiYeuCauThiBaoRiengNguoiTao() {
        UUID requestId = UUID.randomUUID();
        ResidentServiceRequest request = new ResidentServiceRequest(userId, owner.getApartmentCode(),
                "Vòi nước bị hư", "Kỹ thuật", "Kiểm tra giúp cư dân");
        when(requests.findById(requestId)).thenReturn(Optional.of(request));

        service.updateRequestStatus(requestId, new ResidentPortalDto.UpdateServiceRequestStatus("PROCESSING"), UUID.randomUUID(), "MANAGER");

        ArgumentCaptor<ResidentNotification> captor = ArgumentCaptor.forClass(ResidentNotification.class);
        verify(notifications).save(captor.capture());
        ResidentNotification saved = captor.getValue();
        assertThat(saved.getAudience()).isEqualTo("PERSONAL");
        assertThat(saved.getUserId()).isEqualTo(userId);
        // khong gan ma can ho de nguoi khac cung can khong thay thong bao rieng
        assertThat(saved.getApartmentCode()).isNull();
        assertThat(saved.getType()).isEqualTo("SERVICE_REQUEST_STATUS");
        assertThat(saved.getTitle()).isEqualTo("Yêu cầu đang được xử lý");
        assertThat(saved.getContent()).contains("Vòi nước bị hư");
    }

    @Test
    void adminGiuNguyenTrangThaiYeuCauThiKhongBao() {
        UUID requestId = UUID.randomUUID();
        ResidentServiceRequest request = new ResidentServiceRequest(userId, owner.getApartmentCode(),
                "Vòi nước bị hư", "Kỹ thuật", "Kiểm tra giúp cư dân");
        request.setStatus("PROCESSING");
        when(requests.findById(requestId)).thenReturn(Optional.of(request));

        service.updateRequestStatus(requestId, new ResidentPortalDto.UpdateServiceRequestStatus("PROCESSING"), UUID.randomUUID(), "MANAGER");

        verify(notifications, never()).save(any());
    }

    @Test
    void adminDoiTrangThaiGhiLichSuCoNguoiThucHienVaGhiChu() {
        UUID requestId = UUID.randomUUID();
        UUID managerId = UUID.randomUUID();
        ResidentServiceRequest request = new ResidentServiceRequest(userId, owner.getApartmentCode(),
                "Vòi nước bị hư", "THIET_BI", "Kiểm tra giúp cư dân");
        when(requests.findById(requestId)).thenReturn(Optional.of(request));

        service.updateRequestStatus(requestId, new ResidentPortalDto.UpdateServiceRequestStatus("PROCESSING", " Thợ đến chiều nay "),
                managerId, "MANAGER");

        ArgumentCaptor<ServiceRequestHistory> captor = ArgumentCaptor.forClass(ServiceRequestHistory.class);
        verify(requestHistory).save(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo("PROCESSING");
        assertThat(captor.getValue().getNote()).isEqualTo("Thợ đến chiều nay");
        assertThat(captor.getValue().getActorUserId()).isEqualTo(managerId);
        assertThat(captor.getValue().getActorRole()).isEqualTo("MANAGER");
    }

    @Test
    void taoYeuCauGhiLichSuMoiVaDinhKem() {
        when(residents.findByUserId(userId)).thenReturn(Optional.of(owner));
        when(requests.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ResidentPortalDto.ServiceRequest created = service.createRequest(userId, new ResidentPortalDto.CreateServiceRequest(
                "Rò nước", "nuoc", null, List.of(
                        new ResidentPortalDto.RequestAttachment("/api/v1/residence/files/ab-12.jpg", "IMAGE"),
                        new ResidentPortalDto.RequestAttachment("/api/v1/residence/files/cd-34.mp4", "VIDEO"))));

        assertThat(created.category()).isEqualTo("NUOC");
        verify(requestAttachments).saveAll(argThat((Iterable<ServiceRequestAttachment> rows) ->
                java.util.stream.StreamSupport.stream(rows.spliterator(), false).count() == 2));
        ArgumentCaptor<ServiceRequestHistory> captor = ArgumentCaptor.forClass(ServiceRequestHistory.class);
        verify(requestHistory).save(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo("NEW");
        assertThat(captor.getValue().getActorUserId()).isEqualTo(userId);
        assertThat(captor.getValue().getActorRole()).isEqualTo("RESIDENT");
    }

    @Test
    void taoYeuCauUrlDinhKemSaiDangBiTuChoi() {
        when(residents.findByUserId(userId)).thenReturn(Optional.of(owner));

        assertThatThrownBy(() -> service.createRequest(userId, new ResidentPortalDto.CreateServiceRequest(
                "Rò nước", "NUOC", null,
                List.of(new ResidentPortalDto.RequestAttachment("https://evil.example/a.jpg", "IMAGE")))))
                .isInstanceOf(ApiException.class).hasMessage("duong dan tep dinh kem khong hop le");
        assertThatThrownBy(() -> service.createRequest(userId, new ResidentPortalDto.CreateServiceRequest(
                "Rò nước", "NUOC", null,
                List.of(new ResidentPortalDto.RequestAttachment("/api/v1/residence/files/x.pdf", "IMAGE")))))
                .isInstanceOf(ApiException.class);
        verify(requests, never()).save(any());
    }

    @Test
    void taoYeuCauQua5DinhKemBiTuChoi() {
        when(residents.findByUserId(userId)).thenReturn(Optional.of(owner));
        List<ResidentPortalDto.RequestAttachment> sau = java.util.Collections.nCopies(6,
                new ResidentPortalDto.RequestAttachment("/api/v1/residence/files/ab-12.jpg", "IMAGE"));

        assertThatThrownBy(() -> service.createRequest(userId,
                new ResidentPortalDto.CreateServiceRequest("Rò nước", "NUOC", null, sau)))
                .isInstanceOf(ApiException.class).hasMessage("toi da 5 tep dinh kem");
    }

    @Test
    void taoYeuCauLoaiSaiBiTuChoi() {
        when(residents.findByUserId(userId)).thenReturn(Optional.of(owner));

        assertThatThrownBy(() -> service.createRequest(userId,
                new ResidentPortalDto.CreateServiceRequest("Rò nước", "Ky thuat", null)))
                .isInstanceOf(ApiException.class).hasMessage("loai yeu cau khong hop le");
    }

    @Test
    void cuDanHuyYeuCauCungGhiLichSu() {
        UUID requestId = UUID.randomUUID();
        ResidentServiceRequest request = new ResidentServiceRequest(userId, owner.getApartmentCode(), "t", "KHAC", null);
        when(requests.findById(requestId)).thenReturn(Optional.of(request));

        service.cancelRequest(userId, requestId);

        ArgumentCaptor<ServiceRequestHistory> captor = ArgumentCaptor.forClass(ServiceRequestHistory.class);
        verify(requestHistory).save(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo("CANCELLED");
        assertThat(captor.getValue().getActorRole()).isEqualTo("RESIDENT");
    }

    @Test
    void danhGiaKhiChuaHoanTatBiTuChoi() {
        UUID requestId = UUID.randomUUID();
        ResidentServiceRequest request = new ResidentServiceRequest(userId, owner.getApartmentCode(), "t", "KHAC", null);
        when(requests.findById(requestId)).thenReturn(Optional.of(request));
        ServiceRequestDetailService details = new ServiceRequestDetailService(requestAttachments, requestHistory, requests);

        assertThatThrownBy(() -> details.rate(userId, requestId, new ResidentPortalDto.RateServiceRequest(5, null)))
                .isInstanceOf(ApiException.class).extracting("status").isEqualTo(org.springframework.http.HttpStatus.CONFLICT);
    }

    @Test
    void danhGiaMotLanDuNhatKhiDone() {
        UUID requestId = UUID.randomUUID();
        ResidentServiceRequest request = new ResidentServiceRequest(userId, owner.getApartmentCode(), "t", "KHAC", null);
        request.setStatus("DONE");
        when(requests.findById(requestId)).thenReturn(Optional.of(request));
        when(requests.rateIfUnrated(eq(requestId), eq((short) 4), eq("tot"), any())).thenAnswer(inv -> {
            request.rate(4, "tot");
            return 1;
        });
        ServiceRequestDetailService details = new ServiceRequestDetailService(requestAttachments, requestHistory, requests);

        ResidentPortalDto.ServiceRequest rated = details.rate(userId, requestId, new ResidentPortalDto.RateServiceRequest(4, " tot "));

        assertThat(rated.rating()).isEqualTo((short) 4);
        assertThat(rated.ratingComment()).isEqualTo("tot");
        assertThat(rated.ratedAt()).isNotNull();
        // lan 2 (da co rating): kiem tra ban dau da chan
        assertThatThrownBy(() -> details.rate(userId, requestId, new ResidentPortalDto.RateServiceRequest(5, null)))
                .isInstanceOf(ApiException.class).extracting("status").isEqualTo(org.springframework.http.HttpStatus.CONFLICT);
    }

    @Test
    void danhGiaDuaDuaThuaCuocBiConflictDuUpdateTraKhong() {
        UUID requestId = UUID.randomUUID();
        ResidentServiceRequest request = new ResidentServiceRequest(userId, owner.getApartmentCode(), "t", "KHAC", null);
        request.setStatus("DONE");
        when(requests.findById(requestId)).thenReturn(Optional.of(request));
        when(requests.rateIfUnrated(any(), any(), any(), any())).thenReturn(0);
        ServiceRequestDetailService details = new ServiceRequestDetailService(requestAttachments, requestHistory, requests);

        assertThatThrownBy(() -> details.rate(userId, requestId, new ResidentPortalDto.RateServiceRequest(5, null)))
                .isInstanceOf(ApiException.class).extracting("status").isEqualTo(org.springframework.http.HttpStatus.CONFLICT);
    }

    @Test
    void urlDinhKemQuaDai300KyTuBiTuChoi() {
        when(residents.findByUserId(userId)).thenReturn(Optional.of(owner));
        String url = "/api/v1/residence/files/" + "a".repeat(300) + ".jpg";

        assertThatThrownBy(() -> service.createRequest(userId, new ResidentPortalDto.CreateServiceRequest(
                "t", "NUOC", null, List.of(new ResidentPortalDto.RequestAttachment(url, "IMAGE")))))
                .isInstanceOf(ApiException.class).hasMessage("duong dan tep dinh kem khong hop le");
    }

    @Test
    void capNhatCungTrangThaiKemGhiChuVanGhiLichSuNhungKhongBaoLai() {
        UUID requestId = UUID.randomUUID();
        ResidentServiceRequest request = new ResidentServiceRequest(userId, owner.getApartmentCode(), "t", "KHAC", null);
        request.setStatus("PROCESSING");
        when(requests.findById(requestId)).thenReturn(Optional.of(request));

        service.updateRequestStatus(requestId, new ResidentPortalDto.UpdateServiceRequestStatus("PROCESSING", "Doi linh kien"),
                UUID.randomUUID(), "MANAGER");

        ArgumentCaptor<ServiceRequestHistory> captor = ArgumentCaptor.forClass(ServiceRequestHistory.class);
        verify(requestHistory).save(captor.capture());
        assertThat(captor.getValue().getNote()).isEqualTo("Doi linh kien");
        verify(notifications, never()).save(any());
    }

    @Test
    void nguoiKhacDanhGiaYeuCauThiNotFound() {
        UUID requestId = UUID.randomUUID();
        ResidentServiceRequest request = new ResidentServiceRequest(userId, owner.getApartmentCode(), "t", "KHAC", null);
        request.setStatus("DONE");
        when(requests.findById(requestId)).thenReturn(Optional.of(request));
        ServiceRequestDetailService details = new ServiceRequestDetailService(requestAttachments, requestHistory, requests);

        assertThatThrownBy(() -> details.rate(UUID.randomUUID(), requestId, new ResidentPortalDto.RateServiceRequest(5, null)))
                .isInstanceOf(ApiException.class).extracting("status").isEqualTo(org.springframework.http.HttpStatus.NOT_FOUND);
    }

    @Test
    void adminDuyetLichDatThiBaoRiengNguoiDat() {
        Facility facility = new Facility("Phòng gym", "", "Tầng 1", LocalTime.of(6, 0),
                LocalTime.of(22, 0), true, "");
        FacilityBooking booking = new FacilityBooking(facility, userId, owner.getApartmentCode(),
                LocalDate.of(2026, 10, 6), LocalTime.of(18, 0), LocalTime.of(19, 0));
        when(bookings.findById(booking.getId())).thenReturn(Optional.of(booking));

        service.updateBookingStatus(booking.getId(), new ResidentPortalDto.UpdateBookingStatusRequest("CONFIRMED"));

        ArgumentCaptor<ResidentNotification> captor = ArgumentCaptor.forClass(ResidentNotification.class);
        verify(notifications).save(captor.capture());
        ResidentNotification saved = captor.getValue();
        assertThat(saved.getUserId()).isEqualTo(userId);
        assertThat(saved.getApartmentCode()).isNull();
        assertThat(saved.getType()).isEqualTo("BOOKING_STATUS");
        assertThat(saved.getTitle()).isEqualTo("Lịch đặt tiện ích đã được duyệt");
        assertThat(saved.getContent()).contains("Phòng gym", "06/10/2026", "18:00", "19:00");
    }

    @Test
    void adminHuyLichDatThiBaoRiengNguoiDat() {
        Facility facility = new Facility("Phòng gym", "", "Tầng 1", LocalTime.of(6, 0),
                LocalTime.of(22, 0), true, "");
        FacilityBooking booking = new FacilityBooking(facility, userId, owner.getApartmentCode(),
                LocalDate.of(2026, 10, 6), LocalTime.of(18, 0), LocalTime.of(19, 0));
        when(bookings.findById(booking.getId())).thenReturn(Optional.of(booking));

        service.updateBookingStatus(booking.getId(), new ResidentPortalDto.UpdateBookingStatusRequest("CANCELLED"));

        ArgumentCaptor<ResidentNotification> captor = ArgumentCaptor.forClass(ResidentNotification.class);
        verify(notifications).save(captor.capture());
        assertThat(captor.getValue().getUserId()).isEqualTo(userId);
        assertThat(captor.getValue().getApartmentCode()).isNull();
        assertThat(captor.getValue().getType()).isEqualTo("BOOKING_STATUS");
        assertThat(captor.getValue().getTitle()).isEqualTo("Lịch đặt tiện ích đã bị hủy");
    }

    @Test
    void adminGiuNguyenTrangThaiLichDatThiKhongBao() {
        Facility facility = new Facility("Phòng gym", "", "Tầng 1", LocalTime.of(6, 0),
                LocalTime.of(22, 0), true, "");
        FacilityBooking booking = new FacilityBooking(facility, userId, owner.getApartmentCode(),
                LocalDate.of(2026, 10, 6), LocalTime.of(18, 0), LocalTime.of(19, 0));
        booking.setStatus("CONFIRMED");
        when(bookings.findById(booking.getId())).thenReturn(Optional.of(booking));

        service.updateBookingStatus(booking.getId(), new ResidentPortalDto.UpdateBookingStatusRequest("CONFIRMED"));

        verify(notifications, never()).save(any());
    }

    @Test
    void adminKhongMoLaiLichDaHuy() {
        Facility facility = new Facility("Phòng gym", "", "Tầng 1", LocalTime.of(6, 0),
                LocalTime.of(22, 0), true, "");
        FacilityBooking booking = new FacilityBooking(facility, userId, owner.getApartmentCode(),
                LocalDate.now().plusDays(1), LocalTime.of(18, 0), LocalTime.of(19, 0));
        booking.setStatus("CANCELLED");
        when(bookings.findById(booking.getId())).thenReturn(Optional.of(booking));

        assertThatThrownBy(() -> service.updateBookingStatus(booking.getId(),
                new ResidentPortalDto.UpdateBookingStatusRequest("CONFIRMED")))
                .isInstanceOf(ApiException.class)
                .hasMessage("lich dat da huy khong the mo lai");
    }

    // --- Lat 4: khach tham chi con o he B ---

    @Test
    void tongQuanCuDanDemKhachHomNayTuHeB() {
        when(residents.findByUserId(userId)).thenReturn(Optional.of(owner));
        when(visits.countVisibleInRange(eq(owner.getId()), eq("A1-101"), any(Instant.class), any(Instant.class),
                eq(List.of(Visitor.CHO_DUYET, Visitor.HIEU_LUC)))).thenReturn(3L);

        assertThat(service.overview(userId).visitorsToday()).isEqualTo(3);

        // Khoang dem la tron mot ngay theo gio Viet Nam, chua thoi diem hien tai
        ArgumentCaptor<Instant> from = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Instant> to = ArgumentCaptor.forClass(Instant.class);
        verify(visits).countVisibleInRange(eq(owner.getId()), eq("A1-101"), from.capture(), to.capture(), any());
        assertThat(Duration.between(from.getValue(), to.getValue())).isEqualTo(Duration.ofDays(1));
        assertThat(Instant.now()).isBetween(from.getValue(), to.getValue());
    }

    @Test
    void tongQuanQuanLyDemKhachChoDuyetTuHeB() {
        when(visits.countByCreatedByAndStatus(Visitor.CU_DAN, Visitor.CHO_DUYET)).thenReturn(2L);

        assertThat(service.adminOverview().pendingVisitors()).isEqualTo(2);
    }

    @Test
    void troLyQuanLyHoiKhachDungSoLieuHeB() {
        when(visits.count()).thenReturn(5L);
        when(visits.countByStatus(Visitor.CHO_DUYET)).thenReturn(2L);
        when(visits.countByStatus(Visitor.HIEU_LUC)).thenReturn(1L);

        String answer = service.adminAnswer(new ResidentPortalDto.AssistantRequest("Có bao nhiêu khách?")).answer();

        assertThat(answer).contains("5 lượt", "2 lượt chờ duyệt", "1 lượt đã duyệt");
    }
}
