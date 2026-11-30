package vn.edu.srp.billing.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import vn.edu.srp.billing.dto.PayResponse;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.repository.IdempotencyKeyRepository;
import vn.edu.srp.billing.controller.PaymentController;

/**
 * Kiem chung CLAIM-FIRST tren Postgres THAT, gom hai bat bien ma mock KHONG chung minh duoc:
 *
 * <ol>
 *   <li>Hai luong cung Idempotency-Key vao dong thoi -> viec nghiep vu chi chay DUNG MOT LAN.
 *       IdempotencyServiceTest mock repo.acquireLock tra ve 0/1 theo kich ban ep san, chi chung
 *       minh duoc nhanh re logic doc "acquireLock==0 thi khong chay", khong chung minh duoc
 *       INSERT ... ON CONFLICT DO NOTHING that su serialize hai transaction chay THAT SU dong
 *       thoi tren hai ket noi DB khac nhau.</li>
 *   <li>{@code @Transactional(REQUIRES_NEW)} tren {@link IdempotencyKeyRepository#acquireLock}
 *       COMMIT NGAY, khong doi transaction bao quanh (luong mot duoc boc trong mot transaction
 *       ngoai gia lap {@code @Transactional} cua ham nghiep vu se goi no o Task 10) ket thuc.
 *       Day chinh la cho chung minh proxy chay THAT: neu acquireLock chi la annotation vo tac
 *       dung (vi du bi self-invocation nuot, hoac vo tinh sua lai thanh propagation mac dinh
 *       REQUIRED nen no nhap vao transaction ngoai dang mo cua luong mot), INSERT ... ON CONFLICT
 *       cua luong hai se bi Postgres CHAN (doi khoa hang) cho toi khi transaction ngoai cua luong
 *       mot ket thuc, thay vi tra 409 NGAY nhu mot SELECT binh thuong tren hang da commit. Test
 *       do do khang dinh CA hanh vi (chi chay mot lan) LAN thoi gian (luong hai khong bi cham).</li>
 * </ol>
 *
 * <p>{@code Propagation.NOT_SUPPORTED} tat transaction boc quanh test cua @DataJpaTest de moi
 * loi goi tu mo va tu commit transaction cua no, dung nhu khi chay that. Doi lai, du lieu O LAI
 * trong DB dev sau khi chay nen phai tu don o @AfterEach.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({IdempotencyService.class, IdempotencyConcurrencyPersistenceTest.Beans.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class IdempotencyConcurrencyPersistenceTest {

    @DynamicPropertySource
    static void datasourceProps(DynamicPropertyRegistry registry) {
        String url = System.getenv().getOrDefault("TEST_DB_URL", "jdbc:postgresql://localhost:55432/srp");
        String user = System.getenv().getOrDefault("TEST_DB_USER", "billing_user");
        String pass = System.getenv().getOrDefault("TEST_DB_PASSWORD", "billing_dev");
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> user);
        registry.add("spring.datasource.password", () -> pass);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.schemas", () -> "billing");
        registry.add("spring.flyway.default-schema", () -> "billing");
        registry.add("spring.flyway.create-schemas", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> "billing");
        // SQL tho trong test khong ghi schema. May dev chay bang user rieng cua dich vu (search_path do
        // init.sql dat); CI chay bang user `srp` khong co search_path do -> dat cho tung ket noi.
        registry.add("spring.datasource.hikari.connection-init-sql", () -> "SET search_path TO billing");
    }

    /** @DataJpaTest khong keo Jackson auto-config vao; IdempotencyService can mot ObjectMapper. */
    @TestConfiguration
    static class Beans {
        @Bean ObjectMapper objectMapper() { return new ObjectMapper(); }
    }

    @Autowired IdempotencyService service;
    @Autowired PlatformTransactionManager txManager;
    @Autowired JdbcTemplate jdbc;

    private String usedKey;

    @AfterEach
    void cleanUp() {
        if (usedKey == null) return;
        jdbc.update("DELETE FROM billing.idempotency_key WHERE key = ?", usedKey);
        usedKey = null;
    }

    @Test
    @DisplayName("hai luong cung Idempotency-Key: viec chi chay MOT lan, luong sau nhan 409 NGAY du luong truoc con dang trong transaction ngoai chua commit")
    void twoThreadsSameKey_runsOnceWithoutWaitingOuterTx() throws Exception {
        String key = "CONC-" + UUID.randomUUID();
        usedKey = key;
        String body = "{\"a\":1}";

        AtomicInteger actualRunCount = new AtomicInteger();
        CountDownLatch thread1AcquiredLock = new CountDownLatch(1);
        CountDownLatch allowThread1ToFinish = new CountDownLatch(1);
        long outerTxHoldMs = 3000;

        TransactionTemplate txTemplate = new TransactionTemplate(txManager);
        ExecutorService pool = Executors.newFixedThreadPool(1);

        // Luong mot: boc service.chay() trong MOT transaction ngoai gia lap ham nghiep vu cua
        // Task 10 (vi du mot @Transactional PaymentController). viec CO CHU DINH block toi khi
        // luong hai (ben duoi) da kiem tra xong, de dam bao luc luong hai toi, hang khoa da
        // COMMIT (acquireLock) nhung ket qua CHUA ghi (recordResult chua chay) va transaction ngoai
        // VAN CON MO — dung kich ban "yeu cau truoc CHUA xong" cua IdempotencyServiceTest nhung
        // tren Postgres that.
        Future<Object> thread1 = pool.submit(() -> txTemplate.execute(status -> {
            Object r = service.run(key, "/pay/momo", body, HttpStatus.OK, Object.class, () -> {
                actualRunCount.incrementAndGet();
                thread1AcquiredLock.countDown();
                try {
                    allowThread1ToFinish.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return new PayResponse("https://momo.vn/luong-mot");
            });
            return r;
        }));

        // Cho den khi viec cua luong mot da BAT DAU chay: tuc la repo.acquireLock() da tra ve 1,
        // nghia la (neu REQUIRES_NEW that su hoat dong) hang khoa da COMMIT that, du transaction
        // ngoai cua luong mot van con mo phia tren VA viec van chua tra ve ket qua.
        assertThat(thread1AcquiredLock.await(5, TimeUnit.SECONDS)).isTrue();

        // Luong hai chay TREN THREAD CHINH cua test, KHONG boc transaction nao — dung mot HTTP
        // request thu hai toi cung endpoint trong luc request dau con dang xu ly. Neu acquireLock
        // that su la REQUIRES_NEW da COMMIT, day chi la mot SELECT tren hang da commit -> nhanh.
        // Neu acquireLock vo tinh chay trong transaction NGOAI (self-invocation nuot mat REQUIRES_NEW),
        // INSERT ... ON CONFLICT cua luong hai se bi Postgres CHAN cho toi khi transaction ngoai
        // cua luong mot ket thuc — lo ra ngay o thoi gian cho ben duoi.
        long thread2StartMs = System.currentTimeMillis();
        Throwable thread2Error = catchThrowable(() -> service.run(key, "/pay/momo", body, HttpStatus.OK, Object.class, () -> {
            actualRunCount.incrementAndGet();
            return new PayResponse("khong duoc chay toi day");
        }));
        long thread2DurationMs = System.currentTimeMillis() - thread2StartMs;

        allowThread1ToFinish.countDown();
        Object thread1Result = thread1.get(5, TimeUnit.SECONDS);
        pool.shutdown();

        assertThat(actualRunCount.get())
                .as("viec nghiep vu chi duoc phep chay DUNG MOT LAN cho ca hai luong cung khoa")
                .isEqualTo(1);
        assertThat(((PayResponse) thread1Result).payUrl()).isEqualTo("https://momo.vn/luong-mot");
        assertThat(thread2Error)
                .as("luong hai phai bi chan boi ban ghi khoa DA COMMIT, khong phai loi khac")
                .isInstanceOf(ApiException.class);
        assertThat(((ApiException) thread2Error).getStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(thread2DurationMs)
                .as("luong hai phai nhan 409 NGAY (duoi 1.5s) thay vi bi Postgres chan cho toi khi "
                        + "transaction NGOAI cua luong mot ket thuc (%dms sau) — day la bang chung "
                        + "REQUIRES_NEW da COMMIT that, khong phai chi la mot annotation vo tac dung "
                        + "do bi self-invocation hoac nham propagation mac dinh", outerTxHoldMs)
                .isLessThan(outerTxHoldMs / 2);
    }
}
