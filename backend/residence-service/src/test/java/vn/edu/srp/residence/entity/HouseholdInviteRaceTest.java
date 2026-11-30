package vn.edu.srp.residence.entity;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import vn.edu.srp.residence.repository.HouseholdInviteRepository;
import vn.edu.srp.residence.service.HouseholdInviteService;
import vn.edu.srp.residence.repository.HouseholdRepository;
import vn.edu.srp.residence.repository.ResidentNotificationRepository;
import vn.edu.srp.residence.repository.ResidentRepository;

/**
 * Hai su kien dang ky cung mot ma moi xu ly dong thoi: chi MOT tai khoan duoc lien ket.
 * Postgres that, hai ket noi rieng (Propagation.NOT_SUPPORTED tat transaction boc test).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class HouseholdInviteRaceTest {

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

    @Autowired HouseholdInviteRepository invites;
    @Autowired ResidentRepository residents;
    @Autowired HouseholdRepository households;
    @Autowired ResidentNotificationRepository notifications;
    @Autowired PlatformTransactionManager txManager;
    @Autowired JdbcTemplate jdbc;

    private UUID chuHoId, conId, hoId;
    private final String code = "RACE" + (System.nanoTime() % 1_000_000L);

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM residence.household_invite WHERE code = ?", code);
        jdbc.update("DELETE FROM residence.household WHERE id = ?", hoId);
        jdbc.update("DELETE FROM residence.resident_notification WHERE user_id = (SELECT user_id FROM residence.resident WHERE id = ?)", chuHoId);
        jdbc.update("DELETE FROM residence.resident WHERE id IN (?, ?)", chuHoId, conId);
    }

    @Test
    void hai_lan_dung_cung_ma_chi_mot_lien_ket() throws Exception {
        LocalDate dob = LocalDate.of(2012, 2, 2);
        Resident chuHo = new Resident("Chu Ho Race", "A1", "A1-RACE", null, null, null, "MALE", "ACTIVE", LocalDate.now(), null);
        chuHo.setUserId(UUID.randomUUID());
        chuHo = residents.saveAndFlush(chuHo);
        Resident con = residents.saveAndFlush(new Resident("Con Race", "A1", "A1-RACE", null, null, null, "MALE", "ACTIVE", LocalDate.now(), null));
        chuHoId = chuHo.getId();
        conId = con.getId();
        Household h = new Household("A1-RACE", LocalDate.now(), "APPROVED");
        HouseholdMember mHead = new HouseholdMember("Chu Ho Race", true, null, LocalDate.of(1980, 1, 1), null, null);
        mHead.setResidentId(chuHoId);
        h.addMember(mHead);
        HouseholdMember mCon = new HouseholdMember("Con Race", false, "CHILD", dob, null, null);
        mCon.setResidentId(conId);
        h.addMember(mCon);
        hoId = households.saveAndFlush(h).getId();
        invites.saveAndFlush(new HouseholdInvite(code, conId, chuHo.getUserId(), Instant.now().plusSeconds(3600)));

        HouseholdInviteService service = new HouseholdInviteService(invites, residents, households, notifications,
                mock(OutboxRecorder.class));
        TransactionTemplate tx = new TransactionTemplate(txManager);
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        CountDownLatch batDau = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Callable<String> a = () -> { batDau.await(); return tx.execute(s -> service.lienKet(code, userA, dob)); };
        Callable<String> b = () -> { batDau.await(); return tx.execute(s -> service.lienKet(code, userB, dob)); };
        List<Future<String>> kq = List.of(pool.submit(a), pool.submit(b));
        batDau.countDown();
        String loiA = kq.get(0).get();
        String loiB = kq.get(1).get();
        pool.shutdown();

        assertThat(new String[]{loiA, loiB}).containsOnlyOnce((String) null);
        UUID daGan = residents.findById(conId).orElseThrow().getUserId();
        assertThat(daGan).isEqualTo(loiA == null ? userA : userB);
        assertThat(invites.findById(code).orElseThrow().getUsedAt()).isNotNull();
    }
}
