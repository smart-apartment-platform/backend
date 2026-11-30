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
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import vn.edu.srp.residence.repository.ParcelRepository;
import vn.edu.srp.residence.repository.ResidentRepository;

/**
 * Hai bao ve cung bam "Da giao" cho mot don: chi MOT lan giao duoc ghi (va chi mot thong bao
 * gui di o tang service). Postgres THAT vi day la hanh vi khoa dong duoi READ COMMITTED.
 * Propagation.NOT_SUPPORTED: cung khuon VisitorDecisionConcurrencyTest.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ParcelHandOverConcurrencyTest {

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

    @Autowired ParcelRepository parcels;
    @Autowired ResidentRepository residents;
    @Autowired PlatformTransactionManager txManager;
    @Autowired JdbcTemplate jdbc;

    private UUID parcelId;
    private UUID residentId;

    /** Tat rollback nen du lieu O LAI that trong DB dev dung chung — don di. */
    @AfterEach
    void cleanUp() {
        if (parcelId != null) jdbc.update("DELETE FROM residence.parcel WHERE id = ?", parcelId);
        if (residentId != null) jdbc.update("DELETE FROM residence.resident WHERE id = ?", residentId);
        parcelId = null;
        residentId = null;
    }

    @Test
    @DisplayName("hai bao ve cung giao -> dung MOT ben doi duoc trang thai")
    void twoGuardsRace_onlyOneWins() throws Exception {
        String idCard = String.valueOf(ThreadLocalRandom.current().nextLong(100_000_000_000L, 999_999_999_999L));
        Resident r = new Resident("Tran Thi Nhan", "A1", "A1-101", "0901000001", null,
                idCard, "FEMALE", "ACTIVE", LocalDate.of(2024, 1, 1), null);
        r.setUserId(UUID.randomUUID());
        residentId = residents.saveAndFlush(r).getId();
        parcelId = parcels.saveAndFlush(new Parcel(r, 1, null, UUID.randomUUID())).getId();

        TransactionTemplate tx = new TransactionTemplate(txManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        var start = new CountDownLatch(1);
        var done = new CountDownLatch(2);
        var updatedTotal = new AtomicInteger();
        var errors = new ConcurrentLinkedQueue<Throwable>();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int i = 0; i < 2; i++) {
                UUID guard = UUID.randomUUID();
                pool.submit(() -> {
                    try {
                        start.await();
                        updatedTotal.addAndGet(tx.execute(s -> parcels.handOverIfOpen(parcelId, guard, Instant.now())));
                    } catch (Throwable t) {
                        errors.add(t);
                    } finally {
                        done.countDown();
                    }
                });
            }
            start.countDown();
            assertThat(done.await(10, TimeUnit.SECONDS)).isTrue();
        } finally {
            pool.shutdownNow();
        }

        assertThat(errors).isEmpty();
        assertThat(updatedTotal.get()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM residence.parcel WHERE id = ?", String.class, parcelId))
                .isEqualTo("PICKED_UP");
    }
}
