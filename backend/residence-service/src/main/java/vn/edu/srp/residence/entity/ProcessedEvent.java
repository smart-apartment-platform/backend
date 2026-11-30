package vn.edu.srp.residence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** Event Kafka da xu ly (V31) — dung de bo qua event giao lap. */
@Entity
@Table(name = "processed_event")
public class ProcessedEvent {

    @Id @Column(name = "event_id") private String eventId;
    @Column(name = "processed_at", nullable = false) private Instant processedAt = Instant.now();

    protected ProcessedEvent() { }

    public ProcessedEvent(String eventId) { this.eventId = eventId; }

    public String getEventId() { return eventId; }
    public Instant getProcessedAt() { return processedAt; }
}
