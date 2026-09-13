package vn.edu.srp.residence;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ResidentPortalServiceTest {

    @Mock ResidentRepository residents;
    @Mock ApartmentRepository apartments;
    @Mock HouseholdRepository households;
    @Mock ResidentVehicleRepository vehicles;
    @Mock ResidentVisitorRepository visitors;
    @Mock ResidentServiceRequestRepository requests;
    @Mock ResidentNotificationRepository notifications;
    @Mock NotificationReadRepository notificationReads;
    @Mock FacilityRepository facilities;
    @Mock FacilityBookingRepository bookings;

    @InjectMocks ResidentPortalService service;

    private final UUID userId = UUID.randomUUID();
    private Resident owner;

    @BeforeEach
    void setUp() {
        owner = new Resident("Nguyen Thi Hoa", "A1", "A1-101", "0901111111", "hoa@srp.local",
                "001234567890", "FEMALE", "ACTIVE", LocalDate.of(2022, 3, 15), null);
        owner.setUserId(userId);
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
    void adminCreateChuanHoaVaChoPhepDuyet() {
        when(residents.findByUserId(userId)).thenReturn(Optional.of(owner));
        when(vehicles.existsByLicensePlate("29A-123.45")).thenReturn(false);
        when(vehicles.save(any(ResidentVehicle.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ResidentPortalDto.AdminVehicle result = service.createAdminVehicle(
                new ResidentPortalDto.CreateAdminVehicleRequest(userId, "motorbike", " Honda ", " Đỏ ", " 29a-123.45 ", "approved"));

        assertThat(result.ownerName()).isEqualTo("Nguyen Thi Hoa");
        assertThat(result.status()).isEqualTo("APPROVED");
        ArgumentCaptor<ResidentVehicle> captor = ArgumentCaptor.forClass(ResidentVehicle.class);
        verify(vehicles).save(captor.capture());
        assertThat(captor.getValue().getVehicleType()).isEqualTo("MOTORBIKE");
        assertThat(captor.getValue().getBrand()).isEqualTo("Honda");
        assertThat(captor.getValue().getColor()).isEqualTo("Đỏ");
        assertThat(captor.getValue().getLicensePlate()).isEqualTo("29A-123.45");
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
                new ResidentPortalDto.UpdateAdminVehicleRequest(userId, "CAR", "Mazda", "Đen", "30A-999.99", "REJECTED"));

        assertThat(result.status()).isEqualTo("REJECTED");
        assertThat(vehicle.getApartmentCode()).isEqualTo("A1-101");
        assertThat(vehicle.getBrand()).isEqualTo("Mazda");
        assertThat(vehicle.getColor()).isEqualTo("Đen");
        assertThat(vehicle.getLicensePlate()).isEqualTo("30A-999.99");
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

    @Test
    void giaoHangKhongBietNgayVanTaoDuocMaLinhHoat() {
        when(residents.findByUserId(userId)).thenReturn(Optional.of(owner));
        when(visitors.save(any(ResidentVisitor.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ResidentPortalDto.Visitor result = service.createVisitor(userId,
                new ResidentPortalDto.CreateVisitorRequest("Shopee Express", "0902222222", null, "Giao hàng"));

        assertThat(result.date()).isNull();
        assertThat(result.purpose()).isEqualTo("Giao hàng");
        verify(visitors).save(any(ResidentVisitor.class));
    }

    @Test
    void khachThuongBatBuocPhaiCoNgayDen() {
        when(residents.findByUserId(userId)).thenReturn(Optional.of(owner));

        assertThatThrownBy(() -> service.createVisitor(userId,
                new ResidentPortalDto.CreateVisitorRequest("Nguyen Van A", "0902222222", null, "Thăm gia đình")))
                .isInstanceOf(ApiException.class)
                .hasMessage("khach tham phai co ngay den; chi dang ky giao hang moi duoc bo trong ngay");
        verify(visitors, never()).save(any());
    }

    @Test
    void shipperMaLinhHoatDuocPhepVaoKhongCanBietTruocNgayGiao() {
        ResidentVisitor delivery = new ResidentVisitor(userId, owner.getApartmentCode(),
                "Shopee Express", "0902222222", null, "Giao hàng", "SRP-FLEX1234");
        delivery.setStatus("APPROVED");
        when(visitors.findByAccessCode("SRP-FLEX1234")).thenReturn(Optional.of(delivery));

        ResidentPortalDto.AccessVerification result = service.verifyShipperAccess("srp-flex1234", "IN");

        assertThat(result.allowed()).isTrue();
        assertThat(delivery.getStatus()).isEqualTo("USED");
    }
}
