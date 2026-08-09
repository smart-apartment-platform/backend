package vn.edu.srp.residence;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * residence-service (mục 4.1): cư dân, căn hộ, phương tiện, khách thăm.
 *
 * Mở rộng phạm vi quét từ vn.edu.srp.residence lên vn.edu.srp để nhận các bean
 * Transactional Outbox nằm trong common-lib (vn.edu.srp.common.outbox — mục 5.5):
 * scanBasePackages → OutboxRecorder/OutboxPublisher, @EntityScan → OutboxEvent,
 * @EnableJpaRepositories → OutboxRepository.
 * @EnableScheduling để OutboxPublisher chạy vòng lặp đẩy sự kiện lên Kafka.
 */
@SpringBootApplication(scanBasePackages = "vn.edu.srp")
@EntityScan("vn.edu.srp")
@EnableJpaRepositories("vn.edu.srp")
@EnableScheduling
public class ResidenceServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(ResidenceServiceApplication.class, args);
    }
}
