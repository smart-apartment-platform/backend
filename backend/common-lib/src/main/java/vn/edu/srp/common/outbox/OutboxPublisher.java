package vn.edu.srp.common.outbox;

import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Tiến trình nền đẩy sự kiện từ bảng outbox lên Kafka (mục 5.5). */
@Component
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final OutboxRepository repository;
    private final KafkaTemplate<String, String> kafkaTemplate;

    public OutboxPublisher(OutboxRepository repository, KafkaTemplate<String, String> kafkaTemplate) {
        this.repository = repository;
        this.kafkaTemplate = kafkaTemplate;
    }

    @Scheduled(fixedDelayString = "${srp.outbox.poll-interval-ms:1000}")
    @Transactional
    public void publishPending() {
        for (OutboxEvent event : repository.findTop100ByPublishedAtIsNullOrderByCreatedAtAsc()) {
            try {
                kafkaTemplate.send(event.getTopic(), event.getAggregateId(), event.getPayload()).get();
            } catch (Exception e) {
                // Dừng cả lô để không đánh dấu đã gửi những bản ghi phía sau và không đảo thứ tự
                // sự kiện; lần poll sau sẽ thử lại đúng từ bản ghi này.
                log.warn("Gửi outbox thất bại, dừng lô tại id={}", event.getId(), e);
                return;
            }
            event.markPublished(Instant.now());
        }
    }
}
