package vn.edu.srp.access.patrol;

import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Record cua API ban giao ca (spec Q4). NoiDung la phan duoc chup lai luc giao (luu JSON). */
public final class BanGiaoDto {
    private BanGiaoDto() { }

    public record VanDe(String diem, String ghiChu, String anhUrl) { }

    public record SuCo(UUID id, String tieuDe, String mucDo, String viTri, String trangThai) { }

    public record NoiDung(int tongDiem, int daKiemTra, List<VanDe> vanDe, List<SuCo> suCoMo) {
        public NoiDung {
            if (vanDe == null) vanDe = List.of();
            if (suCoMo == null) suCoMo = List.of();
        }
    }

    public record GiaoRequest(@Size(max = 1000) String ghiChu) { }

    /** nhanNgay/nhanCaTruc null = khong co ca sau cung khu vuc; nguoiNhan null = chua nhan. */
    public record BanGiaoView(UUID id, UUID phanCongGiaoId, LocalDate ngay, String caTruc, String khuVuc,
                              String nguoiGiao, String ghiChu, Instant giaoLuc,
                              LocalDate nhanNgay, String nhanCaTruc, String nguoiNhan, Instant nhanLuc,
                              NoiDung noiDung, boolean coTheNhan) { }

    public record CuaToi(List<BanGiaoView> daGiao, List<BanGiaoView> choNhan) { }
}
