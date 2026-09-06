package vn.edu.srp.residence;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import vn.edu.srp.common.event.Topics;
import vn.edu.srp.residence.dto.CreateResidentRequest;

import java.util.UUID;

/**
 * Lắng nghe sự kiện từ identity-service để tự động tạo hồ sơ Resident.
 */
@Component
public class IdentityEventListener {

    private static final Logger log = LoggerFactory.getLogger(IdentityEventListener.class);

    private final ObjectMapper objectMapper;
    private final ResidentService residentService;

    public IdentityEventListener(ObjectMapper objectMapper, ResidentService residentService) {
        this.objectMapper = objectMapper;
        this.residentService = residentService;
    }

    @KafkaListener(topics = Topics.IDENTITY_EVENTS, groupId = "residence-service")
    public void handle(String payload) {
        try {
            JsonNode node = objectMapper.readTree(payload);
            String eventType = node.path("eventType").asText();

            if ("UserRegisteredEvent".equals(eventType)) {
                String userIdStr = node.path("userId").asText();
                String fullName = node.path("fullName").asText();
                String idCard = node.path("idCard").asText();
                String apartmentCode = node.path("apartmentCode").asText();
                String block = node.path("block").asText();
                String gender = node.path("gender").asText();
                String email = node.path("email").asText(null);
                
                if (email != null && email.isBlank()) {
                    email = null;
                }

                if (idCard == null || idCard.isBlank()) {
                    log.warn("Bỏ qua tạo Resident do thiếu CCCD cho user: {}", userIdStr);
                    return;
                }

                log.info("Tự động tạo hồ sơ Resident cho user: {}", userIdStr);
                
                CreateResidentRequest req = new CreateResidentRequest(
                        fullName,
                        block,
                        apartmentCode,
                        null,
                        email,
                        idCard,
                        gender,
                        "ACTIVE",
                        java.time.LocalDate.now(),
                        null
                );
                
                // UUID id = UUID.fromString(userIdStr);
                residentService.create(req);
            }
        } catch (Exception e) {
            log.error("Lỗi xử lý sự kiện identity: {}", payload, e);
        }
    }
}
