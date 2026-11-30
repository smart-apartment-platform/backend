package vn.edu.srp.access.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Mot khu vuc tuan tra (bang access.khu_vuc — V12). */
@Entity
@Table(name = "khu_vuc")
public class KhuVuc {
    @Id private UUID id;
    @Column(nullable = false) private String ten;
    @Column(name = "mo_ta") private String moTa;
    @Column(name = "dang_dung", nullable = false) private boolean dangDung;
    @Column(name = "tao_luc", nullable = false) private Instant taoLuc;

    protected KhuVuc() { }

    public KhuVuc(String ten, String moTa) {
        this.id = UUID.randomUUID();
        this.ten = ten;
        this.moTa = moTa;
        this.dangDung = true;
        this.taoLuc = Instant.now();
    }

    public void sua(String ten, String moTa, boolean dangDung) {
        this.ten = ten;
        this.moTa = moTa;
        this.dangDung = dangDung;
    }

    public UUID getId() { return id; }
    public String getTen() { return ten; }
    public String getMoTa() { return moTa; }
    public boolean isDangDung() { return dangDung; }
    public Instant getTaoLuc() { return taoLuc; }
}
