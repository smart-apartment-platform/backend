package vn.edu.srp.residence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "resident_vehicle")
public class ResidentVehicle {
    @Id private UUID id;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(name = "apartment_code", nullable = false) private String apartmentCode;
    @Column(name = "vehicle_type", nullable = false) private String vehicleType;
    private String brand;
    @Column(name = "license_plate", nullable = false, unique = true) private String licensePlate;
    @Column(nullable = false) private String status;
    @Column(name = "created_at", nullable = false) private Instant createdAt = Instant.now();

    protected ResidentVehicle() {}

    public ResidentVehicle(UUID userId, String apartmentCode, String vehicleType, String brand, String licensePlate) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.apartmentCode = apartmentCode;
        this.vehicleType = vehicleType;
        this.brand = brand;
        this.licensePlate = licensePlate;
        this.status = "PENDING";
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getApartmentCode() { return apartmentCode; }
    public String getVehicleType() { return vehicleType; }
    public String getBrand() { return brand; }
    public String getLicensePlate() { return licensePlate; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    void setStatus(String status) { this.status = status; }
}
