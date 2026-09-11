package vn.edu.srp.access;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Mot lan quet ra/vao cong (bang `access.access_event` — xem V2__visitor_access.sql). */
@Entity
@Table(name = "access_event")
public class AccessEvent {

    @Id
    private UUID id;

    /** NULL danh cho su kien cua cu dan (giai doan 2) — spec muc 3.2. */
    @Column(name = "visitor_ma")
    private String visitorMa;

    /** VAO | RA. */
    @Column(nullable = false)
    private String huong;

    /** CHO_PHEP | TU_CHOI. */
    @Column(name = "ket_qua", nullable = false)
    private String ketQua;

    /** Bat buoc khi ketQua = TU_CHOI — xem constraint access_tu_choi_phai_co_ly_do. */
    @Column(name = "ly_do")
    private String lyDo;

    @Column(name = "cong")
    private String cong;

    @Column(name = "bao_ve_id")
    private UUID baoVeId;

    @Column(name = "xay_ra_luc", nullable = false)
    private Instant xayRaLuc = Instant.now();

    protected AccessEvent() {
        // JPA
    }

    AccessEvent(String visitorMa, String huong, String ketQua, String lyDo, String cong, UUID baoVeId) {
        this.id = UUID.randomUUID();
        this.visitorMa = visitorMa;
        this.huong = huong;
        this.ketQua = ketQua;
        this.lyDo = lyDo;
        this.cong = cong;
        this.baoVeId = baoVeId;
    }

    public UUID getId() { return id; }
    public String getVisitorMa() { return visitorMa; }
    public String getHuong() { return huong; }
    public String getKetQua() { return ketQua; }
    public String getLyDo() { return lyDo; }
    public String getCong() { return cong; }
    public UUID getBaoVeId() { return baoVeId; }
    public Instant getXayRaLuc() { return xayRaLuc; }
}
