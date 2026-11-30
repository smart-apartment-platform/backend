package vn.edu.srp.residence.entity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import vn.edu.srp.residence.repository.EmergencyRepository;

/**
 * Rang buoc cua V27__khan_cap.sql tren Postgres THAT. Moi test tu rollback; dung
 * reporter_user_id ngau nhien nen khong dung du lieu chung cua DB dev.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class EmergencyPersistenceTest {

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

    @Autowired EmergencyRepository emergencies;
    @Autowired JdbcTemplate jdbc;

    private static Emergency ca(UUID reporter) {
        return new Emergency(EmergencyType.MEDICAL, null, "A1-101", "A1", (short) 1,
                reporter, "Nguyen Van A", "0901111111");
    }

    @Test
    @DisplayName("hai ca dang mo cua cung mot nguoi -> DB tu choi")
    void secondOpenCaseRejected() {
        UUID reporter = UUID.randomUUID();
        emergencies.saveAndFlush(ca(reporter));

        assertThatThrownBy(() -> emergencies.saveAndFlush(ca(reporter)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("ca cu da huy thi bao ca moi duoc")
    void newCaseAfterCancelAllowed() {
        UUID reporter = UUID.randomUUID();
        Emergency cu = ca(reporter);
        cu.cancel();
        emergencies.saveAndFlush(cu);

        emergencies.saveAndFlush(ca(reporter));

        assertThat(emergencies.existsByReporterUserIdAndStatusIn(reporter, EmergencyStatus.OPEN)).isTrue();
    }

    @Test
    @DisplayName("RESOLVED ma thieu moc dong ca -> DB tu choi")
    void resolvedWithoutTimestampRejected() {
        Emergency e = emergencies.saveAndFlush(ca(UUID.randomUUID()));

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE residence.emergency SET status = 'RESOLVED' WHERE id = ?", e.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("findAllByStatusIn tra ca moi tao (dem tuong doi)")
    void openQueryIncludesNewCase() {
        long truoc = emergencies.findAllByStatusIn(EmergencyStatus.OPEN).size();
        emergencies.saveAndFlush(ca(UUID.randomUUID()));

        assertThat(emergencies.findAllByStatusIn(EmergencyStatus.OPEN)).hasSize((int) truoc + 1);
    }
}
