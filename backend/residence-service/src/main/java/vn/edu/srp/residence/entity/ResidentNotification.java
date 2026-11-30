package vn.edu.srp.residence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.AfterDomainEventPublication;
import org.springframework.data.domain.DomainEvents;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import vn.edu.srp.residence.service.NotificationEmailService;
import vn.edu.srp.residence.event.ResidentNotificationCreated;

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

    /** Chi thong bao MOI (tao bang constructor public) mang su kien; ban ghi doc tu DB thi rong. */
    @Transient private List<Object> domainEvents = new ArrayList<>();

    protected ResidentNotification() {}

    public ResidentNotification(String audience, UUID userId, String apartmentCode, String title, String content, String type) {
        this.id = UUID.randomUUID(); this.audience = audience; this.userId = userId;
        this.apartmentCode = apartmentCode; this.title = title; this.content = content;
        this.type = type == null || type.isBlank() ? "GENERAL" : type;
        // P1 #2: gui email ban sao — NotificationEmailService nghe sau commit.
        domainEvents.add(new ResidentNotificationCreated(id, audience, userId, apartmentCode, title, content, this.type));
    }

    @DomainEvents
    List<Object> domainEvents() { return domainEvents == null ? List.of() : List.copyOf(domainEvents); }

    @AfterDomainEventPublication
    void clearDomainEvents() { if (domainEvents != null) domainEvents.clear(); }

    public UUID getId() { return id; }
    public String getAudience() { return audience; }
    public UUID getUserId() { return userId; }
    public String getApartmentCode() { return apartmentCode; }
    public String getTitle() { return title; }
    public String getContent() { return content; }
    public String getType() { return type; }
    public Instant getCreatedAt() { return createdAt; }
}
