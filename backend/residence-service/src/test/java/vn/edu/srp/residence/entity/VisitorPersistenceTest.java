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

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import vn.edu.srp.residence.repository.VisitorRepository;

/**
 * Rang buoc cua V23__visitor_duyet.sql tren Postgres THAT: DB khong duoc chua mot luot
 * "co hieu luc ma khong biet ai cho", cung khong duoc chua mot lan bao ve ghi de khong de
 * lai ghi chu. Moi test tu rollback.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class VisitorPersistenceTest {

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

    @Autowired VisitorRepository visitors;
    @Autowired JdbcTemplate jdbc;

    private Visitor saveWalkIn() {
        return visitors.saveAndFlush(new Visitor("PT" + (System.nanoTime() % 10_000_000_000L),
                "Nguyen Van Khach", "0909999999", null, "A1-101", null, "BAO_VE",
                Instant.parse("2026-10-02T01:00:00Z"), Instant.parse("2026-10-02T16:59:00Z"), null));
    }

    @Test
    @DisplayName("luot moi mac dinh CHO_DUYET")
    void newVisitorIsPending() {
        Visitor v = saveWalkIn();

        String status = jdbc.queryForObject(
                "SELECT trang_thai FROM residence.visitor WHERE id = ?", String.class, v.getId());
        assertThat(status).isEqualTo("CHO_DUYET");
    }

    @Test
    @DisplayName("HIEU_LUC ma thieu cach_duyet -> DB tu choi")
    void effectiveWithoutApprovalMethodRejected() {
        Visitor v = saveWalkIn();

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE residence.visitor SET trang_thai = 'HIEU_LUC' WHERE id = ?", v.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("BAO_VE_GOI_DIEN ma thieu ghi_chu -> DB tu choi")
    void guardOverrideWithoutNoteRejected() {
        Visitor v = saveWalkIn();

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE residence.visitor SET trang_thai = 'HIEU_LUC', cach_duyet = 'BAO_VE_GOI_DIEN', "
                        + "duyet_luc = now() WHERE id = ?", v.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("HIEU_LUC du cach_duyet + duyet_luc -> ghi duoc")
    void effectiveWithApprovalAccepted() {
        Visitor v = saveWalkIn();

        int rows = jdbc.update(
                "UPDATE residence.visitor SET trang_thai = 'HIEU_LUC', cach_duyet = 'CU_DAN', "
                        + "duyet_luc = now() WHERE id = ?", v.getId());

        assertThat(rows).isEqualTo(1);
    }

    private int insertPersonalNotification(UUID userId, String apartmentCode) {
        return jdbc.update("INSERT INTO residence.resident_notification "
                + "(id, audience, user_id, apartment_code, title, content, type) "
                + "VALUES (gen_random_uuid(), 'PERSONAL', ?, ?, 't', 'c', 'VISITOR_CONFIRMATION')",
                userId, apartmentCode);
    }

    @Test
    @DisplayName("thong bao PERSONAL khong user_id nhung co apartment_code -> ghi duoc (V24)")
    void personalNotificationForWholeApartmentAccepted() {
        assertThat(insertPersonalNotification(null, "A1-101")).isEqualTo(1);
    }

    @Test
    @DisplayName("thong bao PERSONAL khong user_id va khong apartment_code -> DB tu choi")
    void personalNotificationWithoutAnyTargetRejected() {
        assertThatThrownBy(() -> insertPersonalNotification(null, null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("qua_dem phai co cccd_khach 12 so (V32)")
    void overnightRequiresCccd() {
        assertThatThrownBy(() -> visitors.saveAndFlush(new Visitor("PT" + (System.nanoTime() % 10_000_000_000L),
                "Khach", null, null, "A1-101", null, "BAO_VE",
                Instant.parse("2026-10-02T01:00:00Z"), Instant.parse("2026-10-04T01:00:00Z"), null, true, "123")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("qua_dem voi cccd NULL bi DB tu choi (V32)")
    void overnightWithNullCccdRejected() {
        assertThatThrownBy(() -> visitors.saveAndFlush(new Visitor("PT" + (System.nanoTime() % 10_000_000_000L),
                "Khach", null, null, "A1-101", null, "BAO_VE",
                Instant.parse("2026-10-02T01:00:00Z"), Instant.parse("2026-10-04T01:00:00Z"), null, true, null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("qua_dem voi cccd 12 so luu duoc")
    void overnightWithCccdSaves() {
        Visitor ok = visitors.saveAndFlush(new Visitor("PT" + (System.nanoTime() % 10_000_000_000L),
                "Khach", null, null, "A1-101", null, "BAO_VE",
                Instant.parse("2026-10-02T01:00:00Z"), Instant.parse("2026-10-04T01:00:00Z"), null,
                true, "001234567890"));
        assertThat(visitors.findById(ok.getId()).orElseThrow().isOvernight()).isTrue();
    }
}
