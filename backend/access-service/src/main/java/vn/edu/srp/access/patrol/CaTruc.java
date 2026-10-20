package vn.edu.srp.access.patrol;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalTime;
import java.util.UUID;

/** Dinh nghia mot ca truc co dinh (bang access.ca_truc — V12). */
@Entity
@Table(name = "ca_truc")
public class CaTruc {
    @Id private UUID id;
    @Column(nullable = false) private String ten;
    @Column(name = "gio_bat_dau", nullable = false) private LocalTime gioBatDau;
    @Column(name = "gio_ket_thuc", nullable = false) private LocalTime gioKetThuc;
    @Column(name = "dang_dung", nullable = false) private boolean dangDung;

    protected CaTruc() { }

    public CaTruc(String ten, LocalTime gioBatDau, LocalTime gioKetThuc) {
        this.id = UUID.randomUUID();
        this.ten = ten;
        this.gioBatDau = gioBatDau;
        this.gioKetThuc = gioKetThuc;
        this.dangDung = true;
    }

    public void sua(String ten, LocalTime bd, LocalTime kt, boolean dangDung) {
        this.ten = ten;
        this.gioBatDau = bd;
        this.gioKetThuc = kt;
        this.dangDung = dangDung;
    }

    /** Ket thuc truoc gio bat dau = ca keo sang ngay hom sau. */
    public boolean quaDem() { return gioKetThuc.isBefore(gioBatDau); }

    public UUID getId() { return id; }
    public String getTen() { return ten; }
    public LocalTime getGioBatDau() { return gioBatDau; }
    public LocalTime getGioKetThuc() { return gioKetThuc; }
    public boolean isDangDung() { return dangDung; }
}
