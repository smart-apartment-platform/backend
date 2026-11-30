package vn.edu.srp.access.entity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import vn.edu.srp.access.exception.AccessApiException;
import vn.edu.srp.access.repository.AccessEventRepository;
import vn.edu.srp.access.service.AccessSecurityService;
import vn.edu.srp.access.service.AlertService;
import vn.edu.srp.access.repository.BillingOverdueReadRepository;
import vn.edu.srp.access.repository.SecurityCameraRepository;
import vn.edu.srp.access.repository.SecurityIncidentRepository;

/**
 * Loc access-events theo khoang thoi gian / chieu tren Postgres that (TEST_DB_URL tro toi DB nhap),
 * transaction cuon lai sau moi test.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class AccessEventFilterTest {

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
    }

    @Autowired AccessEventRepository events;
    @Autowired JdbcTemplate jdbc;
    @Autowired jakarta.persistence.EntityManager em;

    private AccessSecurityService service() {
        return new AccessSecurityService(events, mock(SecurityIncidentRepository.class),
                mock(SecurityCameraRepository.class), mock(BillingOverdueReadRepository.class),
                mock(AlertService.class));
    }

    private void luu(String ten, String chieu, Instant luc) {
        AccessEvent e = events.saveAndFlush(new AccessEvent("RESIDENT", ten, "ID-" + ten, "A1-101",
                "MANUAL", chieu, "ALLOWED", null, UUID.randomUUID()));
        jdbc.update("update access.access_event set occurred_at = ? where id = ?",
                java.sql.Timestamp.from(luc), e.getId());
        em.clear(); // doc lai tu DB, khong lay ban dang nam trong persistence context
    }

    private void dung() {
        luu("An", "IN", Instant.parse("2026-10-20T09:00:00Z"));
        luu("Binh", "OUT", Instant.parse("2026-10-20T10:00:00Z"));
        luu("Chi", "IN", Instant.parse("2026-10-20T11:00:00Z"));
    }

    @Test @DisplayName("access-events loc theo khoang thoi gian va huong")
    void locTheoKhoangVaHuong() {
        dung();
        var kq = service().events(null, Instant.parse("2026-10-20T09:30:00Z"), Instant.parse("2026-10-20T11:30:00Z"), "in");
        assertThat(kq).extracting("occurredAt").containsExactly(Instant.parse("2026-10-20T11:00:00Z"));
    }

    @Test @DisplayName("chi co from hoac chi co direction; moi nhat truoc; ket hop voi query")
    void locTungPhan() {
        dung();
        assertThat(service().events(null, Instant.parse("2026-10-20T10:00:00Z"), null, null))
                .extracting("subjectName").containsExactly("Chi", "Binh");
        assertThat(service().events(null, null, null, "IN"))
                .extracting("subjectName").containsExactly("Chi", "An");
        assertThat(service().events("an", null, Instant.parse("2026-10-20T09:30:00Z"), null))
                .extracting("subjectName").containsExactly("An");
    }

    @Test @DisplayName("trong khoang van toi da 100 ban ghi moi nhat")
    void toiDa100() {
        for (int i = 0; i < 105; i++) luu("N" + i, "IN", Instant.parse("2026-10-21T00:00:00Z").plusSeconds(i));
        var kq = service().events(null, Instant.parse("2026-10-21T00:00:00Z"), null, null);
        assertThat(kq).hasSize(100);
        assertThat(kq.get(0).subjectName()).isEqualTo("N104");
    }

    @Test @DisplayName("direction la hoac from > to -> 400; khong tham so van chay nhu cu")
    void khongHopLeVaMacDinh() {
        assertThatThrownBy(() -> service().events(null, null, null, "SIDEWAYS"))
                .isInstanceOfSatisfying(AccessApiException.class, e -> assertThat(e.getStatus().value()).isEqualTo(400));
        Instant t = Instant.parse("2026-10-20T09:00:00Z");
        assertThatThrownBy(() -> service().events(null, t.plusSeconds(1), t, null))
                .isInstanceOfSatisfying(AccessApiException.class, e -> assertThat(e.getStatus().value()).isEqualTo(400));
        dung();
        assertThat(service().events(null)).hasSize(3);
    }

    @Test @DisplayName("query chi gom dau phan cach: khong loi LIKE tren Postgres")
    void queryToanDauPhanCach() {
        dung();
        assertThat(service().events("-", null, null, null)).hasSize(3);   // khop "ID-..." qua identifier, khong 500
        assertThat(service().events(" . ", null, null, null)).isEmpty();
    }

    @Test @DisplayName("query + khoang: khop cu nhat nam sau 100 dong moi hon van duoc tra ve")
    void queryAppDungTruocGioiHan() {
        luu("Zed", "IN", Instant.parse("2026-10-21T00:00:00Z"));
        for (int i = 1; i <= 105; i++) luu("N" + i, "IN", Instant.parse("2026-10-21T00:00:00Z").plusSeconds(i));
        var kq = service().events("zed", Instant.parse("2026-10-21T00:00:00Z"), Instant.parse("2026-10-22T00:00:00Z"), null);
        assertThat(kq).extracting("subjectName").containsExactly("Zed");
        assertThat(service().events("100%", Instant.parse("2026-10-21T00:00:00Z"), null, null)).isEmpty();
    }

    private void luuXe(String bienSo, String quyetDinh, String phuongThuc, Instant luc) {
        AccessEvent e = events.saveAndFlush(new AccessEvent("VEHICLE", "Xe " + bienSo, bienSo, "A1-101",
                phuongThuc, "IN", quyetDinh, null, UUID.randomUUID()));
        jdbc.update("update access.access_event set occurred_at = ? where id = ?",
                java.sql.Timestamp.from(luc), e.getId());
        em.clear();
    }

    @Test @DisplayName("loc theo ma cong; tra ve gate trong ket qua")
    void locTheoCong() {
        events.saveAndFlush(AccessEvent.moTay("ESP32-AAA", "Cua A", "CONG_A", "mo tay", UUID.randomUUID()));
        events.saveAndFlush(AccessEvent.moTay("ESP32-BBB", "Cua B", "CONG_B", "mo tay", UUID.randomUUID()));
        em.clear();
        assertThat(service().events(null, null, null, null, null, null, "CONG_A"))
                .extracting("identifier", "gate").containsExactly(org.assertj.core.groups.Tuple.tuple("ESP32-AAA", "CONG_A"));
        assertThat(service().events(null, null, null, null, null, null, "KHONG_CO")).isEmpty();
    }

    @Test @DisplayName("loc decision va method; ket hop voi khoang; 400 khi decision la")
    void locQuyetDinhVaPhuongThuc() {
        Instant t = Instant.parse("2026-10-22T09:00:00Z");
        luuXe("51A-123.45", "ALLOWED", "MANUAL", t);
        luuXe("30H-999.99", "DENIED", "MANUAL", t.plusSeconds(1));
        luuXe("30H-999.99", "DENIED", "FACE_SCAN", t.plusSeconds(2));
        assertThat(service().events(null, null, null, null, "denied", null)).hasSize(2);
        assertThat(service().events(null, null, null, null, null, "face_scan")).hasSize(1);
        assertThat(service().events(null, t, null, null, "DENIED", "MANUAL"))
                .extracting("occurredAt").containsExactly(t.plusSeconds(1));
        assertThat(service().events(null, null, null, null, null, "NOPE")).isEmpty();
        assertThatThrownBy(() -> service().events(null, null, null, null, "MAYBE", null))
                .isInstanceOfSatisfying(AccessApiException.class, e -> assertThat(e.getStatus().value()).isEqualTo(400));
    }

    @Test @DisplayName("query bien so khop bat ke dau cach/cham/gach")
    void queryBienSoBoDauPhanCach() {
        Instant t = Instant.parse("2026-10-22T09:00:00Z");
        luuXe("51A-123.45", "ALLOWED", "MANUAL", t);
        luuXe("30H-999.99", "ALLOWED", "MANUAL", t);
        assertThat(service().events("51A12345", null, null, null)).extracting("identifier").containsExactly("51A-123.45");
        assertThat(service().events("30h 999.99", null, null, null)).extracting("identifier").containsExactly("30H-999.99");
    }
}
