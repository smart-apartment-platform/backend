package vn.edu.srp.residence.entity;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import vn.edu.srp.residence.repository.VisitorRepository;

/**
 * Cu dan bam "Cho vao" dung luc bao ve bam "Da xac nhan qua dien thoai": chi MOT quyet dinh
 * duoc ghi. Chay tren Postgres THAT vi day la hanh vi khoa dong duoi READ COMMITTED.
 *
 * <p>Propagation.NOT_SUPPORTED tat transaction boc quanh test cua @DataJpaTest de hai luong
 * worker (moi luong mot ket noi rieng) thay du lieu da commit — cung khuon
 * ApartmentSyncStatusConcurrencyTest.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class VisitorDecisionConcurrencyTest {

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
    @Autowired PlatformTransactionManager txManager;
    @Autowired JdbcTemplate jdbc;

    private UUID visitorId;

    /** Tat rollback nen du lieu O LAI that trong DB dev dung chung — don di. */
    @AfterEach
    void cleanUp() {
        if (visitorId == null) return;
        jdbc.update("DELETE FROM residence.visitor WHERE id = ?", visitorId);
        visitorId = null;
    }

    @Test
    @DisplayName("cu dan duyet va bao ve ghi de cung luc -> dung MOT ben doi duoc trang thai")
    void residentAndGuardRace_onlyOneWins() throws Exception {
        Visitor v = visitors.saveAndFlush(new Visitor("RACE" + (System.nanoTime() % 100_000_000L),
                "Khach Vang Lai", null, null, "A1-101", null, "BAO_VE",
                Instant.now(), Instant.now().plusSeconds(3600), null));
        visitorId = v.getId();

        TransactionTemplate tx = new TransactionTemplate(txManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        var start = new CountDownLatch(1);
        var done = new CountDownLatch(2);
        var updatedTotal = new AtomicInteger();
        var errors = new ConcurrentLinkedQueue<Throwable>();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
        Runnable resident = () -> updatedTotal.addAndGet(tx.execute(s -> visitors.decideIfPending(
                visitorId, "HIEU_LUC", "CU_DAN", UUID.randomUUID(), Instant.now(), null, null)));
        Runnable guard = () -> updatedTotal.addAndGet(tx.execute(s -> visitors.decideIfPending(
                visitorId, "HIEU_LUC", "BAO_VE_GOI_DIEN", UUID.randomUUID(), Instant.now(), null, "da goi")));

        for (Runnable r : new Runnable[] {resident, guard}) {
            pool.submit(() -> {
                try {
                    start.await();
                    r.run();
                } catch (Throwable e) {
                    errors.add(e);
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
        } finally {
            pool.shutdownNow();
        }

        assertThat(errors).as("khong luong nao duoc nhan loi").isEmpty();
        assertThat(updatedTotal.get()).as("dung mot quyet dinh duoc ghi").isEqualTo(1);
        String method = jdbc.queryForObject(
                "SELECT cach_duyet FROM residence.visitor WHERE id = ?", String.class, visitorId);
        assertThat(method).isIn("CU_DAN", "BAO_VE_GOI_DIEN");
        assertThat(jdbc.queryForObject("SELECT trang_thai FROM residence.visitor WHERE id = ?",
                String.class, visitorId)).isEqualTo("HIEU_LUC");
    }

    @Test
    @DisplayName("quan ly tu choi va huy chay dua -> hoac TU_CHOI giu nguyen ly do, hoac DA_HUY, khong de len nhau")
    void rejectAndCancelRace_neverOverwritesRejection() throws Exception {
        for (int round = 0; round < 10; round++) {
            Visitor v = visitors.saveAndFlush(new Visitor("RACE" + (System.nanoTime() % 100_000_000L),
                    "Khach Cho Duyet", null, null, "A1-101", UUID.randomUUID(), "CU_DAN",
                    Instant.now(), Instant.now().plusSeconds(3600), null));
            visitorId = v.getId();
            UUID id = visitorId;

            TransactionTemplate tx = new TransactionTemplate(txManager);
            tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

            var start = new CountDownLatch(1);
            var done = new CountDownLatch(2);
            var decideResult = new AtomicInteger(-1);
            var cancelResult = new AtomicInteger(-1);
            var errors = new ConcurrentLinkedQueue<Throwable>();
            ExecutorService pool = Executors.newFixedThreadPool(2);
            try {
                Runnable decide = () -> decideResult.set(tx.execute(s -> visitors.decideIfPending(
                        id, "TU_CHOI", "QUAN_LY", UUID.randomUUID(), Instant.now(), "ly do", null)));
                Runnable cancel = () -> cancelResult.set(tx.execute(s -> visitors.cancelIfActive(id)));
                for (Runnable r : new Runnable[] {decide, cancel}) {
                    pool.submit(() -> {
                        try {
                            start.await();
                            r.run();
                        } catch (Throwable e) {
                            errors.add(e);
                        } finally {
                            done.countDown();
                        }
                    });
                }
                start.countDown();
                assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
            } finally {
                pool.shutdownNow();
            }

            assertThat(errors).as("khong luong nao duoc nhan loi").isEmpty();
            var row = jdbc.queryForMap(
                    "SELECT trang_thai, ly_do_tu_choi FROM residence.visitor WHERE id = ?", id);
            if ("TU_CHOI".equals(row.get("trang_thai"))) {
                assertThat(row.get("ly_do_tu_choi")).isEqualTo("ly do");
                assertThat(cancelResult.get()).as("huy phai thua khi TU_CHOI da commit").isZero();
            } else {
                assertThat(row.get("trang_thai")).isEqualTo("DA_HUY");
                assertThat(decideResult.get()).as("decide phai thua khi DA_HUY da commit").isZero();
            }
            cleanUp();
        }
    }
}
