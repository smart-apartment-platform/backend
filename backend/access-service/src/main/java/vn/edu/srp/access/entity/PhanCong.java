package vn.edu.srp.access.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Mot bao ve truc mot ca o mot khu vuc trong mot ngay (bang access.phan_cong — V12). */
@Entity
@Table(name = "phan_cong")
public class PhanCong {
    @Id private UUID id;
    /** Ngay BAT DAU ca — ca dem 22:00 ngay 20 -> 06:00 ngay 21 thuoc ngay 20. */
    @Column(nullable = false) private LocalDate ngay;
    @Column(name = "ca_truc_id", nullable = false) private UUID caTrucId;
    @Column(name = "khu_vuc_id", nullable = false) private UUID khuVucId;
    @Column(name = "bao_ve_id", nullable = false) private UUID baoVeId;
    @Column(name = "bao_ve_ten", nullable = false) private String baoVeTen;
    @Column(name = "tao_luc", nullable = false) private Instant taoLuc;

    protected PhanCong() { }

    public PhanCong(LocalDate ngay, UUID caTrucId, UUID khuVucId, UUID baoVeId, String baoVeTen) {
        this.id = UUID.randomUUID();
        this.ngay = ngay;
        this.caTrucId = caTrucId;
        this.khuVucId = khuVucId;
        this.baoVeId = baoVeId;
        this.baoVeTen = baoVeTen;
        this.taoLuc = Instant.now();
    }

    public UUID getId() { return id; }
    public LocalDate getNgay() { return ngay; }
    public UUID getCaTrucId() { return caTrucId; }
    public UUID getKhuVucId() { return khuVucId; }
    public UUID getBaoVeId() { return baoVeId; }
    public String getBaoVeTen() { return baoVeTen; }
    public Instant getTaoLuc() { return taoLuc; }
}
