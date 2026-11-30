package vn.edu.srp.residence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "resident_notification_read")
@IdClass(NotificationRead.Key.class)
public class NotificationRead {
    @Id @Column(name = "notification_id") private UUID notificationId;
    @Id @Column(name = "user_id") private UUID userId;
    @Column(name = "read_at", nullable = false) private Instant readAt = Instant.now();
    protected NotificationRead() {}
    public NotificationRead(UUID notificationId, UUID userId) { this.notificationId = notificationId; this.userId = userId; }
    public UUID getNotificationId() { return notificationId; }
    public UUID getUserId() { return userId; }
    public Instant getReadAt() { return readAt; }
    public record Key(UUID notificationId, UUID userId) implements Serializable {}
}
