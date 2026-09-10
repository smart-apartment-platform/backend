package vn.edu.srp.residence;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

/** Su kien identity khong xu ly duoc — giu lai de doi soat thay vi vut im lang. */
@Entity
@Table(name = "identity_event_dlq")
public class IdentityEventDlq {

    @Id private UUID id;
    @JdbcTypeCode(SqlTypes.JSON) @Column(nullable = false) private String payload;
    @Column(name = "reason", nullable = false) private String lyDo;
    @Column(name = "received_at", nullable = false) private Instant receivedAt = Instant.now();

    protected IdentityEventDlq() { }

    public IdentityEventDlq(String payload, String lyDo) {
        this.id = UUID.randomUUID();
        this.payload = payload;
        this.lyDo = lyDo;
    }

    public UUID getId() { return id; }
    public String getPayload() { return payload; }
    public String getLyDo() { return lyDo; }
    public Instant getReceivedAt() { return receivedAt; }
}
