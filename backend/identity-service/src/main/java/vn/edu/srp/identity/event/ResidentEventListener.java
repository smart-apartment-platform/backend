package vn.edu.srp.identity.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.event.Topics;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.util.Optional;
import java.util.UUID;
import vn.edu.srp.identity.entity.AppUser;
import vn.edu.srp.identity.repository.AppUserRepository;
import vn.edu.srp.identity.service.EmailSync;

/**
 * Dong bo email residence -> identity: chi xu ly {@code resident.email_changed}
 * ({@code data.userId}, {@code data.email}), bo qua moi eventType khac.
 *
 * <p>Email giong email tai khoan (khong phan biet hoa thuong) thi khong lam gi — day la
 * diem chan vong lap: identity doi email -> UserEmailChangedEvent -> residence doi ho so ->
 * resident.email_changed quay ve day voi email bang nhau va dung. Email da thuoc tai khoan
 * khac (cot UNIQUE) thi KHONG doi, chi log warn. Message hong cung chi log: khong nem de
 * khong chan ca consumer group.
 */
@Component
public class ResidentEventListener {

    static final String EMAIL_CHANGED = "resident.email_changed";

    private static final Logger log = LoggerFactory.getLogger(ResidentEventListener.class);

    private final ObjectMapper objectMapper;
    private final AppUserRepository users;
    private final OutboxRecorder outbox;

    public ResidentEventListener(ObjectMapper objectMapper, AppUserRepository users, OutboxRecorder outbox) {
        this.objectMapper = objectMapper;
        this.users = users;
        this.outbox = outbox;
    }

    @KafkaListener(topics = Topics.RESIDENT_EVENTS, groupId = "identity-service")
    @Transactional
    public void handle(String payload) {
        JsonNode node;
        try {
            node = objectMapper.readTree(payload);
        } catch (Exception e) {
            log.warn("resident.events: bo qua message khong phai JSON: {}", payload);
            return;
        }
        if (node == null || !EMAIL_CHANGED.equals(node.path("eventType").asText())) return;

        JsonNode data = node.path("data");
        UUID userId = parseUuid(text(data.path("userId")));
        if (userId == null) return;   // ho so cu dan chua lien ket tai khoan
        Optional<AppUser> found = users.findById(userId);
        if (found.isEmpty()) {
            log.warn("resident.email_changed: khong co tai khoan {} — bo qua", userId);
            return;
        }
        AppUser user = found.get();
        String email = EmailSync.normalize(text(data.path("email")));
        if (EmailSync.same(user.getEmail(), email)) return;

        if (email != null) {
            Optional<AppUser> owner = users.findFirstByEmailIgnoreCase(email);
            if (owner.isPresent() && !owner.get().getId().equals(user.getId())) {
                log.warn("resident.email_changed: email {} da thuoc tai khoan {} — KHONG doi email tai khoan {} "
                                + "(residentId={})", email, owner.get().getId(), userId,
                        text(data.path("residentId")));
                return;
            }
        }
        EmailSync.apply(user, email, outbox);
        log.info("Dong bo email tu ho so cu dan sang tai khoan {}", userId);
    }

    private static String text(JsonNode n) {
        return n == null || n.isNull() || n.isMissingNode() ? null : n.asText();
    }

    private static UUID parseUuid(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return UUID.fromString(s.trim());
        } catch (IllegalArgumentException e) {
            log.warn("resident.email_changed: userId khong phai UUID: {}", s);
            return null;
        }
    }
}
