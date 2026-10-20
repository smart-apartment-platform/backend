package vn.edu.srp.access.patrol;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

/** Mot diem bao ve phai kiem tra trong khu vuc (bang access.diem_kiem_tra — V12). */
@Entity
@Table(name = "diem_kiem_tra")
public class DiemKiemTra {
    @Id private UUID id;
    @Column(name = "khu_vuc_id", nullable = false) private UUID khuVucId;
    @Column(nullable = false) private String ten;
    @Column(name = "huong_dan") private String huongDan;
    @Column(name = "thu_tu", nullable = false) private int thuTu;
    @Column(name = "dang_dung", nullable = false) private boolean dangDung;

    protected DiemKiemTra() { }

    public DiemKiemTra(UUID khuVucId, String ten, String huongDan, int thuTu) {
        this.id = UUID.randomUUID();
        this.khuVucId = khuVucId;
        this.ten = ten;
        this.huongDan = huongDan;
        this.thuTu = thuTu;
        this.dangDung = true;
    }

    public void sua(String ten, String huongDan, int thuTu, boolean dangDung) {
        this.ten = ten;
        this.huongDan = huongDan;
        this.thuTu = thuTu;
        this.dangDung = dangDung;
    }

    public UUID getId() { return id; }
    public UUID getKhuVucId() { return khuVucId; }
    public String getTen() { return ten; }
    public String getHuongDan() { return huongDan; }
    public int getThuTu() { return thuTu; }
    public boolean isDangDung() { return dangDung; }
}
