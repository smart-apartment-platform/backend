package vn.edu.srp.residence.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.edu.srp.residence.dto.TemporaryResidenceReadinessResponse;
import vn.edu.srp.residence.entity.Household;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.repository.ApartmentRepository;
import vn.edu.srp.residence.repository.HouseholdRepository;
import vn.edu.srp.residence.repository.ResidentRepository;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * Kiem thu khoi "Kiem tra ho so dang ky tam tru": co trong so ho APPROVED (vd chu ho tu them
 * qua cong cu dan) KHONG dong nghia da ghi nhan tam tru — chi ho so da xac thuc CCCD va du
 * thong tin moi duoc tinh la da dang ky.
 */
@ExtendWith(MockitoExtension.class)
class TemporaryResidenceServiceTest {

    @Mock ResidentRepository residents;
    @Mock HouseholdRepository households;
    @Mock ApartmentRepository apartments;
    @InjectMocks TemporaryResidenceService service;

    private static Resident thanhVienChuaXacThuc() {
        // Giong "Bui Manh Hieu" tren demo: chu ho them vao so ho, chua xac thuc CCCD, thieu quoc tich/que quan.
        Resident r = new Resident("Bui Manh Hieu", "A1", "A1-502", "0901111111", null,
                "001234567890", "MALE", "ACTIVE", LocalDate.of(2026, 11, 30), null);
        r.setDateOfBirth(LocalDate.of(1960, 1, 1));
        r.setVerificationStatus("NOT_VERIFIED");
        return r;
    }

    private static Resident hoSoDayDu() {
        Resident r = thanhVienChuaXacThuc();
        r.setNationality("Viet Nam");
        r.setHometown("Ha Noi");
        r.setAddress("1 Tran Hung Dao");
        r.setIssueDate(LocalDate.of(2021, 1, 1));
        r.setExpiryDate(LocalDate.of(2035, 1, 1));
        r.setVerificationStatus("VERIFIED");
        return r;
    }

    private TemporaryResidenceReadinessResponse readinessOf(Resident r) {
        when(residents.findAll()).thenReturn(List.of(r));
        when(households.findByResidentIdAndStatus(any(), eq("APPROVED")))
                .thenReturn(List.of(new Household("A1-502", LocalDate.of(2026, 11, 30), "APPROVED")));
        return service.readiness("MANAGER").get(0);
    }

    @Test
    void thanhVienSoHoChuaXacThucKhongTinhLaDaDangKyTamTru() {
        TemporaryResidenceReadinessResponse r = readinessOf(thanhVienChuaXacThuc());

        assertThat(r.profileComplete()).isFalse();
        assertThat(r.registered()).isFalse();
        assertThat(r.missingFields()).contains("Xác thực CCCD", "Quốc tịch", "Quê quán");
    }

    @Test
    void hoSoDuDieuKienVaCoTrongSoHoThiDaDangKy() {
        TemporaryResidenceReadinessResponse r = readinessOf(hoSoDayDu());

        assertThat(r.profileComplete()).isTrue();
        assertThat(r.registered()).isTrue();
    }
}
