package vn.edu.srp.residence;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import vn.edu.srp.common.event.Topics;
import vn.edu.srp.residence.dto.CreateResidentRequest;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Lang nghe su kien tu identity-service de tu dong tao ho so Resident.
 *
 * <p>Su kien thieu truong bat buoc KHONG duoc vut im lang: tai khoan se khong bao gio
 * co ho so cu dan, va nguoi do dang nhap vao chi thay man hinh trong. Ghi vao
 * identity_event_dlq de doi soat.
 */
@Component
public class IdentityEventListener {

    private static final Logger log = LoggerFactory.getLogger(IdentityEventListener.class);

    private final ObjectMapper objectMapper;
    private final ResidentService residentService;
    private final IdentityEventDlqRepository dlq;

    public IdentityEventListener(ObjectMapper objectMapper, ResidentService residentService,
                                 IdentityEventDlqRepository dlq) {
        this.objectMapper = objectMapper;
        this.residentService = residentService;
        this.dlq = dlq;
    }

    @KafkaListener(topics = Topics.IDENTITY_EVENTS, groupId = "residence-service")
    public void handle(String payload) {
        try {
            JsonNode node = objectMapper.readTree(payload);
            if (!"UserRegisteredEvent".equals(node.path("eventType").asText())) return;

            String userIdStr = nonBlank(node.path("userId").asText(null));
            String fullName = node.path("fullName").asText(null);
            String idCard = nonBlank(node.path("idCard").asText(null));
            String apartmentCode = nonBlank(node.path("apartmentCode").asText(null));
            String block = nonBlank(node.path("block").asText(null));
            String gender = nonBlank(node.path("gender").asText(null));
            String email = nonBlank(node.path("email").asText(null));

            if (idCard == null) { boQua(payload, "thieu CCCD"); return; }
            if (gender == null) { boQua(payload, "thieu gioi tinh"); return; }
            if (apartmentCode == null) { boQua(payload, "thieu ma can ho"); return; }

            UUID userId;
            try {
                userId = UUID.fromString(userIdStr);
            } catch (IllegalArgumentException | NullPointerException e) {
                boQua(payload, "userId khong phai UUID hop le");
                return;
            }

            CreateResidentRequest req = new CreateResidentRequest(
                    fullName, block != null ? block : "", apartmentCode,
                    null, email, idCard, gender, "ACTIVE", LocalDate.now(), null);

            residentService.taoTuTaiKhoan(req, userId);
            log.info("Da tao ho so cu dan cho tai khoan {}", userId);
        } catch (Exception e) {
            // Khong nem tiep: mot message hong khong duoc chan ca consumer group.
            log.error("identity.events khong xu ly duoc: {}", payload, e);
            boQua(payload, "loi xu ly: " + e.getClass().getSimpleName());
        }
    }

    private void boQua(String payload, String lyDo) {
        log.warn("Bo qua su kien identity ({}): {}", lyDo, payload);
        dlq.save(new IdentityEventDlq(payload, lyDo));
    }

    /** Tra ve null neu chuoi rong, khoang trang, hoac la chuoi "null" tu Jackson. */
    private static String nonBlank(String s) {
        if (s == null || s.isBlank() || "null".equalsIgnoreCase(s)) return null;
        return s;
    }
}
