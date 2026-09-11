package vn.edu.srp.residence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Mot luot khach tham (bang `residence.visitor` — xem V11__visitor.sql). */
@Entity
@Table(name = "visitor")
public class Visitor {

    @Id
    private UUID id;

    /** Chuoi trong QR, 12 ky tu — xem VisitorService.sinhMa(). */
    @Column(nullable = false, unique = true)
    private String ma;

    @Column(name = "ho_ten", nullable = false)
    private String hoTen;

    @Column(name = "so_dien_thoai")
    private String soDienThoai;

    @Column(name = "bien_so_xe")
    private String bienSoXe;

    @Column(name = "apartment_code", nullable = false)
    private String apartmentCode;

    // Khong dat khoa ngoai toi resident: luot khach la ban ghi lich su, xoa cu dan
    // khong duoc xoa theo dau vet ai da moi ai vao toa nha (spec muc 3.1).
    @Column(name = "nguoi_moi_id")
    private UUID nguoiMoiId;

    /** CU_DAN | BAO_VE. */
    @Column(name = "tao_boi", nullable = false)
    private String taoBoi;

    @Column(name = "hieu_luc_tu", nullable = false)
    private Instant hieuLucTu;

    @Column(name = "hieu_luc_den", nullable = false)
    private Instant hieuLucDen;

    /**
     * CHI hai gia tri: HIEU_LUC | DA_HUY. HET_HAN suy ra tu hieu_luc_den luc doc, khong
     * luu cot — va "da dung" thuoc ve access-service, khong thuoc bang nay (spec muc 2).
     */
    @Column(name = "trang_thai", nullable = false)
    private String trangThai;

    @Column(name = "ghi_chu")
    private String ghiChu;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected Visitor() {
        // JPA
    }

    Visitor(String ma, String hoTen, String soDienThoai, String bienSoXe, String apartmentCode,
            UUID nguoiMoiId, String taoBoi, Instant hieuLucTu, Instant hieuLucDen, String ghiChu) {
        this.id = UUID.randomUUID();
        this.ma = ma;
        this.hoTen = hoTen;
        this.soDienThoai = soDienThoai;
        this.bienSoXe = bienSoXe;
        this.apartmentCode = apartmentCode;
        this.nguoiMoiId = nguoiMoiId;
        this.taoBoi = taoBoi;
        this.hieuLucTu = hieuLucTu;
        this.hieuLucDen = hieuLucDen;
        this.trangThai = "HIEU_LUC";
        this.ghiChu = ghiChu;
    }

    public UUID getId() { return id; }
    public String getMa() { return ma; }
    public String getHoTen() { return hoTen; }
    public String getSoDienThoai() { return soDienThoai; }
    public String getBienSoXe() { return bienSoXe; }
    public String getApartmentCode() { return apartmentCode; }
    public UUID getNguoiMoiId() { return nguoiMoiId; }
    public String getTaoBoi() { return taoBoi; }
    public Instant getHieuLucTu() { return hieuLucTu; }
    public Instant getHieuLucDen() { return hieuLucDen; }
    public String getTrangThai() { return trangThai; }
    public String getGhiChu() { return ghiChu; }
    public Instant getCreatedAt() { return createdAt; }

    // Khong co setter cho `id`, `ma` (ngoai doiMa) hay cac truong con lai: mot luot khach
    // la ban ghi lich su, sua tay cac truong nghiep vu se lam sai lich su thuc te.

    void setTrangThai(String trangThai) { this.trangThai = trangThai; }

    /** Sinh lai ma khi dung UNIQUE(ma) — xem VisitorService.luuVoiMaDuyNhat. */
    void doiMa(String maMoi) { this.ma = maMoi; }
}
