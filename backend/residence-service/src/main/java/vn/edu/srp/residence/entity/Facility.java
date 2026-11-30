package vn.edu.srp.residence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;

@Entity
@Table(name = "facility")
public class Facility {
    @Id private UUID id;
    @Column(nullable = false) private String name;
    private String description;
    private String location;
    @Column(name = "open_time", nullable = false) private LocalTime openTime;
    @Column(name = "close_time", nullable = false) private LocalTime closeTime;
    @Column(name = "booking_required", nullable = false) private boolean bookingRequired;
    @Column(name = "image_url", length = 500) private String imageUrl;
    @Column(nullable = false) private boolean active;
    @Column(name = "created_at", nullable = false) private Instant createdAt = Instant.now();
    protected Facility() {}
    public Facility(String name, String description, String location, LocalTime openTime, LocalTime closeTime, boolean bookingRequired, String imageUrl) {
        this.id = UUID.randomUUID(); this.name = name; this.description = description; this.location = location;
        this.openTime = openTime; this.closeTime = closeTime; this.bookingRequired = bookingRequired; this.imageUrl = imageUrl; this.active = true;
    }
    public UUID getId() { return id; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public String getLocation() { return location; }
    public LocalTime getOpenTime() { return openTime; }
    public LocalTime getCloseTime() { return closeTime; }
    public boolean isBookingRequired() { return bookingRequired; }
    public String getImageUrl() { return imageUrl; }
    public boolean isActive() { return active; }
    public Instant getCreatedAt() { return createdAt; }
    public void update(String name, String description, String location, LocalTime openTime,
                       LocalTime closeTime, boolean bookingRequired, String imageUrl) {
        this.name = name; this.description = description; this.location = location;
        this.openTime = openTime; this.closeTime = closeTime;
        this.bookingRequired = bookingRequired; this.imageUrl = imageUrl;
    }
    public void deactivate() { this.active = false; }
    public void activate() { this.active = true; }
}
