package vn.edu.srp.access.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "security_incident")
public class SecurityIncident {
    @Id private UUID id;
    @Column(nullable = false) private String title;
    @Column(name = "incident_type", nullable = false) private String incidentType;
    @Column(nullable = false) private String severity;
    @Column(nullable = false) private String location;
    @Column(nullable = false, columnDefinition = "TEXT") private String description;
    @Column(nullable = false) private String status;
    @Column(name = "reporter_id") private UUID reporterId;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;

    protected SecurityIncident() { }

    public SecurityIncident(String title, String incidentType, String severity, String location,
                            String description, UUID reporterId) {
        this.id = UUID.randomUUID();
        this.title = title;
        this.incidentType = incidentType;
        this.severity = severity;
        this.location = location;
        this.description = description;
        this.status = "OPEN";
        this.reporterId = reporterId;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    public void updateStatus(String status) {
        this.status = status;
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getTitle() { return title; }
    public String getIncidentType() { return incidentType; }
    public String getSeverity() { return severity; }
    public String getLocation() { return location; }
    public String getDescription() { return description; }
    public String getStatus() { return status; }
    public UUID getReporterId() { return reporterId; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
