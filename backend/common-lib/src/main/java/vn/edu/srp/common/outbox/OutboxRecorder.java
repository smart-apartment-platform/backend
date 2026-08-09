package vn.edu.srp.common.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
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
            payload = objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Không serialize được sự kiện: " + event.eventType(), e);
        }
        repository.save(new OutboxEvent(
                event.topic(), event.aggregateId(), event.eventType(), event.schemaVersion(), payload));
    }
}
