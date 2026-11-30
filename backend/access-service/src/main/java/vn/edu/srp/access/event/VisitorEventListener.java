package vn.edu.srp.access.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.event.Topics;

import java.time.Instant;
import vn.edu.srp.access.entity.VisitorRead;
import vn.edu.srp.access.repository.VisitorReadRepository;

/**
 * Dung ban doc cuc bo visitor_read tu visitor.events (spec muc 3.2, 5.2), de cong doi chieu
 * ma khach ma KHONG goi mang sang residence-service. Cung khuon ApartmentEventListener ben
 * billing-service: doc JsonNode tay, upsert theo khoa nghiep vu, nuot loi co ghi log kem
 * nguyen van message de truy vet. Moi su kien mang `status`; listener chi upsert (spec 2026-10-02 muc 4.3).
 */
@Component
public class VisitorEventListener {

    private static final org.slf4j.Logger log =
            org.slf4j.LoggerFactory.getLogger(VisitorEventListener.class);

    private final VisitorReadRepository repo;
    private final ObjectMapper json;

    VisitorEventListener(VisitorReadRepository repo, ObjectMapper json) {
        this.repo = repo; this.json = json;
    }

    private String describe(String message) {
        try {
            JsonNode root = json.readTree(message);
            return "eventType=" + root.path("eventType").asText("?") + " aggregateId=" + root.path("aggregateId").asText("?");
        } catch (Exception ignored) {
            return "(payload khong doc duoc)";
        }
    }

    @KafkaListener(topics = Topics.VISITOR_EVENTS, groupId = "access-service")
    @Transactional
    public void onMessage(String message) {
        try {
            JsonNode root = json.readTree(message);
            JsonNode d = root.path("data");
            String code = d.path("code").asText(null);
            if (code == null) return;

            String eventType = root.path("eventType").asText("");
            // Ban tin truoc khi co buoc duyet khong mang status: invited nghia la co hieu luc
            // ngay, cancelled nghia la da huy.
            String status = d.path("status").asText(null);
            if (status == null) {
                status = "visitor.cancelled".equals(eventType) ? "DA_HUY" : "HIEU_LUC";
            }

            String fullName = d.path("fullName").asText(null);
            String apartmentCode = d.path("apartmentCode").asText(null);
            String plateNumber = d.path("plateNumber").asText(null);
            Instant validFrom = Instant.parse(d.path("validFrom").asText());
            Instant validTo = Instant.parse(d.path("validTo").asText());

            // Event cu khong co 2 truong nay -> khong qua dem.
            boolean overnight = d.path("quaDem").asBoolean(false);
            String guestIdCard = d.path("cccdKhach").asText(null);

            // Moi su kien mang du summary nen chi can upsert — ke ca visitor.cancelled cho mot
            // ma chua tung thay (truoc day phai bo qua vi payload thieu ho_ten/apartment_code).
            VisitorRead vr = repo.findById(code).orElse(null);
            if (vr == null) {
                repo.save(new VisitorRead(code, fullName, apartmentCode, plateNumber, validFrom, validTo, status,
                        overnight, guestIdCard));
            } else {
                vr.apply(fullName, apartmentCode, plateNumber, validFrom, validTo, status, overnight, guestIdCard);
                repo.save(vr);
            }
        } catch (Exception e) {
            // Mot message hong khong duoc chan ca consumer group.
            // Khong in payload: co the mang CCCD khach. Chi eventType + aggregateId de truy vet.
            log.error("visitor.events khong xu ly duoc, bo qua: {}", describe(message), e);
        }
    }
}
