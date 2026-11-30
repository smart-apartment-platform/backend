package vn.edu.srp.access.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.access.dto.ScanResult;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import vn.edu.srp.access.entity.VisitorRead;
import vn.edu.srp.access.repository.VisitorReadRepository;

/**
 * Tai hien "hai bao ve cung quet mot ma VAO cung mot luc" va chung minh
 * V5__khach_vao_mot_lan.sql la thu duy nhat chan duoc dut khoat. Chay tren Postgres THAT vi
 * partial unique index la thu duoc kiem chung o day — cung khuon PaymentConcurrencyTest ben
 * billing-service.
 *
 * <p>ScanService da co san kiem "da dung chua" o tang ung dung (buoc 5, spec 4.3), nhung do
 * la doc-roi-ghi: hai luong cung doc thay "chua dung" TRUOC KHI luong nao kip ghi xong van
 * lot qua duoc ca hai. Test nay PHAI do truoc khi co V3 — neu xanh ngay tu dau (vi du viet
 * migration truoc) thi khong chung minh duoc index lam gi ca.
 *
 * <p>{@code Propagation.NOT_SUPPORTED} tat transaction boc quanh test cua @DataJpaTest de
 * VisitorRead ghi o luong chinh COMMIT that, hai luong worker (moi luong mot ket noi DB rieng)
 * moi thay duoc — dung khuon PaymentConcurrencyTest.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(ScanService.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ScanConcurrencyTest {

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
    @Autowired ScanService scanService;
    @Autowired VisitorReadRepository visitorReads;
    @Autowired JdbcTemplate jdbc;

    private String code;

    /** Test nay tat rollback (xem chu thich lop) nen du lieu O LAI that trong DB dev dung chung. */
    @AfterEach
    void cleanUp() {
        if (code == null) return;
        jdbc.update("DELETE FROM access.access_event WHERE identifier = ?", code);
        jdbc.update("DELETE FROM access.visitor_read WHERE ma = ?", code);
        code = null;
    }

    @Test
    @DisplayName("hai luong cung quet mot ma IN cung luc -> chi MOT duoc ALLOWED, luong kia DENIED, khong luong nao nhan loi")
    void twoThreads_onlyOneGetsIn() throws Exception {
        code = "CONC" + (System.nanoTime() % 100_000_000L);
        Instant now = Instant.now();
        visitorReads.saveAndFlush(new VisitorRead(code, "Nguyen Van Khach", "A1-101", null,
                now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.HOURS), "HIEU_LUC"));

        int threadCount = 2;
        var start = new CountDownLatch(1);
        var done = new CountDownLatch(threadCount);
        var allowedCount = new AtomicInteger();
        var refusedReasons = new ConcurrentLinkedQueue<String>();
        // Giu lai loi that: mot luong chet vi ly do khac (mat ket noi...) khong duoc lam
        // assert ben duoi vo tinh xanh.
        var errors = new ConcurrentLinkedQueue<Throwable>();
        ExecutorService pool = Executors.newFixedThreadPool(threadCount);

        for (int i = 0; i < threadCount; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    ScanResult r = scanService.scan(code, "IN", "CONG_CHINH", UUID.randomUUID());
                    if (r.allowed()) {
                        allowedCount.incrementAndGet();
                    } else {
                        refusedReasons.add(r.reason());
                    }
                } catch (Exception e) {
                    errors.add(e);
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
        pool.shutdown();

        assertThat(errors)
                .as("khong luong nao duoc phep nhan loi (vi du 500) - ca hai phai nhan ve mot ScanResult tu te")
                .isEmpty();
        assertThat(allowedCount.get())
                .as("dung MOT ma chi duoc vao MOT lan, du hai bao ve quet cung luc")
                .isEqualTo(1);
        assertThat(refusedReasons).containsExactly("ma da duoc su dung");
    }
}
