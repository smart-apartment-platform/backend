package vn.edu.srp.access.entity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import vn.edu.srp.access.dto.InsideVisitor;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import vn.edu.srp.access.repository.AccessEventRepository;
import vn.edu.srp.access.service.AlertService;
import vn.edu.srp.access.service.ScanService;
import vn.edu.srp.access.repository.VisitorReadRepository;

/** GET /security/gate/inside tren Postgres that. Moi test tu rollback. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(ScanService.class)
class GateInsidePersistenceTest {

    @DynamicPropertySource
    static void datasourceProps(DynamicPropertyRegistry registry) {
        String url = System.getenv().getOrDefault("TEST_DB_URL", "jdbc:postgresql://localhost:55432/srp");
        String user = System.getenv().getOrDefault("TEST_DB_USER", "access_user");
        String pass = System.getenv().getOrDefault("TEST_DB_PASSWORD", "access_dev");
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> user);
        registry.add("spring.datasource.password", () -> pass);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.schemas", () -> "access");
        registry.add("spring.flyway.default-schema", () -> "access");
        registry.add("spring.flyway.create-schemas", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> "access");
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "5");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
    }

    @org.springframework.test.context.bean.override.mockito.MockitoBean AlertService alerts;
    @Autowired ScanService scanService;
    @Autowired VisitorReadRepository visitorReads;
    @Autowired AccessEventRepository accessEvents;

    private static final UUID GUARD = UUID.randomUUID();

    private String visitor(Instant validTo) {
        String code = "IN" + (System.nanoTime() % 10_000_000_000L);
        visitorReads.saveAndFlush(new VisitorRead(code, "Khach " + code, "A1-101", null,
                Instant.now().minus(5, ChronoUnit.HOURS), validTo, "HIEU_LUC"));
        return code;
    }

    private void event(String code, String direction, String decision) {
        AccessEvent e = "ALLOWED".equals(decision)
                ? AccessEvent.allow(code, "Khach " + code, "A1-101", direction, "CONG_CHINH", GUARD)
                : AccessEvent.refuse(code, "Khach " + code, "A1-101", direction, "CONG_CHINH", GUARD, "thu");
        accessEvents.saveAndFlush(e);
    }

    private List<String> insideCodes() {
        return scanService.inside().stream().map(InsideVisitor::code).toList();
    }

    @Test
    @DisplayName("da vao chua ra -> co trong danh sach")
    void enteredNotExited_listed() {
        String code = visitor(Instant.now().plus(1, ChronoUnit.HOURS));
        event(code, "IN", "ALLOWED");

        assertThat(insideCodes()).contains(code);
    }

    @Test
    @DisplayName("da vao va da ra -> khong co")
    void enteredAndExited_notListed() {
        String code = visitor(Instant.now().plus(1, ChronoUnit.HOURS));
        event(code, "IN", "ALLOWED");
        event(code, "OUT", "ALLOWED");

        assertThat(insideCodes()).doesNotContain(code);
    }

    @Test
    @DisplayName("IN bi tu choi -> khong co")
    void deniedIn_notListed() {
        String code = visitor(Instant.now().plus(1, ChronoUnit.HOURS));
        event(code, "IN", "DENIED");

        assertThat(insideCodes()).doesNotContain(code);
    }

    @Test
    @DisplayName("qua hieu_luc_den ma chua ra -> overdue = true")
    void pastValidTo_flaggedOverdue() {
        String late = visitor(Instant.now().minus(1, ChronoUnit.HOURS));
        String onTime = visitor(Instant.now().plus(1, ChronoUnit.HOURS));
        event(late, "IN", "ALLOWED");
        event(onTime, "IN", "ALLOWED");

        List<InsideVisitor> inside = scanService.inside();

        assertThat(inside).filteredOn(v -> v.code().equals(late)).singleElement()
                .extracting(InsideVisitor::overdue).isEqualTo(true);
        assertThat(inside).filteredOn(v -> v.code().equals(onTime)).singleElement()
                .extracting(InsideVisitor::overdue).isEqualTo(false);
    }
}
