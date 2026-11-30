package vn.edu.srp.access.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.event.Topics;

import java.time.Instant;
import java.util.Locale;
import java.util.Set;
import vn.edu.srp.access.entity.BillingOverdueRead;
import vn.edu.srp.access.repository.BillingOverdueReadRepository;

/**
 * Duy tri read model cong no cho luong kiem tra xe.
 *
 * <p>Billing van la nguon chan ly; access chi nhan event de quyet dinh nhanh tai cong,
 * khong goi dong bo sang billing/residence trong luong quet. Consumer giao it nhat mot
 * lan nen upsert theo invoiceId va thao tac xoa khi thanh toan/huy la idempotent.
 */
@Component
public class BillingEventListener {

    private static final Logger log = LoggerFactory.getLogger(BillingEventListener.class);
    private static final Set<String> OVERDUE_EVENTS = Set.of("invoice.overdue", "invoice.overdue_reminder");

    private final BillingOverdueReadRepository repo;
    private final ObjectMapper json;

    BillingEventListener(BillingOverdueReadRepository repo, ObjectMapper json) {
        this.repo = repo;
        this.json = json;
    }

    @KafkaListener(topics = Topics.BILLING_EVENTS, groupId = "access-service")
    @Transactional
    public void onMessage(String message) {
        try {
            JsonNode root = json.readTree(message);
            String eventType = root.path("eventType").asText("");
            JsonNode data = root.path("data");
            String invoiceId = text(data, "invoiceId");
            if (invoiceId == null) invoiceId = text(root, "aggregateId");

            if (invoiceId == null) {
                log.warn("billing.events bo qua message thieu invoiceId: eventType={}", eventType);
                return;
            }

            String status = upper(text(data, "status"));
            if (OVERDUE_EVENTS.contains(eventType) || "OVERDUE".equals(status)) {
                String apartmentCode = text(data, "apartmentCode");
                if (apartmentCode == null) {
                    log.warn("billing.events bo qua hoa don qua han thieu apartmentCode: invoiceId={}", invoiceId);
                    return;
                }
                String period = text(data, "period");
                BillingOverdueRead row = repo.findById(invoiceId).orElse(null);
                if (row == null) {
                    repo.save(new BillingOverdueRead(invoiceId, apartmentCode, period, Instant.now()));
                } else {
                    row.refresh(apartmentCode, period, Instant.now());
                    repo.save(row);
                }
                return;
            }

            // payment.received chi mo lai khi billing da chot PAID; invoice.cancelled
            // cung khong duoc tiep tuc giu quyen chan xe cua can ho.
            if (("payment.received".equals(eventType) && "PAID".equals(status))
                    || "invoice.cancelled".equals(eventType) || "CANCELLED".equals(status)) {
                repo.deleteById(invoiceId);
            }
        } catch (Exception error) {
            // Mot message loi khong duoc lam dung ca consumer group.
            log.error("billing.events khong xu ly duoc, bo qua message", error);
        }
    }

    private static String text(JsonNode node, String field) {
        String value = node.path(field).asText(null);
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String upper(String value) {
        return value == null ? null : value.toUpperCase(Locale.ROOT);
    }
}
