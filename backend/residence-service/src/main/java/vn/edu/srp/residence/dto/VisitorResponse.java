package vn.edu.srp.residence.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Mot luot khach tham, tra ve mang du ma (khong dau gach) de frontend dung QR ngay —
 * khong can goi them lan nua (spec muc 6.1).
 *
 * <p>Thu tu va ten truong PHAI giu nguyen: Task 7 dung kieu TypeScript khop dung thu tu nay.
 *
 * <p>Vi vay cac truong tieng Viet ben duoi (ma, hoTen, soDienThoai, bienSoXe, taoBoi,
 * hieuLucTu, hieuLucDen, trangThai, ghiChu) KHONG doi trong dot rename nay — doi ten se doi
 * ca key JSON tra ve Frontend, phai lam ca hai phia trong cung mot Stage sau.
 */
public record VisitorResponse(
        UUID id,
        String ma,
        String hoTen,
        String soDienThoai,
        String bienSoXe,
        String apartmentCode,
        String taoBoi,
        Instant hieuLucTu,
        Instant hieuLucDen,
        String trangThai,
        String ghiChu) {
}
