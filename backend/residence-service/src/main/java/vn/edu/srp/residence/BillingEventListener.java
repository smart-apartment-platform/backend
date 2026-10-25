package vn.edu.srp.residence;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.event.Topics;

import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Lang nghe billing.events de bao cu dan ve hoa don: phat hanh, sap den han, qua han.
 * Thong bao gui ca can (PERSONAL, user_id NULL, apartment_code) — moi thanh vien co tai khoan deu thay.
 *
 * <p>Chong trung bang processed_event (V31), khoa "<eventType>:<invoiceId>" (payload outbox khong
 * mang id rieng); rieng invoice.due_soon them ":<dueDate>" vi doi han thi billing nhac lai.
 * Thong bao va processed_event ghi CUNG transaction: loi DB khi commit thi ca hai rollback,
 * offset khong duoc commit va Kafka giao lai — lan sau chua co processed_event nen xu ly lai,
 * khong mat thong bao va khong tao trung.
 * Event thieu truong hoac JSON hong chi ghi log roi bo qua: residence chua co DLQ cho billing,
 * va mat thong bao khong mat du lieu — hoa don van nam ben billing.
 */
@Component
public class BillingEventListener {

    private static final Logger log = LoggerFactory.getLogger(BillingEventListener.class);
    private static final DateTimeFormatter NGAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final ObjectMapper objectMapper;
    private final ResidentNotificationRepository notifications;
    private final ProcessedEventRepository processed;

    public BillingEventListener(ObjectMapper objectMapper, ResidentNotificationRepository notifications,
                                ProcessedEventRepository processed) {
        this.objectMapper = objectMapper;
        this.notifications = notifications;
        this.processed = processed;
    }

    // earliest rieng cho listener nay: group residence-service chua co offset tren billing.events,
    // mac dinh "latest" se bo qua moi event billing phat truoc lan dau residence chay ban nay
    // (outbox gui ngay, residence co the khoi dong sau). Dat o day, khong dat chung cho
    // IdentityEventListener.
    @KafkaListener(topics = Topics.BILLING_EVENTS, groupId = "residence-service",
            properties = "auto.offset.reset=earliest")
    @Transactional
    public void handle(String payload) {
        try {
            JsonNode node = objectMapper.readTree(payload);
            String eventType = node.path("eventType").asText("");
            if (!eventType.equals("invoice.issued") && !eventType.equals("invoice.due_soon")
                    && !eventType.equals("invoice.overdue")) return;

            JsonNode data = node.path("data");
            String invoiceId = nonBlank(data.path("invoiceId").asText(null));
            String apartmentCode = nonBlank(data.path("apartmentCode").asText(null));
            if (invoiceId == null || apartmentCode == null) {
                log.warn("Bo qua su kien billing thieu invoiceId/apartmentCode: {}", payload);
                return;
            }

            String dueDate = nonBlank(data.path("dueDate").asText(null));
            String eventId = eventType + ":" + invoiceId
                    + ("invoice.due_soon".equals(eventType) && dueDate != null ? ":" + dueDate : "");
            if (processed.existsById(eventId)) {
                log.debug("Bo qua su kien billing lap {}", eventId);
                return;
            }

            String ky = kyHienThi(nonBlank(data.path("period").asText(null)));
            String tien = tien(data.path("amount").asLong(0));
            String han = ngay(dueDate);
            String hanText = han == null ? "" : ", hạn thanh toán " + han;

            String title;
            String content;
            switch (eventType) {
                case "invoice.issued" -> {
                    title = "Hóa đơn kỳ " + ky;
                    content = "Căn " + apartmentCode + " có hóa đơn kỳ " + ky + ": " + tien + hanText + ".";
                }
                case "invoice.due_soon" -> {
                    title = "Hóa đơn kỳ " + ky + " sắp đến hạn";
                    content = "Hóa đơn kỳ " + ky + " của căn " + apartmentCode + " (" + tien + ") sắp đến hạn"
                            + (han == null ? "" : " vào ngày " + han) + ". Vui lòng thanh toán đúng hạn.";
                }
                default -> {
                    title = "Hóa đơn kỳ " + ky + " đã quá hạn";
                    content = "Hóa đơn kỳ " + ky + " của căn " + apartmentCode + " (" + tien + ") đã quá hạn"
                            + (han == null ? "" : " (hạn " + han + ")") + ". Vui lòng thanh toán sớm.";
                }
            }
            notifications.save(new ResidentNotification("PERSONAL", null, apartmentCode, title, content, "HOA_DON"));
            processed.save(new ProcessedEvent(eventId));
        } catch (Exception e) {
            // Khong nem tiep: mot message hong khong duoc chan ca consumer group. (Loi luc commit
            // transaction van nem ra container va Kafka giao lai — xem javadoc.)
            log.error("billing.events khong xu ly duoc: {}", payload, e);
        }
    }

    private static String kyHienThi(String period) {
        if (period == null) return "";
        return period.matches("\\d{4}-\\d{2}") ? period.substring(5) + "/" + period.substring(0, 4) : period;
    }

    private static String ngay(String iso) {
        if (iso == null) return null;
        try {
            return LocalDate.parse(iso).format(NGAY);
        } catch (Exception e) {
            return null;
        }
    }

    private static String tien(long vnd) {
        return NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(vnd) + " đ";
    }

    private static String nonBlank(String s) {
        if (s == null || s.isBlank() || "null".equalsIgnoreCase(s)) return null;
        return s;
    }
}
