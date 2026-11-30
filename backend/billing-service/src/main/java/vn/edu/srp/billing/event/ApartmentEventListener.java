package vn.edu.srp.billing.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.event.Topics;
import vn.edu.srp.billing.entity.ApartmentRead;
import vn.edu.srp.billing.repository.ApartmentReadRepository;

/** Consumer dau tien cua he thong: dung ban doc cuc bo danh muc can ho tu apartment.events. */
@Component
public class ApartmentEventListener {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ApartmentEventListener.class);

    private final ApartmentReadRepository repo;
    private final ObjectMapper json;

    ApartmentEventListener(ApartmentReadRepository repo, ObjectMapper json) {
        this.repo = repo; this.json = json;
    }

    @KafkaListener(topics = Topics.APARTMENT_EVENTS, groupId = "billing-service")
    @Transactional
    public void onMessage(String message) {
        try {
            JsonNode root = json.readTree(message);
            JsonNode d = root.path("data");
            String code = d.path("code").asText(null);
            if (code == null) return;
            String eventType = root.path("eventType").asText("");
            if (eventType.endsWith("deleted")) { repo.deleteById(code); return; }

            String status = d.path("status").asText("VACANT");
            long fee = d.path("monthlyFee").asLong(0);
            String block = code.contains("-") ? code.substring(0, code.indexOf('-')) : null;

            ApartmentRead a = repo.findById(code).orElse(null);
            if (a == null) {
                repo.save(new ApartmentRead(code, block, fee, status));
            } else {
                a.apply(block, fee, status);
                repo.save(a);
            }
        } catch (Exception e) {
            // Khong nem tiep: mot message hong khong duoc chan ca consumer group.
            // Ghi log de truy vet (dung logger cua service, khong hardcode System.out).
            log.error("apartment.events khong xu ly duoc, bo qua: {}", message, e);
        }
    }
}
