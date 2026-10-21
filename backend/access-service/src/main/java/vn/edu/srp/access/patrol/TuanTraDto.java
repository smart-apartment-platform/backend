package vn.edu.srp.access.patrol;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Record cua API bao ve (/security/patrol/me) va bao cao (/security/patrol/reports). */
public final class TuanTraDto {
    private TuanTraDto() { }

    /** Mot diem trong checklist; trangThai null = chua kiem tra trong phan cong nay. */
    public record DiemChecklist(UUID diemId, String ten, String huongDan, int thuTu, boolean dangDung,
                                String trangThai, String ghiChu, String anhUrl, Instant kiemTraLuc) { }

    /** phanCong null = khong co ca nao dang truc hoac sap toi trong 7 ngay. */
    public record CaHienTai(PatrolDto.PhanCongResponse phanCong, boolean dangTrongCa,
                            OffsetDateTime batDau, OffsetDateTime ketThuc,
                            int tongDiem, int daKiemTra, List<DiemChecklist> diem,
                            boolean daBanGiao) { }

    public record DanhDauRequest(@NotNull @Pattern(regexp = "OK|VAN_DE") String trangThai,
                                 @Size(max = 1000) String ghiChu,
                                 @Size(max = 300) String anhUrl) { }

    public record DongBaoCao(UUID phanCongId, LocalDate ngay, String caTruc, String khuVuc, String baoVe,
                             String diem, String trangThai, String ghiChu, String anhUrl, Instant kiemTraLuc) { }

    public record TongHop(UUID phanCongId, LocalDate ngay, String caTruc, String khuVuc, String baoVe,
                          int tongDiem, int daKiemTra, int ok, int vanDe, int chuaKiemTra) { }

    public record BaoCao(LocalDate from, LocalDate to, List<TongHop> tongHop, List<DongBaoCao> chiTiet) { }

    /** Q5: batBuoc = patrol.enforce-shift; khoa ghi khi batBuoc && !dangTrongCa. */
    public record TrongCa(boolean dangTrongCa, boolean batBuoc) { }
}
