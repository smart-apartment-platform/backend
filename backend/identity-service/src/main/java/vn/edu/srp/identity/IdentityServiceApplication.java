package vn.edu.srp.identity;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import org.springframework.context.annotation.ComponentScan;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import vn.edu.srp.identity.service.AccountMailer;

/**
 * identity-service (mục 4.1): đăng nhập, người dùng, vai trò, RBAC, phát hành JWT.
 * Quét cả common-lib để lấy OutboxPublisher.
 */
@SpringBootApplication
@ComponentScan("vn.edu.srp")
@EntityScan("vn.edu.srp")
@EnableJpaRepositories("vn.edu.srp")
@EnableScheduling
@org.springframework.scheduling.annotation.EnableAsync   // email gui bat dong bo (AccountMailer)
public class IdentityServiceApplication {

    /** Dong ho dung chung cho khoa dang nhap / token dat lai mat khau — test thay bang dong ho gia. */
    @org.springframework.context.annotation.Bean
    java.time.Clock clock() {
        return java.time.Clock.systemUTC();
    }

    public static void main(String[] args) {
        SpringApplication.run(IdentityServiceApplication.class, args);
    }
}
