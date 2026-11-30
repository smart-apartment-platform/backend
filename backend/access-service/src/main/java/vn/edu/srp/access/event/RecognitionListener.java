package vn.edu.srp.access.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import vn.edu.srp.common.event.Topics;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import vn.edu.srp.access.dto.AccessDto;
import vn.edu.srp.access.service.FaceScanService;
import vn.edu.srp.access.entity.Gate;
import vn.edu.srp.access.entity.GateCamera;
import vn.edu.srp.access.repository.GateCameraRepository;
import vn.edu.srp.access.repository.GateRepository;

/**
 * Tieu thu ai.recognition (contract C3 plan 2026-10-19 lat 2): ai-service tu doc camera RTSP
 * va gui cac mat nhan duoc. Quyet dinh van chi nam o FaceScanService.xuLy — dung chung voi
 * kiosk, nen nguong, chong ghi lap, luot cho va mo cua (LuotDuocVao) y het.
 *
 * <p>Tin hong / camera khong ton tai / tin cu hon face.rtsp.max-age-ms -> log roi bo, KHONG
 * nem: nem ra la consumer thu lai mai mot tin hong. Tin cu phai bo vi mo cua theo mot khung
 * hinh da qua vai giay la mo cho nguoi co the da di khoi cua.
 */
@Component
public class RecognitionListener {

    private static final Logger log = LoggerFactory.getLogger(RecognitionListener.class);

    private final GateCameraRepository cameras;
    private final GateRepository gates;
    private final FaceScanService face;
    private final ApplicationEventPublisher publisher;
    private final ObjectMapper json;
    private final long tuoiToiDaMs;
    private final long ttlChoGiay;
    /**
     * pendingId -> luc da phat face.pending. Camera ban 2 khung/giay va xuLy tra lai CUNG
     * pendingId cho ca luot, nen phai nho de chi phat mot lan. Don theo TTL luot cho.
     */
    private final Map<String, Instant> daPhat = new ConcurrentHashMap<>();

    RecognitionListener(GateCameraRepository cameras, GateRepository gates, FaceScanService face,
                        ApplicationEventPublisher publisher, ObjectMapper json,
                        @Value("${face.rtsp.max-age-ms:3000}") long tuoiToiDaMs,
                        @Value("${face.pending-ttl-seconds:120}") long ttlChoGiay) {
        this.cameras = cameras;
        this.gates = gates;
        this.face = face;
        this.publisher = publisher;
        this.json = json;
        this.tuoiToiDaMs = tuoiToiDaMs;
        this.ttlChoGiay = ttlChoGiay;
    }

    @KafkaListener(topics = Topics.AI_RECOGNITION, groupId = "access-service")
    public void onMessage(String message) {
        try {
            JsonNode root = json.readTree(message);
            UUID cameraId = UUID.fromString(root.path("cameraId").asText());
            Instant frameTs = Instant.parse(root.path("frameTs").asText());
            long tuoi = Instant.now().toEpochMilli() - frameTs.toEpochMilli();
            if (tuoi > tuoiToiDaMs) {
                log.debug("ai.recognition cu {} ms cua camera {}, bo qua", tuoi, cameraId);
                return;
            }
            List<FaceScanService.MatNhanDuoc> mats = docMat(root.path("faces"));
            if (mats.isEmpty()) return;

            Optional<GateCamera> tim = cameras.findById(cameraId);
            Optional<Gate> cong = tim.flatMap(c -> gates.findById(c.getGateId()));
            if (cong.isEmpty()) {
                log.warn("ai.recognition tu camera khong ton tai {}, bo qua", cameraId);
                return;
            }
            GateCamera cam = tim.get();
            String gate = cong.get().getMa();
            List<AccessDto.FaceResult> kq = face.xuLy(mats, gate, cam.getDirection(), cam.getId());
            phatLuotChoMoi(cam, gate, kq);
        } catch (Exception e) {
            // Mot tin hong (hoac DB loi luc ghi) khong duoc chan ca consumer group.
            log.error("ai.recognition khong xu ly duoc, bo qua: {}", message, e);
        }
    }

    private static List<FaceScanService.MatNhanDuoc> docMat(JsonNode faces) {
        List<FaceScanService.MatNhanDuoc> ra = new ArrayList<>();
        if (!faces.isArray()) return ra;
        for (JsonNode f : faces) {
            int[] bbox = new int[4];
            JsonNode b = f.path("bbox");
            for (int i = 0; i < 4 && i < b.size(); i++) {
                bbox[i] = b.get(i).asInt();
            }
            JsonNode rid = f.path("residentId");
            // Thieu diem -> 0: diem 0 chi dan toi tu choi, khong bao gio cho qua.
            ra.add(new FaceScanService.MatNhanDuoc(bbox,
                    rid.isTextual() ? rid.asText() : null,
                    f.path("similarity").asDouble(0d), f.path("liveness").asDouble(0d)));
        }
        return ra;
    }

    /** Phat face.pending cho moi pendingId MOI; khung sau cua cung luot cho thi im lang. */
    private void phatLuotChoMoi(GateCamera cam, String gate, List<AccessDto.FaceResult> kq) {
        Instant now = Instant.now();
        daPhat.values().removeIf(luc -> luc.isBefore(now.minusSeconds(ttlChoGiay)));
        for (AccessDto.FaceResult r : kq) {
            if (!"PENDING".equals(r.decision()) || r.pendingId() == null) continue;
            if (daPhat.putIfAbsent(r.pendingId(), now) != null) continue;
            publisher.publishEvent(new FacePending(new AccessDto.FacePendingResponse(
                    r.pendingId(), cam.getId(), cam.getTen(), gate, cam.getDirection(),
                    r.subjectName(), r.apartmentCode(), r.residentStatus(),
                    r.similarity(), r.liveness(), now, r.reason())));
        }
    }
}
