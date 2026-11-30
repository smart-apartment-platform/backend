package vn.edu.srp.access.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;
import vn.edu.srp.access.util.RtspUrls;

/**
 * Camera quet mat cua mot cong (V10). KIOSK = webcam trinh duyet o kiosk, RTSP = camera IP
 * ai-service tu doc. Khac han camera an ninh (SecurityCamera) — camera do chi de giam sat.
 */
@Entity
@Table(name = "gate_camera")
public class GateCamera {

    public static final String KIOSK = "KIOSK";
    public static final String RTSP = "RTSP";

    @Id private UUID id;
    @Column(name = "gate_id", nullable = false, updatable = false) private UUID gateId;
    @Column(nullable = false, length = 120) private String ten;
    @Column(nullable = false, length = 10) private String loai;
    /** URL DAY DU kem mat khau — API cong khai chi tra ban da che (RtspUrls.che). */
    @Column(name = "rtsp_url", length = 300) private String rtspUrl;
    @Column(nullable = false, length = 3) private String direction;
    @Column(name = "truc_tuyen", nullable = false) private boolean trucTuyen;
    @Column(name = "khung_cuoi_luc") private Instant khungCuoiLuc;
    @Column(name = "tao_luc", nullable = false) private Instant taoLuc;

    protected GateCamera() { }

    public GateCamera(UUID gateId, String ten, String loai, String rtspUrl, String direction, Instant now) {
        this.id = UUID.randomUUID();
        this.gateId = gateId;
        this.ten = ten;
        this.loai = loai;
        this.rtspUrl = rtspUrl;
        this.direction = direction;
        this.taoLuc = now;
    }

    public void capNhat(String ten, String loai, String rtspUrl, String direction) {
        this.ten = ten;
        this.loai = loai;
        this.rtspUrl = rtspUrl;
        this.direction = direction;
    }

    /**
     * ai-service bao trang thai luong RTSP (contract C2). lastFrameAt null = giu moc cu.
     */
    public void ghiKetNoi(boolean online, Instant lastFrameAt) {
        this.trucTuyen = online;
        if (lastFrameAt != null) {
            this.khungCuoiLuc = lastFrameAt;
        }
    }

    public UUID getId() { return id; }
    public UUID getGateId() { return gateId; }
    public String getTen() { return ten; }
    public String getLoai() { return loai; }
    public String getRtspUrl() { return rtspUrl; }
    public String getDirection() { return direction; }
    public boolean isTrucTuyen() { return trucTuyen; }
    public Instant getKhungCuoiLuc() { return khungCuoiLuc; }
    public Instant getTaoLuc() { return taoLuc; }
}
