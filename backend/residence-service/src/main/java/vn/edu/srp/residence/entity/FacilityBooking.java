package vn.edu.srp.residence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

@Entity
@Table(name = "facility_booking")
public class FacilityBooking {
    @Id private UUID id;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "facility_id", nullable = false) private Facility facility;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(name = "apartment_code", nullable = false) private String apartmentCode;
    @Column(name = "booking_date", nullable = false) private LocalDate bookingDate;
    @Column(name = "start_time", nullable = false) private LocalTime startTime;
    @Column(name = "end_time", nullable = false) private LocalTime endTime;
    @Column(nullable = false) private String status;
    @Column(name = "created_at", nullable = false) private Instant createdAt = Instant.now();
    protected FacilityBooking() {}
    public FacilityBooking(Facility facility, UUID userId, String apartmentCode, LocalDate date, LocalTime start, LocalTime end) {
        this.id = UUID.randomUUID(); this.facility = facility; this.userId = userId; this.apartmentCode = apartmentCode;
        this.bookingDate = date; this.startTime = start; this.endTime = end; this.status = "PENDING";
    }
    public UUID getId() { return id; }
    public Facility getFacility() { return facility; }
    public UUID getUserId() { return userId; }
    public String getApartmentCode() { return apartmentCode; }
    public LocalDate getBookingDate() { return bookingDate; }
    public LocalTime getStartTime() { return startTime; }
    public LocalTime getEndTime() { return endTime; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public void setStatus(String status) { this.status = status; }
}
