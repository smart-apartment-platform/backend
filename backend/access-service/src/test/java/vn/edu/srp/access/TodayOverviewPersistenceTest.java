package vn.edu.srp.access;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import vn.edu.srp.access.dto.AccessDto;
import vn.edu.srp.access.entity.AccessEvent;
import vn.edu.srp.access.repository.AccessEventRepository;
import vn.edu.srp.access.service.AccessSecurityService;
import vn.edu.srp.access.service.AlertService;
import vn.edu.srp.access.entity.VisitorRead;
import vn.edu.srp.access.repository.VisitorReadRepository;

/**
 * GET /security/today tren Postgres that. DB dev dung chung nen so SAI KHAC truoc/sau
 * thay vi so tuyet doi. Moi test tu rollback.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(AccessSecurityService.class)
class TodayOverviewPersistenceTest {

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
        // SQL tho trong test khong ghi schema. May dev chay bang user rieng cua dich vu (search_path do
        // init.sql dat); CI chay bang user `srp` khong co search_path do -> dat cho tung ket noi.
        registry.add("spring.datasource.hikari.connection-init-sql", () -> "SET search_path TO access");
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "5");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
    }

    @org.springframework.test.context.bean.override.mockito.MockitoBean AlertService alerts;
    @Autowired AccessSecurityService service;
    @Autowired VisitorReadRepository visitorReads;
    @Autowired AccessEventRepository accessEvents;
    @Autowired JdbcTemplate jdbc;

    private static final UUID GUARD = UUID.randomUUID();

    private String visitor() {
        String code = "TD" + (System.nanoTime() % 10_000_000_000L);
        visitorReads.saveAndFlush(new VisitorRead(code, "Khach " + code, "A1-101", null,
                Instant.now().minus(1, ChronoUnit.HOURS), Instant.now().plus(1, ChronoUnit.HOURS), "HIEU_LUC"));
        return code;
    }

    private AccessEvent event(String code, String direction, String decision) {
        AccessEvent e = "ALLOWED".equals(decision)
                ? AccessEvent.allow(code, "Khach " + code, "A1-101", direction, "CONG_CHINH", GUARD)
                : AccessEvent.refuse(code, "Khach " + code, "A1-101", direction, "CONG_CHINH", GUARD, "thu");
        return accessEvents.saveAndFlush(e);
    }

    @Test
    @DisplayName("dem luot vao/ra DUOC CHO PHEP hom nay, khach dang trong toa")
    void countsTodayAllowedEntriesExitsAndVisitorsInside() {
        AccessDto.TodayOverview before = service.today();

        String a = visitor();
        String b = visitor();
        event(a, "IN", "ALLOWED");
        event(b, "IN", "ALLOWED");
        event(b, "OUT", "ALLOWED");
        event(visitor(), "IN", "DENIED");     // bi tu choi: khong phai mot luot vao

        AccessDto.TodayOverview after = service.today();

        assertThat(after.entriesToday() - before.entriesToday()).isEqualTo(2);
        assertThat(after.exitsToday() - before.exitsToday()).isEqualTo(1);
        assertThat(after.visitorsInside() - before.visitorsInside()).isEqualTo(1);   // a con trong, b da ra
    }

    @Test
    @DisplayName("luot vao tu hom truoc -> khong tinh vao hom nay")
    void excludesEarlierDays() {
        AccessDto.TodayOverview before = service.today();

        AccessEvent old = event(visitor(), "IN", "ALLOWED");
        jdbc.update("update access.access_event set occurred_at = now() - interval '2 days' where id = ?", old.getId());

        assertThat(service.today().entriesToday()).isEqualTo(before.entriesToday());
    }

    @Test
    @DisplayName("mo cua tay khong tinh la luot vao cua nguoi")
    void manualDoorOpenIsNotEntry() {
        AccessDto.TodayOverview before = service.today();

        accessEvents.saveAndFlush(AccessEvent.moTay(
                "DOOR_TEST", "Cua test", "CONG_CHINH", "kiem tra", GUARD));

        assertThat(service.today().entriesToday()).isEqualTo(before.entriesToday());
    }
}
