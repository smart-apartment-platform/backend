package vn.edu.srp.access.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import vn.edu.srp.access.exception.AccessApiException;
import vn.edu.srp.access.dto.AccessDto;
import vn.edu.srp.access.entity.AccessEvent;
import vn.edu.srp.access.repository.AccessEventRepository;
import vn.edu.srp.access.client.DoorActuator;
import vn.edu.srp.access.event.DoorChanged;
import vn.edu.srp.access.entity.DoorDevice;
import vn.edu.srp.access.repository.DoorDeviceRepository;
import vn.edu.srp.access.entity.Gate;
import vn.edu.srp.access.entity.GateCamera;
import vn.edu.srp.access.repository.GateCameraRepository;
import vn.edu.srp.access.repository.GateRepository;
import vn.edu.srp.access.event.LuotDuocVao;
import vn.edu.srp.access.event.TrangThaiCuaNhan;

/**
 * Cua tu dong (spec 2026-10-18): mo khi co luot duoc vao, bao ve mo tu xa, thiet bi tu khai bao.
 *
 * <p>Cua tra theo CONG (gate.ma): luot duoc vao o cong nao thi mo cua gan voi cong do, chieu
 * chi de ghi nhat ky. Chi cua HOAT_DONG va dang truc tuyen moi mo tu dong.
 */
@Service
public class DoorService {

    private static final Logger log = LoggerFactory.getLogger(DoorService.class);
    private static final Pattern MA_THIET_BI = Pattern.compile("^[A-Za-z0-9-]{3,40}$");
    private static final Set<String> TRANG_THAI = Set.of(DoorDevice.CHO_DUYET, DoorDevice.HOAT_DONG, DoorDevice.VO_HIEU);

    private final DoorDeviceRepository doors;
    private final GateRepository gates;
    private final GateCameraRepository gateCameras;
    private final AccessEventRepository events;
    private final DoorActuator actuator;
    private final AlertService alerts;
    private final ApplicationEventPublisher publisher;
    private final ObjectMapper json;
    private final Duration giuMo;

    DoorService(DoorDeviceRepository doors, GateRepository gates, GateCameraRepository gateCameras,
                AccessEventRepository events,
                DoorActuator actuator, AlertService alerts, ApplicationEventPublisher publisher, ObjectMapper json,
                @Value("${door.hold-ms:3000}") long giuMoMs) {
        this.doors = doors;
        this.gates = gates;
        this.gateCameras = gateCameras;
        this.events = events;
        this.actuator = actuator;
        this.alerts = alerts;
        this.publisher = publisher;
        this.json = json;
        this.giuMo = Duration.ofMillis(giuMoMs);
    }

    /**
     * Sau khi nhat ky ALLOWED da COMMIT. Quet mat ghi event ngoai transaction nen
     * fallbackExecution = true: chay ngay, luc do dong da nam trong DB.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void khiDuocVao(LuotDuocVao e) {
        moTuDong(e.gate(), e.direction());
    }

    @EventListener
    void khiNhanTrangThai(TrangThaiCuaNhan e) {
        nhanTrangThai(e.deviceId(), e.payload());
    }

    /**
     * KHONG BAO GIO nem: chay tren luong quet mat, nguoi da duoc cho vao trong nhat ky roi.
     * direction khong dung de chon cua (mot cong mot cua) — chi giu cho log.
     */
    void moTuDong(String gate, String direction) {
        if (gate == null) return;
        try {
            gates.findByMa(gate).map(Gate::getDoorId)
                    .flatMap(doors::findById)
                    .ifPresent(this::moNeuDuoc);
        } catch (RuntimeException ex) {
            log.error("Mo cua tu dong cho {}/{} that bai: {}", gate, direction, ex.toString());
        }
    }

    private void moNeuDuoc(DoorDevice d) {
        if (!DoorDevice.HOAT_DONG.equals(d.getTrangThai())) return;
        if (!d.isTrucTuyen()) {
            alerts.cuaMatKetNoiAnToan(d.getDeviceId(), d.getTen(),
                    "Cửa mất kết nối nên không mở được cho lượt vừa được phép");
            return;
        }
        try {
            actuator.open(d, giuMo);
        } catch (RuntimeException ex) {
            log.error("Gui lenh mo cua {} that bai: {}", d.getDeviceId(), ex.toString());
            alerts.cuaMatKetNoiAnToan(d.getDeviceId(), d.getTen(), "Không gửi được lệnh mở cửa");
        }
    }

    /**
     * Bao ve mo tu xa (ca "mo thu" cua CHO_DUYET). Ghi nhat ky TRUOC, gui lenh SAU, cung
     * transaction: gui hong thi nhat ky rollback — khong de lai dong "da mo" cho mot cua khong he mo.
     */
    @Transactional
    public AccessDto.DoorResponse moTay(UUID id, String lyDo, UUID operatorId) {
        DoorDevice d = tim(id);
        if (DoorDevice.VO_HIEU.equals(d.getTrangThai())) {
            throw new AccessApiException(HttpStatus.CONFLICT, "cửa đã bị vô hiệu");
        }
        if (!d.isTrucTuyen()) {
            throw new AccessApiException(HttpStatus.CONFLICT, "cửa đang mất kết nối, không mở được");
        }
        String gate = gates.findByDoorId(id).map(Gate::getMa).orElse(null);
        events.saveAndFlush(AccessEvent.moTay(d.getDeviceId(), d.getTen(), gate, sach(lyDo, 200), operatorId));
        actuator.open(d, giuMo);
        return dto(d, tenCamera(id));
    }

    /**
     * Ban tin tu srp/door/{deviceId}/state. KHONG @Transactional: canh bao ben duoi tu mo
     * transaction rieng, loi o do khong duoc cuon lai trang thai cua.
     */
    public void nhanTrangThai(String deviceId, String payload) {
        if (deviceId == null || !MA_THIET_BI.matcher(deviceId).matches()) {
            log.warn("Bo ban tin trang thai: deviceId khong hop le {}", deviceId);
            return;
        }
        JsonNode n;
        try {
            n = json.readTree(payload);
        } catch (Exception ex) {
            log.warn("Bo ban tin trang thai cua {}: khong phai JSON", deviceId);
            return;
        }
        if (n == null || !n.isObject()) {
            log.warn("Bo ban tin trang thai cua {}: khong phai doi tuong JSON", deviceId);
            return;
        }
        Instant now = Instant.now();
        DoorDevice d = doors.findByDeviceId(deviceId).orElseGet(() -> doors.save(new DoorDevice(deviceId, now)));
        boolean matKetNoi = d.ghiTrangThai(n.path("online").asBoolean(false), bool(n, "locked"),
                bool(n, "doorOpen"), text(n, "fw", 40), text(n, "ip", 60), now);
        doors.save(d);
        publisher.publishEvent(new DoorChanged(dto(d, tenCamera(d.getId()))));
        if (matKetNoi && DoorDevice.HOAT_DONG.equals(d.getTrangThai())) {
            alerts.cuaMatKetNoiAnToan(d.getDeviceId(), d.getTen(), "Cửa mất kết nối với máy chủ");
        }
    }

    @Transactional(readOnly = true)
    public List<AccessDto.DoorResponse> danhSach() {
        return doors.findAllByOrderByTaoLucAsc().stream()
                .map(d -> dto(d, tenCamera(d.getId()))).toList();
    }

    @Transactional
    public AccessDto.DoorResponse capNhat(UUID id, AccessDto.DoorUpdateRequest req) {
        DoorDevice d = tim(id);
        String tt = req.trangThai().trim().toUpperCase(Locale.ROOT);
        if (!TRANG_THAI.contains(tt)) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "trạng thái cửa không hợp lệ");
        }
        String ten = sach(req.ten(), 120);
        if (DoorDevice.HOAT_DONG.equals(tt) && ten == null) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "cần đặt tên cửa trước khi duyệt");
        }
        d.doiTenVaTrangThai(ten, tt, Instant.now());
        AccessDto.DoorResponse r = dto(doors.save(d), tenCamera(id));
        publisher.publishEvent(new DoorChanged(r));
        return r;
    }

    private DoorDevice tim(UUID id) {
        return doors.findById(id).orElseThrow(() -> new AccessApiException(HttpStatus.NOT_FOUND, "không tìm thấy cửa"));
    }

    /** Ten cac camera quet mat cua cong dang gan cua nay (rong neu cua chua thuoc cong nao). */
    private List<String> tenCamera(UUID doorId) {
        return gates.findByDoorId(doorId)
                .map(g -> gateCameras.findByGateIdOrderByTaoLucAsc(g.getId()).stream().map(GateCamera::getTen).toList())
                .orElse(List.of());
    }

    static AccessDto.DoorResponse dto(DoorDevice d, List<String> tenCamera) {
        return new AccessDto.DoorResponse(d.getId(), d.getDeviceId(), d.getTen(), d.getTrangThai(), d.isTrucTuyen(),
                d.getDangKhoa(), d.getCuaDangMo(), d.getFirmware(), d.getIp(), d.getLanCuoiThay(), tenCamera);
    }

    private static Boolean bool(JsonNode n, String k) {
        return n.hasNonNull(k) ? n.get(k).asBoolean() : null;
    }

    private static String text(JsonNode n, String k, int max) {
        return n.hasNonNull(k) ? sach(n.get(k).asText(), max) : null;
    }

    private static String sach(String s, int max) {
        if (s == null || s.isBlank()) return null;
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }
}
