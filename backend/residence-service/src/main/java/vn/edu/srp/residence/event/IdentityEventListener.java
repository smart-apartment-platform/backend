package vn.edu.srp.residence.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.event.Topics;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.residence.dto.CreateResidentRequest;

import java.time.LocalDate;
import java.util.UUID;
import vn.edu.srp.residence.service.HouseholdInviteService;
import vn.edu.srp.residence.entity.IdentityEventDlq;
import vn.edu.srp.residence.repository.IdentityEventDlqRepository;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.service.ResidentService;

/**
 * Lắng nghe sự kiện từ identity-service để tự động tạo hồ sơ Resident.
 *
 * <p>Sự kiện thiếu trường bắt buộc KHÔNG được vứt im lặng: tài khoản sẽ không bao giờ
 * có hồ sơ cư dân, và người đó đăng nhập vào chỉ thấy màn hình trống. Ghi vào
 * identity_event_dlq để đối soát.
 */
@Component
public class IdentityEventListener {

    private static final Logger log = LoggerFactory.getLogger(IdentityEventListener.class);
    static final String USER_EMAIL_CHANGED = "UserEmailChangedEvent";

    private final ObjectMapper objectMapper;

    private final ResidentService residentService;
    private final IdentityEventDlqRepository dlq;
    private final HouseholdInviteService invites;

    public IdentityEventListener(ObjectMapper objectMapper, ResidentService residentService,
                                 IdentityEventDlqRepository dlq, HouseholdInviteService invites) {
        this.objectMapper = objectMapper;
        this.residentService = residentService;
        this.dlq = dlq;
        this.invites = invites;
    }

    @KafkaListener(topics = Topics.IDENTITY_EVENTS, groupId = "residence-service")
    @Transactional
    public void handle(String payload) {
        try {
            JsonNode node = objectMapper.readTree(payload);
            String eventType = node.path("eventType").asText();
            if (USER_EMAIL_CHANGED.equals(eventType)) { emailDoi(payload, node); return; }
            if (!"UserRegisteredEvent".equals(eventType)) return;

            String userIdStr = nonBlank(node.path("userId").asText(null));
            String fullName = node.path("fullName").asText(null);
            String idCard = nonBlank(node.path("idCard").asText(null));
            String apartmentCode = nonBlank(node.path("apartmentCode").asText(null));
            String block = nonBlank(node.path("block").asText(null));
            String gender = nonBlank(node.path("gender").asText(null));
            String email = nonBlank(node.path("email").asText(null));
            // Truong moi, tuy chon: su kien cu khong co -> null -> hanh vi cu.
            String inviteCode = nonBlank(node.path("inviteCode").asText(null));

            if (inviteCode != null) {
                UUID userId;
                try {
                    userId = UUID.fromString(userIdStr);
                } catch (IllegalArgumentException | NullPointerException e) {
                    skip(payload, "userId không phải UUID hợp lệ");
                    return;
                }
                // Co ma moi: gan vao ho so CU, khong tao ho so moi. Ma sai -> DLQ, tai
                // khoan van ton tai nhung chua lien ket (ban quan ly xu ly).
                String loi = invites.lienKet(inviteCode, userId, ngay(node.path("ngaySinh").asText(null)));
                if (loi != null) skip(payload, "mã mời không hợp lệ: " + loi);
                return;
            }

            if (idCard == null) { skip(payload, "thiếu CCCD"); return; }
            if (gender == null) { skip(payload, "thiếu giới tính"); return; }
            if (apartmentCode == null) { skip(payload, "thiếu mã căn hộ"); return; }

            UUID userId;
            try {
                userId = UUID.fromString(userIdStr);
            } catch (IllegalArgumentException | NullPointerException e) {
                skip(payload, "userId không phải UUID hợp lệ");
                return;
            }

            CreateResidentRequest req = new CreateResidentRequest(
                    fullName, block != null ? block : "", apartmentCode,
                    null, email, idCard, gender, "ACTIVE", LocalDate.now(), null);

            residentService.createFromAccount(req, userId);
            log.info("Đã tạo hồ sơ cư dân cho tài khoản {}", userId);
        } catch (Exception e) {
            // Không ném tiếp: một message hỏng không được chặn cả consumer group.
            log.error("identity.events không xử lý được: {}", payload, e);
            skip(payload, "lỗi xử lý: " + e.getClass().getSimpleName());
        }
    }

    /**
     * Email tai khoan doi -> dong bo vao ho so co userId do (giong thi khong ghi, khong co ho
     * so thi bo qua — xem ResidentService.syncEmailFromAccount). Khong dung processed_event:
     * su kien khong co id rieng, va ap email la idempotent (giao lai = no-op); khoa chong trung
     * theo userId+email con chan nham chuoi A -> B -> A.
     */
    private void emailDoi(String payload, JsonNode node) {
        UUID userId;
        try {
            userId = UUID.fromString(nonBlank(node.path("userId").asText(null)));
        } catch (IllegalArgumentException | NullPointerException e) {
            skip(payload, "userId không phải UUID hợp lệ");
            return;
        }
        residentService.syncEmailFromAccount(userId, nonBlank(node.path("email").asText(null)));
    }

    private void skip(String payload, String reason) {
        log.warn("Bỏ qua sự kiện identity ({}): {}", reason, payload);
        try {
            dlq.save(new IdentityEventDlq(payload, reason));
        } catch (Exception e) {
            // Ghi DLQ thất bại không được ném tiếp: đây là lưới an toàn cuối cùng của
            // handle(), không còn chỗ nào khác để bắt.
            log.error("Không ghi được DLQ cho sự kiện identity ({}): {}", reason, payload, e);
        }
    }

    private static LocalDate ngay(String s) {
        try {
            return nonBlank(s) == null ? null : LocalDate.parse(s);
        } catch (java.time.format.DateTimeParseException e) {
            return null;
        }
    }

    /** Tra ve null neu chuoi rong, khoang trang, hoac la chuoi "null" tu Jackson. */
    private static String nonBlank(String s) {
        if (s == null || s.isBlank() || "null".equalsIgnoreCase(s)) return null;
        return s;
    }
}
