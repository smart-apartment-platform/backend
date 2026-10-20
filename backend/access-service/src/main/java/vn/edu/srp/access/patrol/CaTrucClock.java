package vn.edu.srp.access.patrol;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * Moc thoi gian cua mot ca theo gio Viet Nam. Thuan (nhan Clock) de test khong phu thuoc
 * gio may. "Dang trong ca" = [bat dau - du, ket thuc + du]: khoang du de ban giao ca.
 */
public final class CaTrucClock {

    public static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

    private final Clock clock;
    private final Duration du;

    public CaTrucClock(Clock clock, Duration du) {
        this.clock = clock;
        this.du = du;
    }

    public ZonedDateTime batDau(LocalDate ngay, LocalTime gioBatDau) {
        return ngay.atTime(gioBatDau).atZone(VN);
    }

    /** Ca qua dem (ket thuc truoc bat dau) ket thuc vao ngay hom sau. */
    public ZonedDateTime ketThuc(LocalDate ngay, LocalTime gioBatDau, LocalTime gioKetThuc) {
        LocalDate ngayKetThuc = gioKetThuc.isBefore(gioBatDau) ? ngay.plusDays(1) : ngay;
        return ngayKetThuc.atTime(gioKetThuc).atZone(VN);
    }

    public boolean dangTrongCa(LocalDate ngay, LocalTime gioBatDau, LocalTime gioKetThuc) {
        ZonedDateTime now = ZonedDateTime.now(clock.withZone(VN));
        ZonedDateTime tu = batDau(ngay, gioBatDau).minus(du);
        ZonedDateTime den = ketThuc(ngay, gioBatDau, gioKetThuc).plus(du);
        return !now.isBefore(tu) && !now.isAfter(den);
    }
}
