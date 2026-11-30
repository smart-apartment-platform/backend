package vn.edu.srp.residence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "resident_service_request_history")
public class ServiceRequestHistory {
    @Id private UUID id;
    @Column(name = "request_id", nullable = false) private UUID requestId;
    @Column(nullable = false) private String status;
    private String note;
    @Column(name = "actor_user_id") private UUID actorUserId;
    @Column(name = "actor_role") private String actorRole;
    @Column(name = "created_at", nullable = false) private Instant createdAt = Instant.now();

    protected ServiceRequestHistory() {}

    public ServiceRequestHistory(UUID requestId, String status, String note, UUID actorUserId, String actorRole) {
        this.id = UUID.randomUUID(); this.requestId = requestId; this.status = status; this.note = note;
        this.actorUserId = actorUserId; this.actorRole = actorRole;
    }

    public UUID getId() { return id; }
    public UUID getRequestId() { return requestId; }
    public String getStatus() { return status; }
    public String getNote() { return note; }
    public UUID getActorUserId() { return actorUserId; }
    public String getActorRole() { return actorRole; }
    public Instant getCreatedAt() { return createdAt; }
}
