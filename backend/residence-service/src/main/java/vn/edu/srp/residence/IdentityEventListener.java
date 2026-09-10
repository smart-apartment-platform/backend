package vn.edu.srp.residence;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.event.Topics;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Lang nghe su kien tu identity-service de tu dong tao ho so Resident.
 *
 * <p>Khi Admin tao tai khoan co vai tro RESIDENT, identity-service phat su kien
 * {@code UserRegisteredEvent} len Kafka. Service nay bat va tao ban ghi Resident voi:
 * <ul>
 *   <li>{@code userId} = ID tai khoan AppUser (de cu dan tim ban ghi cua minh qua /me)</li>
 *   <li>{@code verificationStatus} = NOT_VERIFIED (mac dinh — cu dan chua xac thuc CCCD)</li>
 * </ul>
 *
 * <p>Khac voi phien ban cu: thao tac INSERT truc tiep vao ResidentRepository thay vi
 * goi ResidentService.create(), vi muon luu them truong {@code userId} trong cung
 * mot buoc ma khong phan ra hai transaction.
 */
@Component
public class IdentityEventListener {

    private static final Logger log = LoggerFactory.getLogger(IdentityEventListener.class);

    private final ObjectMapper objectMapper;
    private final ResidentRepository residentRepository;
    private final ApartmentRepository apartmentRepository;
    private final OutboxRecorder outbox;

    public IdentityEventListener(ObjectMapper objectMapper,
                                 ResidentRepository residentRepository,
                                 ApartmentRepository apartmentRepository,
                                 OutboxRecorder outbox) {
        this.objectMapper = objectMapper;
        this.residentRepository = residentRepository;
        this.apartmentRepository = apartmentRepository;
        this.outbox = outbox;
    }

    @KafkaListener(topics = Topics.IDENTITY_EVENTS, groupId = "residence-service")
    @Transactional
    public void handle(String payload) {
        try {
            JsonNode node = objectMapper.readTree(payload);
            String eventType = node.path("eventType").asText();

            if (!"UserRegisteredEvent".equals(eventType)) {
                return; // Bo qua cac su kien khac
            }

            String userIdStr     = node.path("userId").asText(null);
            String fullName      = node.path("fullName").asText(null);
            String idCard        = nonBlank(node.path("idCard").asText(null));
            String apartmentCode = nonBlank(node.path("apartmentCode").asText(null));
            String block         = nonBlank(node.path("block").asText(null));
            String gender        = nonBlank(node.path("gender").asText(null));
            String email         = nonBlank(node.path("email").asText(null));

            // Kiem tra cac truong bat buoc
            if (idCard == null) {
                log.warn("Bo qua tao Resident do thieu CCCD cho user: {}", userIdStr);
                return;
            }
            if (gender == null) {
                log.warn("Bo qua tao Resident do thieu gioi tinh cho user: {}", userIdStr);
                return;
            }
            if (apartmentCode == null) {
                log.warn("Bo qua tao Resident do thieu ma can ho cho user: {}", userIdStr);
                return;
            }

            // Tranh tao trung lap: CCCD da ton tai thi bo qua (idempotent)
            if (residentRepository.existsByIdCard(idCard)) {
                log.warn("CCCD {} da co trong danh ba — bo qua tao Resident cho user {}", idCard, userIdStr);
                return;
            }

            // Kiem tra can ho (phai co trong danh muc)
            if (!apartmentRepository.existsByCode(apartmentCode)) {
                log.warn("Can ho {} chua co trong danh muc — bo qua tao Resident cho user {}", apartmentCode, userIdStr);
                return;
            }

            log.info("Tu dong tao ho so Resident cho user: {}", userIdStr);

            // Tao Resident moi, verificationStatus = NOT_VERIFIED (mac dinh trong constructor)
            Resident resident = new Resident(
                    fullName,
                    block != null ? block : "",
                    apartmentCode,
                    null,           // phone — chua co khi Admin tao tai khoan
                    email,
                    idCard,
                    gender,
                    "ACTIVE",
                    LocalDate.now(),
                    null            // avatarUrl
            );

            // Lien ket voi tai khoan AppUser — la dieu kien de cu dan goi duoc /residents/me
            if (userIdStr != null && !userIdStr.isBlank()) {
                try {
                    resident.setUserId(UUID.fromString(userIdStr));
                } catch (IllegalArgumentException e) {
                    log.warn("userId khong phai UUID hop le: {}", userIdStr);
                    // Van tiep tuc tao Resident, chi la khong co lien ket userId
                }
            }

            Resident saved = residentRepository.save(resident);

            // Ghi su kien Outbox cung transaction (Outbox Pattern muc 5.5)
            outbox.record(ResidentEvent.daTao(saved));

            log.info("Da tao Resident id={}, userId={}, verificationStatus={}",
                    saved.getId(), saved.getUserId(), saved.getVerificationStatus());

        } catch (Exception e) {
            log.error("Loi xu ly su kien identity: {}", payload, e);
        }
    }

    /** Tra ve null neu chuoi rong, khoang trang, hoac la chuoi "null" tu Jackson. */
    private static String nonBlank(String s) {
        if (s == null || s.isBlank() || "null".equalsIgnoreCase(s)) return null;
        return s;
    }
}
