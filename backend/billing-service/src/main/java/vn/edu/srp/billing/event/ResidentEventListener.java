package vn.edu.srp.billing.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.event.Topics;

import java.util.UUID;
import vn.edu.srp.billing.entity.ResidentRead;
import vn.edu.srp.billing.repository.ResidentReadRepository;

/** Dung ban doc cuc bo tai khoan -> can ho tu resident.events. Cung khuon ApartmentEventListener. */
@Component
public class ResidentEventListener {

    private static final org.slf4j.Logger log =
            org.slf4j.LoggerFactory.getLogger(ResidentEventListener.class);

    private final ResidentReadRepository repo;
    private final ObjectMapper json;

    ResidentEventListener(ResidentReadRepository repo, ObjectMapper json) {
        this.repo = repo; this.json = json;
    }

    @KafkaListener(topics = Topics.RESIDENT_EVENTS, groupId = "billing-service")
    @Transactional
    public void onMessage(String message) {
        try {
            JsonNode root = json.readTree(message);
            JsonNode d = root.path("data");

            String userIdStr = d.path("userId").asText(null);
            // Ho so do quan tri tao tay khong co tai khoan gan kem — khong co gi de tra cuu.
            if (userIdStr == null || userIdStr.isBlank() || "null".equalsIgnoreCase(userIdStr)) return;
            UUID userId = UUID.fromString(userIdStr);

            if (root.path("eventType").asText("").endsWith("deleted")) {
                // Kafka giao at-least-once: resident.deleted lap lai (hoac den truoc
                // registered tuong ung) la binh thuong, khong phai message hong.
                // Xoa phai idempotent, khong duoc coi day la loi.
                if (repo.existsById(userId)) {
                    repo.deleteById(userId);
                } else {
                    log.debug("resident.deleted: khong co ban ghi voi userId={}, bo qua "
                            + "(co the da xoa truoc do)", userId);
                }
                return;
            }

            // resident.email_changed (va cac su kien rieng le khac) khong mang can ho: coi la
            // ban day du thi ghi de apartment_code thanh rong, cu dan mat het hoa don.
            if (!d.hasNonNull("apartmentCode")) return;

            UUID residentId = UUID.fromString(d.path("residentId").asText());
            String apartmentCode = d.path("apartmentCode").asText();
            String fullName = d.path("fullName").asText(null);
            String status = d.path("status").asText("ACTIVE");

            ResidentRead r = repo.findById(userId).orElse(null);
            if (r == null) {
                repo.save(new ResidentRead(userId, residentId, apartmentCode, fullName, status));
            } else {
                r.apply(residentId, apartmentCode, fullName, status);
                repo.save(r);
            }
        } catch (Exception e) {
            // Mot message hong khong duoc chan ca consumer group.
            log.error("resident.events khong xu ly duoc, bo qua: {}", message, e);
        }
    }
}
