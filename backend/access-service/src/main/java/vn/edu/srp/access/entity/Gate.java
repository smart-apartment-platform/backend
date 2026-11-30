package vn.edu.srp.access.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;
import vn.edu.srp.access.util.MaCong;

/**
 * Mot cong ra vao (V10): 0..1 bo cua + 0..n camera quet mat (GateCamera).
 *
 * <p>ma sinh tu ten luc tao (MaCong) va KHONG BAO GIO doi: day la gia tri ghi vao
 * access_event.gate, doi ma la cat dut nhat ky cu khoi cong.
 */
@Entity
@Table(name = "gate")
public class Gate {

    @Id private UUID id;
    @Column(nullable = false, length = 120) private String ten;
    @Column(nullable = false, length = 50, updatable = false) private String ma;
    @Column(name = "door_id") private UUID doorId;
    @Column(name = "tao_luc", nullable = false) private Instant taoLuc;
    @Column(name = "cap_nhat_luc", nullable = false) private Instant capNhatLuc;

    protected Gate() { }

    public Gate(String ten, String ma, UUID doorId, Instant now) {
        this.id = UUID.randomUUID();
        this.ten = ten;
        this.ma = ma;
        this.doorId = doorId;
        this.taoLuc = now;
        this.capNhatLuc = now;
    }

    public void capNhat(String ten, UUID doorId, Instant now) {
        this.ten = ten;
        this.doorId = doorId;
        this.capNhatLuc = now;
    }

    public UUID getId() { return id; }
    public String getTen() { return ten; }
    public String getMa() { return ma; }
    public UUID getDoorId() { return doorId; }
    public Instant getTaoLuc() { return taoLuc; }
    public Instant getCapNhatLuc() { return capNhatLuc; }
}
