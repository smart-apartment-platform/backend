package vn.edu.srp.access;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "access_event")
public class AccessEvent {
    @Id private UUID id;
    @Column(name = "subject_type", nullable = false) private String subjectType;
    @Column(name = "subject_name", nullable = false) private String subjectName;
    @Column(nullable = false) private String identifier;
    @Column(name = "apartment_code") private String apartmentCode;
    @Column(name = "access_method", nullable = false) private String accessMethod;
    @Column(nullable = false) private String direction;
    @Column(nullable = false) private String decision;
    @Column(columnDefinition = "TEXT") private String note;
    @Column(name = "operator_id") private UUID operatorId;
    @Column(name = "occurred_at", nullable = false) private Instant occurredAt;

    protected AccessEvent() { }

    public AccessEvent(String subjectType, String subjectName, String identifier, String apartmentCode,
                       String accessMethod, String direction, String decision, String note, UUID operatorId) {
        this.id = UUID.randomUUID();
        this.subjectType = subjectType;
        this.subjectName = subjectName;
        this.identifier = identifier;
        this.apartmentCode = apartmentCode;
        this.accessMethod = accessMethod;
        this.direction = direction;
        this.decision = decision;
        this.note = note;
        this.operatorId = operatorId;
        this.occurredAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getSubjectType() { return subjectType; }
    public String getSubjectName() { return subjectName; }
    public String getIdentifier() { return identifier; }
    public String getApartmentCode() { return apartmentCode; }
    public String getAccessMethod() { return accessMethod; }
    public String getDirection() { return direction; }
    public String getDecision() { return decision; }
    public String getNote() { return note; }
    public UUID getOperatorId() { return operatorId; }
    public Instant getOccurredAt() { return occurredAt; }
}
