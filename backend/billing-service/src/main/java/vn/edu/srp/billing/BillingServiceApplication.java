package vn.edu.srp.billing;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * billing-service (mục 4.1): hóa đơn dịch vụ, thanh toán, công nợ, doanh thu.
 *
 * Phạm vi quét mở rộng lên "vn.edu.srp" (thay vì mặc định "vn.edu.srp.billing") để nhận
 * bean/entity/repository outbox nằm trong common-lib — gói vn.edu.srp.common (mục 5.5).
 * @EnableScheduling cần cho OutboxPublisher chạy nền đẩy sự kiện lên Kafka (mục 5.5).
 */
@SpringBootApplication(scanBasePackages = "vn.edu.srp")
@EntityScan("vn.edu.srp")
@EnableJpaRepositories("vn.edu.srp")
@EnableScheduling
@ConfigurationPropertiesScan
public class BillingServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(BillingServiceApplication.class, args);
    }
}
