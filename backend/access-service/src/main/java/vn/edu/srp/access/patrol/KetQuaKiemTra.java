package vn.edu.srp.access.patrol;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Ket qua bao ve kiem tra mot diem trong mot phan cong (bang access.ket_qua_kiem_tra — V13). */
@Entity
@Table(name = "ket_qua_kiem_tra")
public class KetQuaKiemTra {

    public static final String OK = "OK";
    public static final String VAN_DE = "VAN_DE";
    /** Chi dung trong bao cao cho diem chua co dong nao — khong bao gio luu DB. */
    public static final String CHUA_KIEM_TRA = "CHUA_KIEM_TRA";

    @Id private UUID id;
    @Column(name = "phan_cong_id", nullable = false) private UUID phanCongId;
    @Column(name = "diem_kiem_tra_id", nullable = false) private UUID diemKiemTraId;
    @Column(name = "trang_thai", nullable = false) private String trangThai;
    @Column(name = "ghi_chu") private String ghiChu;
    @Column(name = "anh_url") private String anhUrl;
    @Column(name = "kiem_tra_luc", nullable = false) private Instant kiemTraLuc;

    protected KetQuaKiemTra() { }

    public KetQuaKiemTra(UUID phanCongId, UUID diemKiemTraId, String trangThai, String ghiChu, String anhUrl) {
        this.id = UUID.randomUUID();
        this.phanCongId = phanCongId;
        this.diemKiemTraId = diemKiemTraId;
        capNhat(trangThai, ghiChu, anhUrl);
    }

    public void capNhat(String trangThai, String ghiChu, String anhUrl) {
        this.trangThai = trangThai;
        this.ghiChu = ghiChu;
        this.anhUrl = anhUrl;
        this.kiemTraLuc = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getPhanCongId() { return phanCongId; }
    public UUID getDiemKiemTraId() { return diemKiemTraId; }
    public String getTrangThai() { return trangThai; }
    public String getGhiChu() { return ghiChu; }
    public String getAnhUrl() { return anhUrl; }
    public Instant getKiemTraLuc() { return kiemTraLuc; }
}
