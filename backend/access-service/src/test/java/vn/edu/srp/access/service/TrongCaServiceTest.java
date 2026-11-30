package vn.edu.srp.access.service;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import vn.edu.srp.access.entity.CaTruc;
import vn.edu.srp.access.util.CaTrucClock;
import vn.edu.srp.access.repository.CaTrucRepository;
import vn.edu.srp.access.entity.PhanCong;
import vn.edu.srp.access.repository.PhanCongRepository;
import vn.edu.srp.access.dto.TuanTraDto;

class TrongCaServiceTest {

    PhanCongRepository phanCong = mock(PhanCongRepository.class);
    CaTrucRepository ca = mock(CaTrucRepository.class);
    static final UUID BAO_VE = UUID.randomUUID();
    static final LocalDate NGAY = LocalDate.of(2026, 10, 20);
    CaTruc sang = new CaTruc("Sang", LocalTime.of(6, 0), LocalTime.of(14, 0));
    CaTruc dem = new CaTruc("Dem", LocalTime.of(22, 0), LocalTime.of(6, 0));

    TrongCaService luc(int ngay, int gio, int phut, boolean batBuoc) {
        ZonedDateTime t = ZonedDateTime.of(2026, 10, ngay, gio, phut, 0, 0, CaTrucClock.VN);
        CaTrucClock clock = new CaTrucClock(Clock.fixed(t.toInstant(), CaTrucClock.VN), Duration.ofMinutes(15));
        when(ca.findAll()).thenReturn(List.of(sang, dem));
        return new TrongCaService(phanCong, ca, clock, batBuoc);
    }

    @Test
    void coPhanCongDangChayLaTrongCa() {
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE, NGAY.minusDays(1), NGAY.plusDays(1)))
                .thenReturn(List.of(new PhanCong(NGAY, sang.getId(), UUID.randomUUID(), BAO_VE, "A")));
        assertThat(luc(20, 10, 0, true).kiem(BAO_VE)).isEqualTo(new TuanTraDto.TrongCa(true, true));
    }

    @Test
    void caDemHomQuaVanTinhLuc3GioSang() {
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE, NGAY, NGAY.plusDays(2)))
                .thenReturn(List.of(new PhanCong(NGAY, dem.getId(), UUID.randomUUID(), BAO_VE, "A")));
        assertThat(luc(21, 3, 0, true).kiem(BAO_VE).dangTrongCa()).isTrue();
    }

    @Test
    void khongCoPhanCongNaoLaNgoaiCa() {
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE, NGAY.minusDays(1), NGAY.plusDays(1)))
                .thenReturn(List.of());
        assertThat(luc(20, 10, 0, true).kiem(BAO_VE)).isEqualTo(new TuanTraDto.TrongCa(false, true));
    }

    @Test
    void phanCongChuaToiGioLaNgoaiCa() {
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE, NGAY.minusDays(1), NGAY.plusDays(1)))
                .thenReturn(List.of(new PhanCong(NGAY, sang.getId(), UUID.randomUUID(), BAO_VE, "A")));
        assertThat(luc(20, 4, 0, true).kiem(BAO_VE).dangTrongCa()).isFalse();
    }

    @Test
    void caDaTatKhongDuocTinhLaTrongCa() {
        sang.sua("Sang", LocalTime.of(6, 0), LocalTime.of(14, 0), false);
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE, NGAY.minusDays(1), NGAY.plusDays(1)))
                .thenReturn(List.of(new PhanCong(NGAY, sang.getId(), UUID.randomUUID(), BAO_VE, "A")));

        assertThat(luc(20, 10, 0, true).kiem(BAO_VE).dangTrongCa()).isFalse();
    }

    @Test
    void coTatThiBatBuocFalse() {
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE, NGAY.minusDays(1), NGAY.plusDays(1)))
                .thenReturn(List.of());
        assertThat(luc(20, 10, 0, false).kiem(BAO_VE)).isEqualTo(new TuanTraDto.TrongCa(false, false));
    }
}
