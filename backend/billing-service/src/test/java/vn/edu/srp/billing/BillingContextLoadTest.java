package vn.edu.srp.billing;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import vn.edu.srp.common.outbox.OutboxPublisher;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Nap TOAN BO context that cua billing-service.
 *
 * <p>Vi sao can: truoc test nay, ca 134 test cua module deu dung bean bang {@code new} hoac chi
 * nap mot lat ({@code @DataJpaTest} cho JPA, {@code @WebMvcTest(InvoiceController.class)} cho web).
 * Khong test nao bat duoc ba loai hong CHET NGUOI luc khoi dong: vong phu thuoc constructor,
 * context khong dung duoc, va endpoint khong duoc dang ky request mapping. Lap luan "tach
 * {@link CuDanPaymentService} ra bean rieng de tranh vong phu thuoc PaymentService ->
 * MoMoCheckoutService -> PaymentService" vi the chi la lap luan. Test nay bien no thanh bang chung:
 * neu ai do noi lai vong do, context khong refresh duoc va test nay DO.
 *
 * <p>Chay tren Postgres THAT (khuon mau {@code TEST_DB_URL} giong {@link MoMoCheckoutPersistenceTest}):
 * context day du co DataSource + Flyway + JPA {@code ddl-auto: validate}, khong the thay bang H2.
 */
@SpringBootTest
class BillingContextLoadTest {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        String url = System.getenv().getOrDefault("TEST_DB_URL", "jdbc:postgresql://localhost:55432/srp");
        String user = System.getenv().getOrDefault("TEST_DB_USER", "billing_user");
        String pass = System.getenv().getOrDefault("TEST_DB_PASSWORD", "billing_dev");
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> user);
        registry.add("spring.datasource.password", () -> pass);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.schemas", () -> "billing");
        registry.add("spring.flyway.default-schema", () -> "billing");
        registry.add("spring.flyway.create-schemas", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> "billing");
        // Bean listener VAN duoc tao (nen van bat duoc loi cau hinh cua chung); chi container la
        // khong khoi dong, de test khong doi mot broker Kafka ma CI khong dung.
        registry.add("spring.kafka.listener.auto-startup", () -> "false");
        // BAT BUOC. Spring TestContext GIU moi context da nap cho den het lan chay, va moi context
        // giu nguyen mot pool Hikari (mac dinh 10 ket noi, mo san). Module nay da co bay @DataJpaTest
        // chay tren Postgres that; them mot pool 10 nua thi lan chay dau tien da dung phai
        // "FATAL: remaining connection slots are reserved for roles with the SUPERUSER attribute"
        // o IdempotencyConcurrencyPersistenceTest. Test nay chi can Flyway + `ddl-auto: validate`
        // roi doc bean, khong chay truy van song song.
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "2");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
    }

    /**
     * Chi de chan vong lap nen {@code @Scheduled} cua no ban su kien outbox len Kafka trong luc
     * test chay — CI khong co broker va {@code kafkaTemplate.send().get()} se treo hang chuc giay.
     * Moi bean khac trong context la bean that.
     */
    @MockitoBean OutboxPublisher outboxPublisher;

    @Autowired CuDanPaymentService cuDanPaymentService;
    @Autowired CuDanBillingController cuDanBillingController;
    @Autowired MoMoPaymentController moMoPaymentController;
    @Autowired PaymentController paymentController;
    @Autowired PaymentService paymentService;
    @Autowired MoMoCheckoutService moMoCheckoutService;
    /** Actuator gop them controllerEndpointHandlerMapping cung kieu — chi lay cai cua MVC. */
    @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mappings;

    @Test
    @DisplayName("context that nap duoc: cac bean cua Task 10 ton tai, khong co vong phu thuoc")
    void context_nap_duoc_va_co_du_bean() {
        assertThat(cuDanPaymentService).isNotNull();
        assertThat(cuDanBillingController).isNotNull();
        assertThat(moMoPaymentController).isNotNull();
        assertThat(paymentController).isNotNull();
        // Ba bean cua vong tung lo: PaymentService <- MoMoCheckoutService <- CuDanPaymentService.
        // Chung cung ton tai trong MOT context nghia la day la mot chuoi, khong phai mot vong.
        assertThat(paymentService).isNotNull();
        assertThat(moMoCheckoutService).isNotNull();
    }

    @Test
    @DisplayName("ba endpoint moi cua Task 10 duoc dang ky request mapping")
    void ba_endpoint_moi_duoc_dang_ky() {
        assertThat(duongDanDaDangKy()).contains(
                "POST /invoices/toi/{id}/pay/momo",   // cay 3.2
                "GET /payments/toi",                  // cay 3.3
                "GET /payments/toi/{id}");            // cay 3.3
    }

    /** "<VERB> <pattern>" cho moi handler method — dang de doc va de so sanh trong assertion. */
    private Set<String> duongDanDaDangKy() {
        Set<String> ds = new HashSet<>();
        mappings.getHandlerMethods().forEach((info, handler) -> {
            var patterns = info.getPathPatternsCondition() == null
                    ? info.getPatternValues()
                    : info.getPathPatternsCondition().getPatternValues();
            var verbs = info.getMethodsCondition().getMethods();
            for (String p : patterns) {
                if (verbs.isEmpty()) ds.add("* " + p);
                else verbs.forEach(v -> ds.add(v + " " + p));
            }
        });
        return ds;
    }
}
