package vn.edu.srp.access;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Cấu hình camera an ninh được lưu bền vững trong access-service. */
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
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;

    // --- V9: loi di + cua ghep cap (spec 2026-10-18 muc 4.2) ---
    @Column(nullable = false, length = 10) private String type;
    @Column(name = "rtsp_url", length = 300) private String rtspUrl;
    @Column(nullable = false, length = 50) private String gate;
    @Column(nullable = false, length = 3) private String direction;
    /** Cua mo khi loi di (gate, direction) nay co luot duoc vao. null = chua ghep. */
    @Column(name = "door_id") private UUID doorId;
    @Column(name = "truc_tuyen", nullable = false) private boolean trucTuyen;
    @Column(name = "khung_cuoi_luc") private Instant khungCuoiLuc;

    public static final String TYPE_RTSP = "RTSP";
    public static final String TYPE_KIOSK = "KIOSK";

    protected SecurityCamera() { }

    public SecurityCamera(String name, String location, String status, String ipAddress,
                           String resolution, String brand) {
        this.id = UUID.randomUUID();
        this.name = name;
        this.location = location;
        this.status = status;
        this.ipAddress = ipAddress;
        this.resolution = resolution;
        this.brand = brand;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
        this.type = TYPE_KIOSK;
        this.gate = "CONG_CHINH";
        this.direction = "IN";
    }

    public void datLoiDi(String type, String rtspUrl, String gate, String direction, UUID doorId) {
        this.type = type;
        this.rtspUrl = rtspUrl;
        this.gate = gate;
        this.direction = direction;
        this.doorId = doorId;
        this.updatedAt = Instant.now();
    }

    /**
     * ai-service bao trang thai luong RTSP (contract C2). lastFrameAt null = giu moc cu. KHONG
     * doi updatedAt: day la nhip tim ~60 giay/lan, khong phai mot lan sua cau hinh.
     */
    public void ghiKetNoi(boolean online, Instant lastFrameAt) {
        this.trucTuyen = online;
        if (lastFrameAt != null) {
            this.khungCuoiLuc = lastFrameAt;
        }
    }

    public void update(String name, String location, String status, String ipAddress,
                       String resolution, String brand) {
        this.name = name;
        this.location = location;
        this.status = status;
        this.ipAddress = ipAddress;
        this.resolution = resolution;
        this.brand = brand;
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public String getLocation() { return location; }
    public String getStatus() { return status; }
    public String getIpAddress() { return ipAddress; }
    public String getResolution() { return resolution; }
    public String getBrand() { return brand; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public String getType() { return type; }
    public String getRtspUrl() { return rtspUrl; }
    public String getGate() { return gate; }
    public String getDirection() { return direction; }
    public UUID getDoorId() { return doorId; }
    public boolean isTrucTuyen() { return trucTuyen; }
    public Instant getKhungCuoiLuc() { return khungCuoiLuc; }
}
