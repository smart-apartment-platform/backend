package vn.edu.srp.residence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "resident_notification")
public class ResidentNotification {
    @Id private UUID id;
    @Column(nullable = false) private String audience;
    @Column(name = "user_id") private UUID userId;
    @Column(name = "apartment_code") private String apartmentCode;
    @Column(nullable = false) private String title;
    @Column(nullable = false, columnDefinition = "TEXT") private String content;
    @Column(nullable = false) private String type;
    @Column(name = "created_at", nullable = false) private Instant createdAt = Instant.now();

    protected ResidentNotification() {}

    public ResidentNotification(String audience, UUID userId, String apartmentCode, String title, String content, String type) {
        this.id = UUID.randomUUID(); this.audience = audience; this.userId = userId;
        this.apartmentCode = apartmentCode; this.title = title; this.content = content;
        this.type = type == null || type.isBlank() ? "GENERAL" : type;
    }

    public UUID getId() { return id; }
    public String getAudience() { return audience; }
    public UUID getUserId() { return userId; }
    public String getApartmentCode() { return apartmentCode; }
    public String getTitle() { return title; }
    public String getContent() { return content; }
    public String getType() { return type; }
    public Instant getCreatedAt() { return createdAt; }
}
