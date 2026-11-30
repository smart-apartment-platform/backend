package vn.edu.srp.access.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Mot bo cua tu dong (ESP32 + relay + khoa) — bang door_device, V9.
 *
 * <p>Thiet bi TU KHAI BAO: ban tin trang thai dau tien tu MQTT tao dong o {@link #CHO_DUYET}.
 * Chua duyet thi khong bao gio nhan lenh mo tu dong — chi bao ve "mo thu" duoc.
 */
@Entity
@Table(name = "door_device")
public class DoorDevice {

    public static final String CHO_DUYET = "CHO_DUYET";
    public static final String HOAT_DONG = "HOAT_DONG";
    public static final String VO_HIEU = "VO_HIEU";

    @Id private UUID id;
    @Column(name = "device_id", nullable = false, length = 40) private String deviceId;
    @Column(length = 120) private String ten;
    @Column(name = "trang_thai", nullable = false, length = 20) private String trangThai;
    @Column(name = "truc_tuyen", nullable = false) private boolean trucTuyen;
    @Column(name = "dang_khoa") private Boolean dangKhoa;
    @Column(name = "cua_dang_mo") private Boolean cuaDangMo;
    @Column(length = 40) private String firmware;
    @Column(length = 60) private String ip;
    @Column(name = "lan_cuoi_thay") private Instant lanCuoiThay;
    @Column(name = "tao_luc", nullable = false) private Instant taoLuc;
    @Column(name = "cap_nhat_luc", nullable = false) private Instant capNhatLuc;

    protected DoorDevice() { }

    public DoorDevice(String deviceId, Instant now) {
        this.id = UUID.randomUUID();
        this.deviceId = deviceId;
        this.trangThai = CHO_DUYET;
        this.trucTuyen = false;
        this.taoLuc = now;
        this.capNhatLuc = now;
    }

    /**
     * Ghi mot ban tin trang thai. Truong null (vd LWT chi co online=false) giu nguyen gia tri cu.
     *
     * @return true neu ban tin nay lam cua chuyen tu truc tuyen sang mat ket noi.
     */
    public boolean ghiTrangThai(boolean online, Boolean locked, Boolean doorOpen, String fw, String ip, Instant now) {
        boolean matKetNoi = this.trucTuyen && !online;
        this.trucTuyen = online;
        if (locked != null) this.dangKhoa = locked;
        if (doorOpen != null) this.cuaDangMo = doorOpen;
        if (fw != null) this.firmware = fw;
        if (ip != null) this.ip = ip;
        if (online) this.lanCuoiThay = now;
        this.capNhatLuc = now;
        return matKetNoi;
    }

    public void doiTenVaTrangThai(String ten, String trangThai, Instant now) {
        this.ten = ten;
        this.trangThai = trangThai;
        this.capNhatLuc = now;
    }

    public UUID getId() { return id; }
    public String getDeviceId() { return deviceId; }
    public String getTen() { return ten; }
    public String getTrangThai() { return trangThai; }
    public boolean isTrucTuyen() { return trucTuyen; }
    public Boolean getDangKhoa() { return dangKhoa; }
    public Boolean getCuaDangMo() { return cuaDangMo; }
    public String getFirmware() { return firmware; }
    public String getIp() { return ip; }
    public Instant getLanCuoiThay() { return lanCuoiThay; }
    public Instant getTaoLuc() { return taoLuc; }
    public Instant getCapNhatLuc() { return capNhatLuc; }
}
