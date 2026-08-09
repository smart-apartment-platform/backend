package vn.edu.srp.identity;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * identity-service (mục 4.1): đăng nhập, người dùng, vai trò, RBAC, phát hành JWT.
 * Không phụ thuộc common-lib nên giữ phạm vi quét mặc định (vn.edu.srp.identity).
 */
@SpringBootApplication
public class IdentityServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(IdentityServiceApplication.class, args);
    }
}
