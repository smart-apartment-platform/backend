package vn.edu.srp.access;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Ban sao cuc bo cua mot luot khach, dung tu Kafka `visitor.events` (spec muc 3.2, 5).
 * Cong doi chieu tren bang nay, KHONG goi sang residence-service (spec muc 2.2).
 */
@Entity
@Table(name = "visitor_read")
public class VisitorRead {

    @Id
    private String ma;

    @Column(name = "ho_ten", nullable = false)
    private String hoTen;

    @Column(name = "apartment_code", nullable = false)
    private String apartmentCode;

    @Column(name = "bien_so_xe")
    private String bienSoXe;

    @Column(name = "hieu_luc_tu", nullable = false)
    private Instant hieuLucTu;

    @Column(name = "hieu_luc_den", nullable = false)
    private Instant hieuLucDen;

    /** Dat true khi nhan duoc `visitor.cancelled` (Task 3). */
    @Column(name = "da_huy", nullable = false)
    private boolean daHuy = false;

    protected VisitorRead() {
        // JPA
    }

    VisitorRead(String ma, String hoTen, String apartmentCode, String bienSoXe,
                Instant hieuLucTu, Instant hieuLucDen) {
        this.ma = ma;
        this.hoTen = hoTen;
        this.apartmentCode = apartmentCode;
        this.bienSoXe = bienSoXe;
        this.hieuLucTu = hieuLucTu;
        this.hieuLucDen = hieuLucDen;
    }

    public String getMa() { return ma; }
    public String getHoTen() { return hoTen; }
    public String getApartmentCode() { return apartmentCode; }
    public String getBienSoXe() { return bienSoXe; }
    public Instant getHieuLucTu() { return hieuLucTu; }
    public Instant getHieuLucDen() { return hieuLucDen; }
    public boolean isDaHuy() { return daHuy; }

    void danhDauDaHuy() { this.daHuy = true; }

    // Cap nhat cho lan `visitor.invited` thu hai tro di (Kafka giao it nhat mot lan, Task 3).
    // KHONG dong cham den daHuy: neu message invited nay la ban giao lai cua ban tin da xu ly
    // truoc do (dung noi dung), va giua chung da nhan duoc visitor.cancelled, thi ghi de daHuy
    // ve false se hoi sinh mot luot tham da bi huy — sai voi hanh vi bat buoc so 3.
    void apply(String hoTen, String apartmentCode, String bienSoXe, Instant hieuLucTu, Instant hieuLucDen) {
        this.hoTen = hoTen;
        this.apartmentCode = apartmentCode;
        this.bienSoXe = bienSoXe;
        this.hieuLucTu = hieuLucTu;
        this.hieuLucDen = hieuLucDen;
    }
}
