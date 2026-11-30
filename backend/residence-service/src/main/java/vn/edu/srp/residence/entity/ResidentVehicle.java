package vn.edu.srp.residence.entity;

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
    private String color;
    @Column(name = "license_plate", unique = true) private String licensePlate;
    @Column(name = "license_plate_color") private String licensePlateColor;
    @Column(nullable = false) private String status;
    @Column(name = "created_at", nullable = false) private Instant createdAt = Instant.now();

    protected ResidentVehicle() {}

    public ResidentVehicle(UUID userId, String apartmentCode, String vehicleType, String brand, String licensePlate) {
        this(userId, apartmentCode, vehicleType, brand, null, licensePlate,
                licensePlate == null ? null : "WHITE");
    }

    public ResidentVehicle(UUID userId, String apartmentCode, String vehicleType, String brand, String color, String licensePlate) {
        this(userId, apartmentCode, vehicleType, brand, color, licensePlate,
                licensePlate == null ? null : "WHITE");
    }

    public ResidentVehicle(UUID userId, String apartmentCode, String vehicleType, String brand, String color,
                           String licensePlate, String licensePlateColor) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.apartmentCode = apartmentCode;
        this.vehicleType = vehicleType;
        this.brand = brand;
        this.color = color;
        this.licensePlate = licensePlate;
        this.licensePlateColor = licensePlateColor;
        this.status = "PENDING";
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getApartmentCode() { return apartmentCode; }
    public String getVehicleType() { return vehicleType; }
    public String getBrand() { return brand; }
    public String getColor() { return color; }
    public String getLicensePlate() { return licensePlate; }
    public String getLicensePlateColor() { return licensePlateColor; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public void setUserId(UUID userId) { this.userId = userId; }
    public void setApartmentCode(String apartmentCode) { this.apartmentCode = apartmentCode; }
    public void setVehicleType(String vehicleType) { this.vehicleType = vehicleType; }
    public void setBrand(String brand) { this.brand = brand; }
    public void setColor(String color) { this.color = color; }
    public void setLicensePlate(String licensePlate) { this.licensePlate = licensePlate; }
    public void setLicensePlateColor(String licensePlateColor) { this.licensePlateColor = licensePlateColor; }
    public void setStatus(String status) { this.status = status; }
}
