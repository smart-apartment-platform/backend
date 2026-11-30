package vn.edu.srp.residence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "maintenance_schedule")
public class MaintenanceSchedule {
    @Id private UUID id;
    @Column(nullable = false) private String loai;
    @Column(name = "tieu_de", nullable = false) private String tieuDe;
    @Column(name = "noi_dung") private String noiDung;
    @Column(name = "bat_dau", nullable = false) private Instant batDau;
    @Column(name = "ket_thuc", nullable = false) private Instant ketThuc;
    @Column(name = "pham_vi", nullable = false) private String phamVi;
    private String toa;
    @Column(name = "apartment_code") private String apartmentCode;
    @Column(name = "tao_boi", nullable = false) private UUID taoBoi;
    @Column(name = "tao_luc", nullable = false) private Instant taoLuc = Instant.now();
    @Column(name = "huy_luc") private Instant huyLuc;

    protected MaintenanceSchedule() {}

    public MaintenanceSchedule(String loai, String tieuDe, String noiDung, Instant batDau, Instant ketThuc,
                               String phamVi, String toa, String apartmentCode, UUID taoBoi) {
        this.id = UUID.randomUUID(); this.loai = loai; this.tieuDe = tieuDe; this.noiDung = noiDung;
        this.batDau = batDau; this.ketThuc = ketThuc; this.phamVi = phamVi; this.toa = toa;
        this.apartmentCode = apartmentCode; this.taoBoi = taoBoi;
    }

    public UUID getId() { return id; }
    public String getLoai() { return loai; }
    public String getTieuDe() { return tieuDe; }
    public String getNoiDung() { return noiDung; }
    public Instant getBatDau() { return batDau; }
    public Instant getKetThuc() { return ketThuc; }
    public String getPhamVi() { return phamVi; }
    public String getToa() { return toa; }
    public String getApartmentCode() { return apartmentCode; }
    public UUID getTaoBoi() { return taoBoi; }
    public Instant getTaoLuc() { return taoLuc; }
    public Instant getHuyLuc() { return huyLuc; }
    public void huy() { this.huyLuc = Instant.now(); }
}
