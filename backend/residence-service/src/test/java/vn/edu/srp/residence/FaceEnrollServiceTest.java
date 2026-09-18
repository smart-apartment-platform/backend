package vn.edu.srp.residence;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import vn.edu.srp.residence.dto.FaceEnrollResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FaceEnrollServiceTest {

    @Mock ResidentRepository residents;
    @InjectMocks FaceEnrollService service;

    private static Resident cuDan() {
        return new Resident("Nguyen Van A", "A1", "A1-101", "0901111111",
                "a@srp.local", "999900000001", "MALE", "ACTIVE",
                LocalDate.of(2024, 1, 1), null);
    }

    @Test
    void tai_khoan_chua_co_ho_so_cu_dan_thi_404() {
        UUID userId = UUID.randomUUID();
        when(residents.findByUserId(userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.dem(userId))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Chua co ho so cu dan");
    }

    @Test
    void dem_tra_ve_dung_hai_co_tren_ho_so() {
        UUID userId = UUID.randomUUID();
        Resident r = cuDan();
        r.setFaceEnrolled(4, java.time.Instant.parse("2026-09-18T03:00:00Z"));
        when(residents.findByUserId(userId)).thenReturn(Optional.of(r));

        FaceEnrollResult kq = service.dem(userId);

        assertThat(kq.enrolled()).isEqualTo(4);
        assertThat(kq.enrolledAt()).isEqualTo(java.time.Instant.parse("2026-09-18T03:00:00Z"));
    }
}
