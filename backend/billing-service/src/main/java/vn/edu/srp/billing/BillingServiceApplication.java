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
 *
 * CẢNH BÁO: dịch vụ này có cả JPA lẫn MongoDB trên classpath (mục 6.2 + 6.4).
 * @EnableJpaRepositories("vn.edu.srp") quét toàn bộ cây gói nên khi tuần sau thêm repository Mongo
 * đầu tiên, Spring Data sẽ hiểu nhầm nó là repository JPA và fail lúc khởi động.
 * TODO tuần 3-5: tách package (ví dụ ...billing.jpa / ...billing.mongo) rồi thu hẹp basePackages
 * của @EnableJpaRepositories và thêm @EnableMongoRepositories tương ứng.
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
