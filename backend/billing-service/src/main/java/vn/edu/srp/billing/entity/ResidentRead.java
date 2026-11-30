package vn.edu.srp.billing.entity;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

/** Ban doc cuc bo: tai khoan dang nhap -> can ho. Dong bo tu resident.events. */
@Entity
@Table(name = "resident_read")
public class ResidentRead {

    @Id @Column(name = "user_id") private UUID userId;
    @Column(name = "resident_id", nullable = false) private UUID residentId;
    @Column(name = "apartment_code", nullable = false) private String apartmentCode;
    @Column(name = "full_name") private String fullName;
    @Column(nullable = false) private String status;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt = Instant.now();

    protected ResidentRead() { }

    public ResidentRead(UUID userId, UUID residentId, String apartmentCode, String fullName, String status) {
        this.userId = userId; this.residentId = residentId;
        this.apartmentCode = apartmentCode; this.fullName = fullName; this.status = status;
    }

    public UUID getUserId() { return userId; }
    public UUID getResidentId() { return residentId; }
    public String getApartmentCode() { return apartmentCode; }
    public String getFullName() { return fullName; }
    public String getStatus() { return status; }

    public void apply(UUID residentId, String apartmentCode, String fullName, String status) {
        this.residentId = residentId; this.apartmentCode = apartmentCode;
        this.fullName = fullName; this.status = status; this.updatedAt = Instant.now();
    }
}
