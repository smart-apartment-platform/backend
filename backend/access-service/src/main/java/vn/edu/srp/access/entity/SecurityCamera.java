package vn.edu.srp.access.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;
import vn.edu.srp.access.util.RtspUrls;

/**
 * Camera an ninh — CHI giam sat. Camera quet mat tai cong la GateCamera (V10), khong o day.
 */
@Entity
@Table(name = "security_camera")
public class SecurityCamera {
    @Id private UUID id;
    @Column(nullable = false, length = 160) private String name;
    @Column(nullable = false, length = 180) private String location;
    @Column(nullable = false, length = 20) private String status;
    @Column(name = "ip_address", nullable = false, length = 120) private String ipAddress;
    @Column(nullable = false, length = 20) private String resolution;
    @Column(nullable = false, length = 80) private String brand;
    /** URL day du co mat khau — API cong khai chi tra ban da che (RtspUrls.che). */
    @Column(name = "rtsp_url", length = 300) private String rtspUrl;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;

    protected SecurityCamera() { }

    public SecurityCamera(String name, String location, String status, String ipAddress,
                           String resolution, String brand, String rtspUrl) {
        this.id = UUID.randomUUID();
        this.name = name;
        this.location = location;
        this.status = status;
        this.ipAddress = ipAddress;
        this.resolution = resolution;
        this.brand = brand;
        this.rtspUrl = rtspUrl;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    public void update(String name, String location, String status, String ipAddress,
                       String resolution, String brand, String rtspUrl) {
        this.name = name;
        this.location = location;
        this.status = status;
        this.ipAddress = ipAddress;
        this.resolution = resolution;
        this.brand = brand;
        this.rtspUrl = rtspUrl;
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public String getLocation() { return location; }
    public String getStatus() { return status; }
    public String getIpAddress() { return ipAddress; }
    public String getResolution() { return resolution; }
    public String getBrand() { return brand; }
    public String getRtspUrl() { return rtspUrl; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
