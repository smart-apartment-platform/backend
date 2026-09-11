package vn.edu.srp.residence.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/**
 * apartmentCode CHI duoc dung khi nguoi goi la SECURITY/MANAGER. RESIDENT gui gi len day
 * cung bi VisitorService bo qua — ma can tra tu ho so cu dan theo X-User-Id, khong phai
 * tu than request (xem VisitorService.dangKy va spec muc 6.1).
 *
 * <p>Cac truong tieng Viet ben duoi (hoTen, soDienThoai, bienSoXe, hieuLucTu, hieuLucDen,
 * ghiChu) la ten JSON body ma Frontend gui len (Task 7) — KHONG doi o day, phai doi ca hai
 * phia trong cung mot Stage sau, giong VisitorEvent.Summary.
 */
public record CreateVisitorRequest(
        @NotBlank @Size(max = 100) String hoTen,
        @Size(max = 20) String soDienThoai,
        @Size(max = 20) String bienSoXe,
        @Size(max = 20) String apartmentCode,
        @NotNull Instant hieuLucTu,
        @NotNull Instant hieuLucDen,
        @Size(max = 500) String ghiChu) {
}
