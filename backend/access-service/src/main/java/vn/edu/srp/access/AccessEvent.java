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
    private String visitorCode;

    /** VAO | RA. */
    @Column(name = "huong", nullable = false)
    private String direction;

    /** CHO_PHEP | TU_CHOI. */
    @Column(name = "ket_qua", nullable = false)
    private String result;

    /** Bat buoc khi result = TU_CHOI — xem constraint access_tu_choi_phai_co_ly_do. */
    @Column(name = "ly_do")
    private String reason;

    @Column(name = "cong")
    private String gate;

    @Column(name = "bao_ve_id")
    private UUID guardId;

    @Column(name = "xay_ra_luc", nullable = false)
    private Instant occurredAt = Instant.now();

    protected AccessEvent() {
        // JPA
    }

    AccessEvent(String visitorCode, String direction, String result, String reason, String gate, UUID guardId) {
        this.id = UUID.randomUUID();
        this.visitorCode = visitorCode;
        this.direction = direction;
        this.result = result;
        this.reason = reason;
        this.gate = gate;
        this.guardId = guardId;
    }

    /** Ban ghi CHO_PHEP — dung sau khi ScanService da kiem het thu tu spec muc 4.3. */
    public static AccessEvent allow(String visitorCode, String direction, String gate, UUID guardId) {
        return new AccessEvent(visitorCode, direction, "CHO_PHEP", null, gate, guardId);
    }

    /** Ban ghi TU_CHOI kem ly do — moi lan tu choi deu phai ghi, day la tin hieu an ninh. */
    public static AccessEvent refuse(String visitorCode, String direction, String gate, UUID guardId, String reason) {
        return new AccessEvent(visitorCode, direction, "TU_CHOI", reason, gate, guardId);
    }

    public UUID getId() { return id; }
    public String getVisitorCode() { return visitorCode; }
    public String getDirection() { return direction; }
    public String getResult() { return result; }
    public String getReason() { return reason; }
    public String getGate() { return gate; }
    public UUID getGuardId() { return guardId; }
    public Instant getOccurredAt() { return occurredAt; }
}
