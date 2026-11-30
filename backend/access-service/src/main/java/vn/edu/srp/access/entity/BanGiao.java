package vn.edu.srp.access.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Bien ban ban giao ca (bang access.ban_giao — V14). noiDung la JSON chup lai luc giao. */
@Entity
@Table(name = "ban_giao")
public class BanGiao {
    @Id private UUID id;
    @Column(name = "phan_cong_giao_id", nullable = false) private UUID phanCongGiaoId;
    @Column(name = "khu_vuc_id", nullable = false) private UUID khuVucId;
    @Column(name = "nhan_ngay") private LocalDate nhanNgay;
    @Column(name = "nhan_ca_truc_id") private UUID nhanCaTrucId;
    @Column(name = "ghi_chu") private String ghiChu;
    @Column(name = "noi_dung", nullable = false, columnDefinition = "TEXT") private String noiDung;
    @Column(name = "giao_luc", nullable = false) private Instant giaoLuc;
    @Column(name = "phan_cong_nhan_id") private UUID phanCongNhanId;
    @Column(name = "nguoi_nhan_ten") private String nguoiNhanTen;
    @Column(name = "nhan_luc") private Instant nhanLuc;

    protected BanGiao() { }

    public BanGiao(UUID phanCongGiaoId, UUID khuVucId, LocalDate nhanNgay, UUID nhanCaTrucId,
                   String ghiChu, String noiDung) {
        this.id = UUID.randomUUID();
        this.phanCongGiaoId = phanCongGiaoId;
        this.khuVucId = khuVucId;
        this.nhanNgay = nhanNgay;
        this.nhanCaTrucId = nhanCaTrucId;
        this.ghiChu = ghiChu;
        this.noiDung = noiDung;
        this.giaoLuc = Instant.now();
    }

    public void nhan(UUID phanCongNhanId, String nguoiNhanTen) {
        this.phanCongNhanId = phanCongNhanId;
        this.nguoiNhanTen = nguoiNhanTen;
        this.nhanLuc = Instant.now();
    }

    /** Gan o nhan khi ca ke tiep duoc xep sau luc giao (chi dung khi o nhan con null). */
    public void ganONhan(LocalDate nhanNgay, UUID nhanCaTrucId) {
        this.nhanNgay = nhanNgay;
        this.nhanCaTrucId = nhanCaTrucId;
    }

    public boolean daNhan() { return phanCongNhanId != null; }

    public UUID getId() { return id; }
    public UUID getPhanCongGiaoId() { return phanCongGiaoId; }
    public UUID getKhuVucId() { return khuVucId; }
    public LocalDate getNhanNgay() { return nhanNgay; }
    public UUID getNhanCaTrucId() { return nhanCaTrucId; }
    public String getGhiChu() { return ghiChu; }
    public String getNoiDung() { return noiDung; }
    public Instant getGiaoLuc() { return giaoLuc; }
    public UUID getPhanCongNhanId() { return phanCongNhanId; }
    public String getNguoiNhanTen() { return nguoiNhanTen; }
    public Instant getNhanLuc() { return nhanLuc; }
}
