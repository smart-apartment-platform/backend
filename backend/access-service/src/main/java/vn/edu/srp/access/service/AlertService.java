package vn.edu.srp.access.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import vn.edu.srp.access.dto.AlertResponse;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import vn.edu.srp.access.exception.AccessApiException;
import vn.edu.srp.access.entity.AccessEvent;
import vn.edu.srp.access.event.AlertChanged;
import vn.edu.srp.access.entity.SecurityAlert;
import vn.edu.srp.access.event.SecurityAlertEvent;
import vn.edu.srp.access.repository.SecurityAlertRepository;
import vn.edu.srp.access.entity.SecurityIncident;
import vn.edu.srp.access.repository.SecurityIncidentRepository;

/**
 * Canh bao tu dong (spec 2026-10-06). Moi nguon ghi access_event goi {@link #tuEvent} ngay
 * sau khi ghi; day la MOT diem moc duy nhat — phan bien so (C) cam vao cung cho nay.
 */
@Service
public class AlertService {

    private static final Logger log = LoggerFactory.getLogger(AlertService.class);
    static final long CUA_SO_GOP_GIAY = 60;
    private static final Set<String> TRANG_THAI = Set.of(SecurityAlert.MOI, SecurityAlert.DA_XU_LY,
            SecurityAlert.DA_CHUYEN_SU_CO);
    private static final Map<String, String> TIEU_DE = Map.of(
            "NGUOI_LA", "Người lạ tại cổng",
            "ANH_GIA", "Nghi ngờ ảnh giả tại cổng",
            "XE_CHUA_DANG_KY", "Xe chưa đăng ký",
            "KHONG_DU_QUYEN", "Không đủ quyền truy cập",
            "CUA_MAT_KET_NOI", "Cửa tự động mất kết nối");

    private final SecurityAlertRepository alerts;
    private final SecurityIncidentRepository incidents;
    private final AlertClassifier classifier;
    private final OutboxRecorder outbox;
    private final ApplicationEventPublisher publisher;
    private final TransactionTemplate tx;

    @Value("${access.alert-retention-days:90}")
    private int soNgayGiu;

    AlertService(SecurityAlertRepository alerts, SecurityIncidentRepository incidents, AlertClassifier classifier,
                 OutboxRecorder outbox, ApplicationEventPublisher publisher, PlatformTransactionManager txManager) {
        this.alerts = alerts;
        this.incidents = incidents;
        this.classifier = classifier;
        this.outbox = outbox;
        this.publisher = publisher;
        this.tx = new TransactionTemplate(txManager);
    }

    /**
     * Phan loai, gop hoac tao, ghi outbox, phat AlertChanged. Goi trong transaction cua nguoi
     * goi neu co (verify) — loi o day rollback ca event, giu dung bao dam outbox.
     */
    @Transactional
    public Optional<AlertResponse> tuEvent(AccessEvent e) {
        Optional<AlertClassifier.PhanLoai> pl = classifier.phanLoai(e);
        if (pl.isEmpty()) return Optional.empty();
        return Optional.of(gopHoacTao(pl.get().loai(), e.getIdentifier(), e.getGate(),
                () -> new SecurityAlert(pl.get().loai(), pl.get().mucDo(), e, Instant.now())));
    }

    /** Cua tu dong mat ket noi (spec 2026-10-18 muc 4.3). Gop 60 giay theo deviceId nhu moi canh bao khac. */
    @Transactional
    public Optional<AlertResponse> cuaMatKetNoi(String deviceId, String tenCua, String moTa) {
        return Optional.of(gopHoacTao("CUA_MAT_KET_NOI", deviceId, null,
                () -> SecurityAlert.cuaMatKetNoi(deviceId, tenCua, moTa, Instant.now())));
    }

    /** Goi tu luong MQTT / sau commit: canh bao hong chi log, khong lam hong luong goi. */
    public void cuaMatKetNoiAnToan(String deviceId, String tenCua, String moTa) {
        try {
            tx.executeWithoutResult(s -> cuaMatKetNoi(deviceId, tenCua, moTa));
        } catch (RuntimeException ex) {
            log.error("Khong ghi duoc canh bao cua {}: {}", deviceId, ex.toString());
        }
    }

    private AlertResponse gopHoacTao(String loai, String dinhDanh, String cong, Supplier<SecurityAlert> taoMoi) {
        Instant now = Instant.now();
        Optional<SecurityAlert> cu = alerts.timDeGop(loai, dinhDanh, cong, now.minusSeconds(CUA_SO_GOP_GIAY))
                .stream().findFirst();
        SecurityAlert a;
        String eventType;
        // UPDATE nguyen tu co dieu kien MOI: neu bao ve vua chot thi 0 dong -> tao canh bao moi.
        if (cu.isPresent() && alerts.tangLapLai(cu.get().getId(), now) == 1) {
            a = alerts.findById(cu.get().getId()).orElseThrow();
            eventType = SecurityAlertEvent.REPEATED;
        } else {
            a = alerts.saveAndFlush(taoMoi.get());
            eventType = SecurityAlertEvent.RAISED;
        }
        outbox.record(SecurityAlertEvent.of(a, eventType));
        AlertResponse dto = AlertResponse.from(a);
        publisher.publishEvent(new AlertChanged(AlertChanged.MOI, dto));
        return dto;
    }

    /**
     * Cho quet mat va quet ma khach: hai luong do ghi event NGOAI transaction. Quyet dinh
     * DENIED da nam trong access_event, kiosk khong duoc vo vi mot buoc phu — loi chi log.
     * Dung TransactionTemplate vi goi {@link #tuEvent} tu ben trong lop se bo qua proxy.
     */
    public void tuEventAnToan(AccessEvent e) {
        try {
            tx.executeWithoutResult(s -> tuEvent(e));
        } catch (RuntimeException ex) {
            log.error("Khong ghi duoc canh bao cho access_event {}: {}", e.getId(), ex.toString());
        }
    }

    @Transactional(readOnly = true)
    public List<AlertResponse> danhSach(String trangThai, int page, int size) {
        String tt = trangThai == null || trangThai.isBlank() ? SecurityAlert.MOI : trangThai.trim().toUpperCase();
        if (!TRANG_THAI.contains(tt)) throw new AccessApiException(HttpStatus.BAD_REQUEST, "trang thai canh bao khong hop le");
        int s = Math.min(Math.max(size, 1), 200);
        return alerts.findByTrangThaiOrderByLanCuoiDesc(tt, PageRequest.of(Math.max(page, 0), s))
                .stream().map(AlertResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public long demMoi() {
        return alerts.countByTrangThai(SecurityAlert.MOI);
    }

    @Transactional
    public AlertResponse xuLy(UUID id, String ghiChu, UUID nguoi) {
        timHoac404(id);
        if (alerts.chotTuMoi(id, SecurityAlert.DA_XU_LY, nguoi, Instant.now(), sach(ghiChu), null) == 0) {
            throw new AccessApiException(HttpStatus.CONFLICT, "canh bao da duoc xu ly");
        }
        return phatCapNhat(id);
    }

    @Transactional
    public AlertResponse chuyenSuCo(UUID id, String ghiChu, UUID nguoi) {
        SecurityAlert a = timHoac404(id);
        if (!SecurityAlert.MOI.equals(a.getTrangThai())) {
            throw new AccessApiException(HttpStatus.CONFLICT, "canh bao da duoc xu ly");
        }
        String gc = sach(ghiChu);
        String moTa = a.getMoTa()
                + ("UNKNOWN".equals(a.getDinhDanh()) ? "" : " · định danh " + a.getDinhDanh())
                + " · lặp " + a.getSoLan() + " lần"
                + (gc == null ? "" : " · " + gc);
        SecurityIncident inc = incidents.save(new SecurityIncident(TIEU_DE.get(a.getLoai()), a.getLoai(),
                "CAO".equals(a.getMucDo()) ? "HIGH" : "MEDIUM",
                a.getCong() == null ? "Không rõ" : a.getCong(), moTa, nguoi));
        // Thua cuoc dua voi nguoi bam "da xu ly" cung luc: nem 409, transaction rollback ca incident.
        if (alerts.chotTuMoi(id, SecurityAlert.DA_CHUYEN_SU_CO, nguoi, Instant.now(), gc, inc.getId()) == 0) {
            throw new AccessApiException(HttpStatus.CONFLICT, "canh bao da duoc xu ly");
        }
        return phatCapNhat(id);
    }

    /** 3h40 sang, sau don nhat ky ra vao (3h30). Gio Viet Nam, xem AccessRetentionService. */
    @Scheduled(cron = "0 40 3 * * *", zone = "Asia/Ho_Chi_Minh")
    @Transactional
    public int donCanhBaoQuaHan() {
        Instant moc = Instant.now().minus(soNgayGiu, ChronoUnit.DAYS);
        int soDong = alerts.xoaCuHon(moc);
        log.info("Don canh bao: xoa {} dong co lan_cuoi truoc {} (han luu tru {} ngay)", soDong, moc, soNgayGiu);
        return soDong;
    }

    private SecurityAlert timHoac404(UUID id) {
        return alerts.findById(id).orElseThrow(() -> new AccessApiException(HttpStatus.NOT_FOUND, "khong tim thay canh bao"));
    }

    private AlertResponse phatCapNhat(UUID id) {
        AlertResponse dto = AlertResponse.from(timHoac404(id));
        publisher.publishEvent(new AlertChanged(AlertChanged.CAP_NHAT, dto));
        return dto;
    }

    private static String sach(String s) {
        if (s == null || s.isBlank()) return null;
        String t = s.trim();
        return t.length() > 500 ? t.substring(0, 500) : t;
    }
}
