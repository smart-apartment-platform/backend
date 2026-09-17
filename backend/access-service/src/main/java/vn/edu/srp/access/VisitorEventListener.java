package vn.edu.srp.access;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.event.Topics;

import java.time.Instant;

/**
 * Dung ban doc cuc bo visitor_read tu visitor.events (spec muc 3.2, 5.2), de cong doi chieu
 * ma khach ma KHONG goi mang sang residence-service. Cung khuon ApartmentEventListener ben
 * billing-service: doc JsonNode tay, upsert theo khoa nghiep vu, nuot loi co ghi log kem
 * nguyen van message de truy vet.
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

    @KafkaListener(topics = Topics.VISITOR_EVENTS, groupId = "access-service")
    @Transactional
    public void onMessage(String message) {
        try {
            JsonNode root = json.readTree(message);
            JsonNode d = root.path("data");
            String code = d.path("code").asText(null);
            if (code == null) return;

            if ("visitor.cancelled".equals(root.path("eventType").asText(""))) {
                // Khong tung thay ma nay: co the Kafka giao lech thu tu (hiem, vi cung mot
                // luot tham dung chung aggregateId lam khoa phan vung nen giu dung thu tu),
                // hoac consumer nay moi khoi dong va bo lo visitor.invited truoc do trong
                // lich su topic (auto-offset-reset khong phai luon la earliest o moi moi
                // truong). KHONG the tao hang moi voi da_huy=true vi thieu ho_ten/apartment_code
                // (NOT NULL) ma su kien cancelled khong mang du. Bo qua va cho visitor.invited
                // den sau tu bu; neu no khong bao gio den thi ma nay khong ton tai trong ban
                // doc — dung voi thuc te la bao ve chua tung thay ma nay.
                repo.findById(code).ifPresent(vr -> { vr.markCancelled(); repo.save(vr); });
                return;
            }

            String fullName = d.path("fullName").asText(null);
            String apartmentCode = d.path("apartmentCode").asText(null);
            String plateNumber = d.path("plateNumber").asText(null);
            Instant validFrom = Instant.parse(d.path("validFrom").asText());
            Instant validTo = Instant.parse(d.path("validTo").asText());

            VisitorRead vr = repo.findById(code).orElse(null);
            if (vr == null) {
                repo.save(new VisitorRead(code, fullName, apartmentCode, plateNumber, validFrom, validTo));
            } else {
                // Kafka giao it nhat mot lan: visitor.invited lap lai cung ma phai cap nhat,
                // khong duoc nem loi khoa trung hay tao them hang.
                vr.apply(fullName, apartmentCode, plateNumber, validFrom, validTo);
                repo.save(vr);
            }
        } catch (Exception e) {
            // Mot message hong khong duoc chan ca consumer group.
            log.error("visitor.events khong xu ly duoc, bo qua: {}", message, e);
        }
    }
}
