package vn.edu.srp.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.ReactiveMongoTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest
class ApiGatewayApplicationTests {

    /** Khong cham Mongo dev that (tao index audit_log luc khoi dong). */
    @MockitoBean
    ReactiveMongoTemplate mongo;

    /** Kiểm tra context nạp được và cấu hình route parse đúng. */
    @Test
    void contextLoads() {
    }
}
