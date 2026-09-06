package vn.edu.srp.common.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.event.DomainEvent;

/** Ghi sự kiện vào bảng outbox, cùng transaction với dữ liệu nghiệp vụ (mục 5.5). */
@Component
public class OutboxRecorder {

    private final OutboxRepository repository;
    private final ObjectMapper objectMapper;

    public OutboxRecorder(OutboxRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    // MANDATORY bắt buộc lời gọi phải nằm trong transaction nghiệp vụ đang mở — đó chính là
    // điểm mấu chốt của Transactional Outbox (mục 5.5): dữ liệu nghiệp vụ và bản ghi outbox
    // phải commit chung một lần. Gọi ngoài transaction sẽ ném lỗi ngay, thay vì âm thầm mất
    // bảo đảm này và chỉ lộ ra khi sự kiện biến mất lúc chạy thật.
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(DomainEvent event) {
        String payload;
        try {
            // Mục 5.4: message JSON PHẢI mang schemaVersion vì hệ thống không dùng Schema
            // Registry. Không thể để Jackson tự lấy: schemaVersion() là default method của
            // interface, không phải thành phần của record, nên Jackson bỏ qua — payload gửi
            // đi sẽ thiếu hẳn trường này và consumer v2 không có gì để rẽ nhánh.
            // Vì vậy chèn tay vào cây JSON sau khi serialize.
            ObjectNode node = objectMapper.valueToTree(event);
            node.put("schemaVersion", event.schemaVersion());
            node.put("eventType", event.eventType());
            // `topic` là địa chỉ gửi, không phải nội dung sự kiện — nó đã nằm ở cột `topic`
            // của bảng outbox và ở tên topic Kafka, đưa vào payload chỉ gây trùng lặp.
            node.remove("topic");
            payload = objectMapper.writeValueAsString(node);
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw new IllegalArgumentException("Không serialize được sự kiện: " + event.eventType(), e);
        }
        repository.save(new OutboxEvent(
                event.topic(), event.aggregateId(), event.eventType(), event.schemaVersion(), payload));
    }
}
