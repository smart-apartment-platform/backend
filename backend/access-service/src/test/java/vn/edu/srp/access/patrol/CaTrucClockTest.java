package vn.edu.srp.access.patrol;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class CaTrucClockTest {

    private static final LocalDate NGAY = LocalDate.of(2026, 10, 20);
    private static final LocalTime SANG_BD = LocalTime.of(6, 0);
    private static final LocalTime SANG_KT = LocalTime.of(14, 0);
    private static final LocalTime DEM_BD = LocalTime.of(22, 0);
    private static final LocalTime DEM_KT = LocalTime.of(6, 0);

    private static CaTrucClock luc(int ngay, int gio, int phut) {
        ZonedDateTime t = ZonedDateTime.of(2026, 10, ngay, gio, phut, 0, 0, CaTrucClock.VN);
        return new CaTrucClock(Clock.fixed(t.toInstant(), CaTrucClock.VN), Duration.ofMinutes(15));
    }

    @Test
    void caDemKetThucVaoNgayHomSau() {
        CaTrucClock c = luc(20, 12, 0);
        assertThat(c.ketThuc(NGAY, DEM_BD, DEM_KT))
                .isEqualTo(ZonedDateTime.of(2026, 10, 21, 6, 0, 0, 0, CaTrucClock.VN));
    }

    @Test
    void giuaCaNgayLaTrongCa() {
        assertThat(luc(20, 10, 0).dangTrongCa(NGAY, SANG_BD, SANG_KT)).isTrue();
    }

    @Test
    void trongKhoangDuTruocVaSauCa() {
        assertThat(luc(20, 5, 45).dangTrongCa(NGAY, SANG_BD, SANG_KT)).isTrue();
        assertThat(luc(20, 14, 15).dangTrongCa(NGAY, SANG_BD, SANG_KT)).isTrue();
    }

    @Test
    void ngoaiKhoangDuLaNgoaiCa() {
        assertThat(luc(20, 5, 44).dangTrongCa(NGAY, SANG_BD, SANG_KT)).isFalse();
        assertThat(luc(20, 14, 16).dangTrongCa(NGAY, SANG_BD, SANG_KT)).isFalse();
    }

    @Test
    void sangSomHomSauVanThuocCaDemHomTruoc() {
        // 03:00 ngay 21 nam trong ca dem phan cong ngay 20.
        assertThat(luc(21, 3, 0).dangTrongCa(NGAY, DEM_BD, DEM_KT)).isTrue();
        // ...nhung khong thuoc ca dem phan cong ngay 21 (bat dau 22:00 ngay 21).
        assertThat(luc(21, 3, 0).dangTrongCa(NGAY.plusDays(1), DEM_BD, DEM_KT)).isFalse();
    }

    @Test
    void homNayTheoGioVietNamKhongTheoUtc() {
        // 01:30 ngay 21 gio VN = 18:30 ngay 20 UTC — homNay phai la 21.
        CaTrucClock c = luc(21, 1, 30);
        assertThat(c.homNay()).isEqualTo(LocalDate.of(2026, 10, 21));
        assertThat(c.bayGio().getHour()).isEqualTo(1);
    }

    @Test
    void caDemTinhCaToiNgayBatDau() {
        assertThat(luc(20, 23, 0).dangTrongCa(NGAY, DEM_BD, DEM_KT)).isTrue();
        assertThat(luc(20, 21, 44).dangTrongCa(NGAY, DEM_BD, DEM_KT)).isFalse();
        assertThat(luc(20, 21, 45).dangTrongCa(NGAY, DEM_BD, DEM_KT)).isTrue();
    }
}
