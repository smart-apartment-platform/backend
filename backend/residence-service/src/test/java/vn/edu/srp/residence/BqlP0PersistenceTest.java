package vn.edu.srp.residence;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import jakarta.persistence.EntityManager;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import vn.edu.srp.residence.entity.Lease;
import vn.edu.srp.residence.repository.LeaseRepository;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.entity.ResidentChangeRequest;
import vn.edu.srp.residence.repository.ResidentChangeRequestRepository;
import vn.edu.srp.residence.repository.ResidentRepository;
import vn.edu.srp.residence.entity.ResidentServiceRequest;
import vn.edu.srp.residence.repository.ResidentServiceRequestRepository;

/** V35 (phan cong yeu cau), V36 (hop dong thue), V37 (de nghi doi thong tin) tren Postgres THAT. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class BqlP0PersistenceTest {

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
        // SQL tho trong test khong ghi schema. May dev chay bang residence_user (search_path = residence
        // do init.sql dat); CI chay bang user `srp` khong co search_path do -> dat cho tung ket noi.
        registry.add("spring.datasource.hikari.connection-init-sql", () -> "SET search_path TO residence");
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "5");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
    }

    @Autowired ResidentServiceRequestRepository requests;
    @Autowired LeaseRepository leases;
    @Autowired ResidentChangeRequestRepository changeRequests;
    @Autowired ResidentRepository residents;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;

    private final LocalDate d = LocalDate.of(2026, 1, 1);

    private String can() { return "Z" + ThreadLocalRandom.current().nextInt(100000, 999999); }

    @Test
    void yeuCauMacDinhNormalVaLuuPhanCong() {
        ResidentServiceRequest r = requests.saveAndFlush(new ResidentServiceRequest(UUID.randomUUID(), "A1-101", "t", "DIEN", null));
        em.clear();
        assertThat(requests.findById(r.getId()).orElseThrow().getPriority()).isEqualTo("NORMAL");

        UUID staff = UUID.randomUUID();
        Instant due = Instant.parse("2026-11-01T03:00:00Z");
        ResidentServiceRequest loaded = requests.findById(r.getId()).orElseThrow();
        loaded.assign(staff, "Nguyen Van A", "URGENT", due);
        requests.saveAndFlush(loaded);
        em.clear();
        ResidentServiceRequest again = requests.findById(r.getId()).orElseThrow();
        assertThat(again.getAssigneeId()).isEqualTo(staff);
        assertThat(again.getAssigneeName()).isEqualTo("Nguyen Van A");
        assertThat(again.getPriority()).isEqualTo("URGENT");
        assertThat(again.getDueAt()).isEqualTo(due);

        assertThatThrownBy(() -> jdbc.update("update resident_service_request set priority = 'GAP' where id = ?", r.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void chongThoiGianHopDongActive() {
        String code = can();
        Lease a = leases.saveAndFlush(new Lease(code, null, "B", null, d, d.plusMonths(6), 8_000_000L, 0L, null));

        assertThat(leases.existsActiveOverlap(code, d.plusMonths(6), d.plusMonths(12), null)).isTrue();   // cham dau
        assertThat(leases.existsActiveOverlap(code, d.plusMonths(6).plusDays(1), d.plusMonths(12), null)).isFalse();
        assertThat(leases.existsActiveOverlap(code, d, d.plusMonths(1), a.getId())).isFalse();             // tru chinh no
        assertThat(leases.existsActiveOverlap(can(), d, d.plusMonths(1), null)).isFalse();

        a.terminate(d.plusMonths(1), "x");
        leases.saveAndFlush(a);
        assertThat(leases.existsActiveOverlap(code, d, d.plusMonths(1), null)).isFalse();
    }

    @Test
    void checkNgayKetThucTruocBatDau() {
        assertThatThrownBy(() -> leases.saveAndFlush(new Lease(can(), null, "B", null, d, d.minusDays(1), 1L, 0L, null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void checkTienAm() {
        assertThatThrownBy(() -> leases.saveAndFlush(new Lease(can(), null, "B", null, d, d, -1L, 0L, null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void deNghiLuuJsonbVaChiMotPending() {
        Resident hoa = residents.saveAndFlush(new Resident("Hoa", "A1", "A1-101", null, null,
                String.valueOf(ThreadLocalRandom.current().nextLong(100_000_000_000L, 999_999_999_999L)),
                "FEMALE", "ACTIVE", d, null));
        Map<String, String> changes = new HashMap<>();
        changes.put("phone", "0909999999");
        changes.put("email", null);
        Map<String, String> old = new HashMap<>();
        old.put("phone", null);
        old.put("email", "a@b.c");
        ResidentChangeRequest r = changeRequests.saveAndFlush(
                new ResidentChangeRequest(hoa.getId(), UUID.randomUUID(), "A1-101", changes, old, "ly do"));
        em.clear();

        ResidentChangeRequest loaded = changeRequests.findById(r.getId()).orElseThrow();
        assertThat(loaded.getChanges()).containsEntry("phone", "0909999999").containsKey("email");
        assertThat(loaded.getChanges().get("email")).isNull();
        assertThat(loaded.getOldValues()).containsEntry("email", "a@b.c");
        assertThat(changeRequests.existsByResidentIdAndStatus(hoa.getId(), "PENDING")).isTrue();
        assertThat(changeRequests.findByIdForUpdate(r.getId())).isPresent();

        assertThatThrownBy(() -> changeRequests.saveAndFlush(
                new ResidentChangeRequest(hoa.getId(), UUID.randomUUID(), "A1-101", changes, old, null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
