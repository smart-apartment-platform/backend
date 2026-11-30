package vn.edu.srp.residence.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.residence.entity.Apartment;
import vn.edu.srp.residence.repository.ApartmentRepository;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.entity.Lease;
import vn.edu.srp.residence.dto.LeaseDto;
import vn.edu.srp.residence.repository.LeaseRepository;
import vn.edu.srp.residence.repository.ResidentRepository;

@ExtendWith(MockitoExtension.class)
class LeaseServiceTest {

    @Mock LeaseRepository leases;
    @Mock ApartmentRepository apartments;
    @Mock ResidentRepository residents;

    LeaseService service;
    private final LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));

    @BeforeEach
    void setUp() { service = new LeaseService(leases, apartments, residents); }

    private Apartment apt() {
        return new Apartment("A1-101", "A1", (short) 1, BigDecimal.TEN, (short) 1, (short) 1, "VACANT", 0L, null);
    }

    private LeaseDto.Upsert body(LocalDate start, LocalDate end) {
        return new LeaseDto.Upsert("A1-101", null, "Tran Van B", "0901234567", start, end, 8_000_000L, null, null);
    }

    private void assertStatus(Runnable r, int code) {
        assertThatThrownBy(r::run).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getStatus().value()).isEqualTo(code));
    }

    @Test
    void cuDanBi403OMoiEndpoint() {
        UUID id = UUID.randomUUID();
        assertStatus(() -> service.list("RESIDENT", null, null, null, null), 403);
        assertStatus(() -> service.get("RESIDENT", id), 403);
        assertStatus(() -> service.create("RESIDENT", body(today, today.plusMonths(6))), 403);
        assertStatus(() -> service.update("RESIDENT", id, body(today, today.plusMonths(6))), 403);
        assertStatus(() -> service.terminate("RESIDENT", id, new LeaseDto.Terminate(today, null)), 403);
        assertStatus(() -> service.list(null, null, null, null, null), 403);
        verify(leases, never()).save(any());
    }

    @Test
    void taoHopDongTinhDaysLeftVaSapHetHan() {
        when(apartments.findByCodeForUpdate("A1-101")).thenReturn(Optional.of(apt()));
        when(leases.existsActiveOverlap(eq("A1-101"), any(), any(), isNull())).thenReturn(false);
        when(leases.save(any())).thenAnswer(i -> i.getArgument(0));

        LeaseDto.Lease dto = service.create("MANAGER", body(today.minusMonths(6), today.plusDays(10)));

        assertThat(dto.status()).isEqualTo("ACTIVE");
        assertThat(dto.daysLeft()).isEqualTo(10);
        assertThat(dto.expiringSoon()).isTrue();
        assertThat(dto.deposit()).isZero();
        assertThat(dto.monthlyRent()).isEqualTo(8_000_000L);
    }

    @Test
    void chongThoiGianVoiHopDongActiveLa409() {
        when(apartments.findByCodeForUpdate("A1-101")).thenReturn(Optional.of(apt()));
        when(leases.existsActiveOverlap(eq("A1-101"), any(), any(), isNull())).thenReturn(true);
        assertStatus(() -> service.create("ADMIN,MANAGER,SECURITY", body(today, today.plusMonths(6))), 409);
        verify(leases, never()).save(any());
    }

    @Test
    void canHoKhongTonTaiLa400VaNgayNguocLa400() {
        when(apartments.findByCodeForUpdate("A1-101")).thenReturn(Optional.empty());
        assertStatus(() -> service.create("MANAGER", body(today, today.plusMonths(6))), 400);
        assertStatus(() -> service.create("MANAGER", body(today, today.minusDays(1))), 400);
    }

    @Test
    void cuDanLienKetPhaiTonTai() {
        UUID rid = UUID.randomUUID();
        when(residents.existsById(rid)).thenReturn(false);
        assertStatus(() -> service.create("MANAGER", new LeaseDto.Upsert("A1-101", rid, "B", null,
                today, today.plusMonths(1), 1L, 0L, null)), 400);
    }

    @Test
    void activeDaQuaHanHienThiEnded() {
        Lease l = new Lease("A1-101", null, "B", null, today.minusYears(1), today.minusDays(1), 1L, 0L, null);
        when(leases.findById(l.getId())).thenReturn(Optional.of(l));
        LeaseDto.Lease dto = service.get("MANAGER", l.getId());
        assertThat(dto.status()).isEqualTo("ENDED");
        assertThat(dto.daysLeft()).isEqualTo(-1);
        assertThat(dto.expiringSoon()).isFalse();
    }

    @Test
    void locTheoTrangThaiHieuLucSapHetHanVaTuKhoa() {
        Lease active = new Lease("A1-101", null, "Tran Van B", "0901", today.minusMonths(1), today.plusDays(20), 1L, 0L, null);
        Lease xa = new Lease("A1-102", null, "Le Thi C", "0902", today.minusMonths(1), today.plusDays(200), 1L, 0L, null);
        Lease het = new Lease("A1-103", null, "Pham D", "0903", today.minusYears(1), today.minusDays(3), 1L, 0L, null);
        Lease cham = new Lease("A1-104", null, "Vo E", "0904", today.minusYears(1), today.plusDays(5), 1L, 0L, null);
        cham.terminate(today, "x");
        when(leases.findAllByOrderByEndDateAsc()).thenReturn(List.of(het, cham, active, xa));

        assertThat(service.list("MANAGER", null, null, null, null)).hasSize(4);
        assertThat(service.list("MANAGER", "ACTIVE", null, null, null)).extracting(LeaseDto.Lease::apartmentCode)
                .containsExactly("A1-101", "A1-102");
        assertThat(service.list("MANAGER", "ENDED", null, null, null)).extracting(LeaseDto.Lease::apartmentCode)
                .containsExactly("A1-103");
        assertThat(service.list("MANAGER", "TERMINATED", null, null, null)).extracting(LeaseDto.Lease::apartmentCode)
                .containsExactly("A1-104");
        assertThat(service.list("MANAGER", null, null, 30, null)).extracting(LeaseDto.Lease::apartmentCode)
                .containsExactly("A1-101");
        assertThat(service.list("MANAGER", null, "a1-102", null, null)).hasSize(1);
        assertThat(service.list("MANAGER", null, null, null, "le thi")).extracting(LeaseDto.Lease::apartmentCode)
                .containsExactly("A1-102");
        assertThat(service.list("MANAGER", null, null, null, "0903")).hasSize(1);
        assertStatus(() -> service.list("MANAGER", "XYZ", null, null, null), 400);
    }

    @Test
    void suaKiemChongThoiGianTruChinhNo() {
        Lease l = new Lease("A1-101", null, "B", null, today, today.plusMonths(6), 1L, 0L, null);
        when(leases.findById(l.getId())).thenReturn(Optional.of(l));
        when(apartments.findByCodeForUpdate("A1-101")).thenReturn(Optional.of(apt()));
        when(leases.existsActiveOverlap(eq("A1-101"), any(), any(), eq(l.getId()))).thenReturn(false);

        LeaseDto.Lease dto = service.update("MANAGER", l.getId(), body(today, today.plusMonths(12)));
        assertThat(dto.endDate()).isEqualTo(today.plusMonths(12));
        assertThat(dto.tenantName()).isEqualTo("Tran Van B");
    }

    @Test
    void khongSuaHopDongDaChamDut() {
        Lease l = new Lease("A1-101", null, "B", null, today, today.plusMonths(6), 1L, 0L, null);
        l.terminate(today, null);
        when(leases.findById(l.getId())).thenReturn(Optional.of(l));
        assertStatus(() -> service.update("MANAGER", l.getId(), body(today, today.plusMonths(12))), 409);
    }

    @Test
    void chamDutGhiNgayVaLyDo() {
        Lease l = new Lease("A1-101", null, "B", null, today.minusMonths(1), today.plusMonths(6), 1L, 0L, "Ghi chu cu");
        when(leases.findById(l.getId())).thenReturn(Optional.of(l));

        LeaseDto.Lease dto = service.terminate("MANAGER", l.getId(), new LeaseDto.Terminate(today, "Khach chuyen di"));
        assertThat(dto.status()).isEqualTo("TERMINATED");
        assertThat(dto.terminatedAt()).isEqualTo(today);
        assertThat(dto.note()).contains("Ghi chu cu").contains("Khach chuyen di");
        assertThat(dto.expiringSoon()).isFalse();

        assertStatus(() -> service.terminate("MANAGER", l.getId(), new LeaseDto.Terminate(today, null)), 409);
    }

    @Test
    void ngayChamDutTruocNgayBatDauLa400() {
        Lease l = new Lease("A1-101", null, "B", null, today, today.plusMonths(6), 1L, 0L, null);
        when(leases.findById(l.getId())).thenReturn(Optional.of(l));
        assertStatus(() -> service.terminate("MANAGER", l.getId(), new LeaseDto.Terminate(today.minusDays(1), null)), 400);
    }

    @Test
    void khongTimThayLa404() {
        UUID id = UUID.randomUUID();
        when(leases.findById(id)).thenReturn(Optional.empty());
        assertStatus(() -> service.get("MANAGER", id), 404);
    }
}
