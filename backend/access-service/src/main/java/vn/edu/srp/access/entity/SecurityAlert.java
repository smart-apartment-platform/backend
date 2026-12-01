package vn.edu.srp.access.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import vn.edu.srp.access.repository.SecurityAlertRepository;

/**
 * Canh bao do may sinh khi he thong tu choi o cong (bang security_alert — V8).
 *
 * <p>Khac {@link SecurityIncident}: su co do bao ve tu ghi va dieu tra; canh bao thi nhieu,
 * lap lai va chi can "da xu ly" hoac "chuyen thanh su co". Lap lai trong 60 giay duoc gop
 * vao mot dong (SecurityAlertRepository#tangLapLai) thay vi tao dong moi.
 */
@Entity
@Table(name = "security_alert")
public class SecurityAlert {

    public static final String MOI = "MOI";
    public static final String DA_XU_LY = "DA_XU_LY";
    public static final String DA_CHUYEN_SU_CO = "DA_CHUYEN_SU_CO";

    /**
     * Ly do tu choi (note cua access_event) la MA khong dau: ScanService/FaceDecision tra ve nguyen van,
     * giao dien quet ma/quet mat va AlertClassifier so khop theo chu do — KHONG doi o nguon. mo_ta cua
     * canh bao chi de hien cho bao ve nen dich sang tieng Viet co dau tai day. Ly do co so di kem
     * ("nghi ngo anh gia (liveness 0.2500)") dich theo tien to, giu phan sau. Ly do la (bao ve tu go,
     * xac minh cu dan/xe da co dau) giu nguyen.
     */
    private static final Map<String, String> LY_DO_HIEN_THI = Map.ofEntries(
            Map.entry("thieu ma", "Thiếu mã"),
            Map.entry("khong tim thay ma", "Không tìm thấy mã"),
            Map.entry("luot tham da bi huy", "Lượt thăm đã bị hủy"),
            Map.entry("chua duoc duyet", "Chưa được duyệt"),
            Map.entry("luot tham da bi tu choi", "Lượt thăm đã bị từ chối"),
            Map.entry("chua toi gio hen", "Chưa tới giờ hẹn"),
            Map.entry("ma da het han", "Mã đã hết hạn"),
            Map.entry("ma da duoc su dung", "Mã đã được dùng để vào"),
            Map.entry("khach dang o trong toa", "Khách đang ở trong tòa, cần ghi ra trước"),
            Map.entry("chua co luot vao", "Khách chưa có lượt vào"),
            Map.entry("da ghi ra roi", "Khách đã được ghi ra"),
            Map.entry("khong nhan ra khuon mat nay", "Không nhận ra khuôn mặt này"));
    private static final Map<String, String> TIEN_TO_HIEN_THI = Map.of(
            "nghi ngo anh gia", "Nghi ngờ ảnh giả",
            "diem giong nhau qua thap", "Điểm giống nhau quá thấp",
            "diem giong nhau chua du chac", "Điểm giống nhau chưa đủ chắc");

    @Id private UUID id;
    @Column(nullable = false) private String loai;
    @Column(name = "muc_do", nullable = false) private String mucDo;
    @Column(name = "dinh_danh", nullable = false) private String dinhDanh;
    @Column(name = "ten_doi_tuong") private String tenDoiTuong;
    @Column(name = "can_ho") private String canHo;
    @Column(name = "cong") private String cong;
    @Column(name = "mo_ta", nullable = false, columnDefinition = "TEXT") private String moTa;
    /** null voi canh bao thiet bi (CUA_MAT_KET_NOI) — khong co luot ra vao nao sinh ra no. */
    @Column(name = "access_event_id") private UUID accessEventId;
    @Column(name = "so_lan", nullable = false) private int soLan;
    @Column(name = "lan_dau", nullable = false) private Instant lanDau;
    @Column(name = "lan_cuoi", nullable = false) private Instant lanCuoi;
    @Column(name = "trang_thai", nullable = false) private String trangThai;
    @Column(name = "incident_id") private UUID incidentId;
    @Column(name = "nguoi_xu_ly") private UUID nguoiXuLy;
    @Column(name = "xu_ly_luc") private Instant xuLyLuc;
    @Column(name = "ghi_chu") private String ghiChu;

    protected SecurityAlert() { }

    public SecurityAlert(String loai, String mucDo, AccessEvent e, Instant now) {
        this.id = UUID.randomUUID();
        this.loai = loai;
        this.mucDo = mucDo;
        this.dinhDanh = e.getIdentifier();
        this.tenDoiTuong = e.getSubjectName();
        this.canHo = e.getApartmentCode();
        this.cong = e.getGate();
        // mo_ta NOT NULL; event tu choi gan nhu luon co ly do, nhung khong de mot dong thieu
        // ly do lam vo ca luong canh bao.
        this.moTa = moTaHienThi(e.getNote());
        this.accessEventId = e.getId();
        this.soLan = 1;
        this.lanDau = now;
        this.lanCuoi = now;
        this.trangThai = MOI;
    }

    private SecurityAlert(String deviceId, String tenCua, String moTa, Instant now) {
        this.id = UUID.randomUUID();
        this.loai = "CUA_MAT_KET_NOI";
        this.mucDo = "CAO";
        this.dinhDanh = deviceId;
        this.tenDoiTuong = tenCua;
        this.moTa = moTa;
        this.soLan = 1;
        this.lanDau = now;
        this.lanCuoi = now;
        this.trangThai = MOI;
    }

    /** Ly do tu choi → cau hien cho bao ve (xem LY_DO_HIEN_THI). */
    public static String moTaHienThi(String lyDo) {
        if (lyDo == null || lyDo.isBlank()) return "Bị từ chối tại cổng";
        String ld = lyDo.trim();
        String dich = LY_DO_HIEN_THI.get(ld);
        if (dich != null) return dich;
        for (Map.Entry<String, String> t : TIEN_TO_HIEN_THI.entrySet()) {
            if (ld.startsWith(t.getKey() + " ")) return t.getValue() + ld.substring(t.getKey().length());
        }
        return lyDo;
    }

    /** Cua tu dong mat ket noi (V9) — dinh danh la deviceId, khong gan access_event, khong co cong. */
    public static SecurityAlert cuaMatKetNoi(String deviceId, String tenCua, String moTa, Instant now) {
        return new SecurityAlert(deviceId, tenCua, moTa, now);
    }

    public UUID getId() { return id; }
    public String getLoai() { return loai; }
    public String getMucDo() { return mucDo; }
    public String getDinhDanh() { return dinhDanh; }
    public String getTenDoiTuong() { return tenDoiTuong; }
    public String getCanHo() { return canHo; }
    public String getCong() { return cong; }
    public String getMoTa() { return moTa; }
    public UUID getAccessEventId() { return accessEventId; }
    public int getSoLan() { return soLan; }
    public Instant getLanDau() { return lanDau; }
    public Instant getLanCuoi() { return lanCuoi; }
    public String getTrangThai() { return trangThai; }
    public UUID getIncidentId() { return incidentId; }
    public UUID getNguoiXuLy() { return nguoiXuLy; }
    public Instant getXuLyLuc() { return xuLyLuc; }
    public String getGhiChu() { return ghiChu; }
}
