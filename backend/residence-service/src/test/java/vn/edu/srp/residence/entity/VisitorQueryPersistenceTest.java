package vn.edu.srp.residence.entity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import vn.edu.srp.residence.repository.VisitorRepository;

/**
 * Truy van loc luot khach tren Postgres THAT. Unit test mock repository nen khong bat duoc
 * loi Postgres khong suy ra kieu cua tham so null. Moi test tu rollback; moi test dung can ho
 * rieng de khong lan voi du lieu dev.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class VisitorQueryPersistenceTest {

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
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "5");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
    }

    @Autowired VisitorRepository visitors;

    private static final Instant MIN = Instant.parse("1970-01-01T00:00:00Z");
    private static final Instant MAX = Instant.parse("9999-12-31T23:59:59Z");
    private static final Instant D1 = Instant.parse("2026-10-01T00:00:00Z");
    private static final Instant D5 = Instant.parse("2026-10-05T00:00:00Z");
    private static final Instant D10 = Instant.parse("2026-10-10T00:00:00Z");

    private String apt() {
        return "QT-" + (System.nanoTime() % 1_000_000_000L);
    }

    private Visitor save(String apt, UUID inviter, String createdBy, String status, Instant from, Instant to) {
        Visitor v = new Visitor("QT" + (System.nanoTime() % 10_000_000_000L), "Khach Test", "0909999999", null,
                apt, inviter, createdBy, from, to, null);
        if (status != null) v.setStatus(status);
        return visitors.saveAndFlush(v);
    }

    private List<UUID> ids(String apt, String status, String createdBy, Instant from, Instant to) {
        return visitors.findByFilter(apt, status, createdBy, from, to, PageRequest.of(0, 50, Sort.by(Sort.Direction.DESC, "createdAt")))
                .getContent().stream().map(Visitor::getId).toList();
    }

    @Test
    @DisplayName("bo trong apartment/status/createdBy (null) + can khong han khong gay loi kieu tham so")
    void nullStringFiltersAndUnboundedTimeDoNotThrow() {
        String apt = apt();
        Visitor v = save(apt, null, "BAO_VE", null, D1, D5);

        assertThat(ids(null, null, null, MIN, MAX)).contains(v.getId());
        assertThat(ids(apt, null, null, MIN, MAX)).containsExactly(v.getId());
    }

    @Test
    @DisplayName("loc createdBy + status chi tra luot khop")
    void filtersByCreatedByAndStatus() {
        String apt = apt();
        Visitor match = save(apt, null, "BAO_VE", "CHO_DUYET", D1, D5);
        save(apt, null, "BAO_VE", "DA_HUY", D1, D5);
        save(apt, UUID.randomUUID(), "CU_DAN", "CHO_DUYET", D1, D5);

        assertThat(ids(apt, "CHO_DUYET", "BAO_VE", MIN, MAX)).containsExactly(match.getId());
    }

    @Test
    @DisplayName("loc theo khoang thoi gian theo nghia giao nhau")
    void timeRangeUsesOverlap() {
        String apt = apt();
        Instant from = Instant.parse("2026-10-03T00:00:00Z");
        Instant to = Instant.parse("2026-10-07T00:00:00Z");
        Visitor partial = save(apt, null, "BAO_VE", null, D1, D5);
        Visitor before = save(apt, null, "BAO_VE", null, D1, Instant.parse("2026-10-02T00:00:00Z"));
        Visitor after = save(apt, null, "BAO_VE", null, Instant.parse("2026-10-08T00:00:00Z"), D10);

        List<UUID> found = ids(apt, null, null, from, to);

        assertThat(found).contains(partial.getId()).doesNotContain(before.getId(), after.getId());
    }

    @Test
    @DisplayName("findMine: luot cua minh + luot vang lai cung can, khong lay cu dan khac / can khac")
    void findMineScopes() {
        String apt = apt();
        UUID me = UUID.randomUUID();
        Visitor own = save(apt, me, "CU_DAN", null, D1, D5);
        Visitor walkIn = save(apt, null, "BAO_VE", null, D1, D5);
        Visitor other = save(apt, UUID.randomUUID(), "CU_DAN", null, D1, D5);
        Visitor otherApt = save(apt() + "X", null, "BAO_VE", null, D1, D5);

        List<UUID> found = visitors.findMine(me, apt, PageRequest.of(0, 50, Sort.by(Sort.Direction.DESC, "createdAt")))
                .getContent().stream().map(Visitor::getId).toList();

        assertThat(found).containsExactlyInAnyOrder(own.getId(), walkIn.getId())
                .doesNotContain(other.getId(), otherApt.getId());
    }

    @Test
    @DisplayName("countVisibleInRange: cung pham vi findMine, chi dem trang thai cho truoc va giao voi khoang")
    void countVisibleInRangeScopesStatusAndOverlap() {
        String apt = apt();
        UUID me = UUID.randomUUID();
        Instant from = Instant.parse("2026-10-03T00:00:00Z");
        Instant to = Instant.parse("2026-10-04T00:00:00Z");
        save(apt, me, "CU_DAN", "CHO_DUYET", D1, D5);
        save(apt, null, "BAO_VE", "CHO_DUYET", D1, D5);
        save(apt, me, "CU_DAN", "DA_HUY", D1, D5);
        save(apt, me, "CU_DAN", "CHO_DUYET", D5, D10);
        save(apt, UUID.randomUUID(), "CU_DAN", "CHO_DUYET", D1, D5);
        save(apt() + "X", null, "BAO_VE", "CHO_DUYET", D1, D5);

        assertThat(visitors.countVisibleInRange(me, apt, from, to, List.of("CHO_DUYET", "HIEU_LUC"))).isEqualTo(2);
        assertThat(visitors.countVisible(me, apt, List.of("CHO_DUYET", "HIEU_LUC"))).isEqualTo(3);
    }

    @Test
    @DisplayName("countByCreatedByAndStatus chi dem luot cu dan dang ky dang cho duyet")
    void countPendingResidentInvites() {
        long before = visitors.countByCreatedByAndStatus("CU_DAN", "CHO_DUYET");
        String apt = apt();
        save(apt, UUID.randomUUID(), "CU_DAN", "CHO_DUYET", D1, D5);
        save(apt, null, "BAO_VE", "CHO_DUYET", D1, D5);
        save(apt, UUID.randomUUID(), "CU_DAN", "TU_CHOI", D1, D5);

        assertThat(visitors.countByCreatedByAndStatus("CU_DAN", "CHO_DUYET")).isEqualTo(before + 1);
    }
}
