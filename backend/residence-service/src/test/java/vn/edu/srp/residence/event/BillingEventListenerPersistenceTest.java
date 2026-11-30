package vn.edu.srp.residence.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Chong trung tren Postgres that (V31 processed_event): giao lai cung event -> mot thong bao. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({BillingEventListener.class, BillingEventListenerPersistenceTest.Beans.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class BillingEventListenerPersistenceTest {

    @DynamicPropertySource
    static void datasourceProps(DynamicPropertyRegistry registry) {
        String url = System.getenv().getOrDefault("TEST_DB_URL", "jdbc:postgresql://localhost:55432/srp");
        String user = System.getenv().getOrDefault("TEST_DB_USER", "residence_user");
        String pass = System.getenv().getOrDefault("TEST_DB_PASSWORD", "residence_dev");
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> user);
        registry.add("spring.datasource.password", () -> pass);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.schemas", () -> "residence");
        registry.add("spring.flyway.default-schema", () -> "residence");
        registry.add("spring.flyway.create-schemas", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> "residence");
        // SQL tho trong test khong ghi schema. May dev chay bang user rieng cua dich vu (search_path do
        // init.sql dat); CI chay bang user `srp` khong co search_path do -> dat cho tung ket noi.
        registry.add("spring.datasource.hikari.connection-init-sql", () -> "SET search_path TO residence");
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "5");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
    }

    @TestConfiguration
    static class Beans {
        @Bean ObjectMapper objectMapper() { return new ObjectMapper(); }
    }

    @Autowired BillingEventListener listener;
    @Autowired JdbcTemplate jdbc;

    String invoiceId = UUID.randomUUID().toString();
    String apartmentCode = "HD-" + (System.nanoTime() % 1_000_000);

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM residence.resident_notification WHERE apartment_code = ?", apartmentCode);
        jdbc.update("DELETE FROM residence.processed_event WHERE event_id LIKE ?", "%:" + invoiceId);
    }

    @Test
    @DisplayName("cung mot event giao hai lan -> chi mot thong bao HOA_DON cho can")
    void eventLap_chiMotThongBao() {
        String payload = BillingEventListenerTest.event("invoice.overdue", invoiceId, apartmentCode);

        listener.handle(payload);
        listener.handle(payload);

        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM residence.resident_notification WHERE apartment_code = ? AND type = 'HOA_DON'"
                        + " AND audience = 'PERSONAL' AND user_id IS NULL", Integer.class, apartmentCode);
        assertThat(count).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM residence.processed_event WHERE event_id = ?",
                Integer.class, "invoice.overdue:" + invoiceId)).isEqualTo(1);
    }
}
