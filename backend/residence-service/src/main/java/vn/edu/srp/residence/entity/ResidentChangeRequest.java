package vn.edu.srp.residence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** De nghi doi thong tin ho so cua cu dan (V37__resident_change_request.sql). */
@Entity
@Table(name = "resident_change_request")
public class ResidentChangeRequest {
    @Id private UUID id;
    @Column(name = "resident_id", nullable = false) private UUID residentId;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(name = "apartment_code") private String apartmentCode;
    @JdbcTypeCode(SqlTypes.JSON) @Column(nullable = false) private Map<String, String> changes;
    @JdbcTypeCode(SqlTypes.JSON) @Column(name = "old_values", nullable = false) private Map<String, String> oldValues;
    @Column(columnDefinition = "TEXT") private String reason;
    @Column(nullable = false) private String status = "PENDING";
    @Column(name = "reviewer_id") private UUID reviewerId;
    @Column(name = "review_note", columnDefinition = "TEXT") private String reviewNote;
    @Column(name = "created_at", nullable = false) private Instant createdAt = Instant.now();
    @Column(name = "reviewed_at") private Instant reviewedAt;

    protected ResidentChangeRequest() {}

    public ResidentChangeRequest(UUID residentId, UUID userId, String apartmentCode,
                                 Map<String, String> changes, Map<String, String> oldValues, String reason) {
        this.id = UUID.randomUUID(); this.residentId = residentId; this.userId = userId;
        this.apartmentCode = apartmentCode; this.changes = new LinkedHashMap<>(changes);
        this.oldValues = new LinkedHashMap<>(oldValues); this.reason = reason;
    }

    public void review(String status, UUID reviewerId, String note) {
        this.status = status; this.reviewerId = reviewerId; this.reviewNote = note; this.reviewedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getResidentId() { return residentId; }
    public UUID getUserId() { return userId; }
    public String getApartmentCode() { return apartmentCode; }
    public Map<String, String> getChanges() { return changes; }
    public Map<String, String> getOldValues() { return oldValues; }
    public String getReason() { return reason; }
    public String getStatus() { return status; }
    public UUID getReviewerId() { return reviewerId; }
    public String getReviewNote() { return reviewNote; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getReviewedAt() { return reviewedAt; }
}
