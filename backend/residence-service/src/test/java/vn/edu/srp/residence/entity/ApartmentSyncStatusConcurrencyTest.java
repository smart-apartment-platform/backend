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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import vn.edu.srp.residence.repository.ApartmentRepository;
import vn.edu.srp.residence.service.ApartmentService;
import vn.edu.srp.residence.repository.ResidentRepository;
import vn.edu.srp.residence.service.ResidentService;

/**
 * Tai hien dung kich ban lost update cua syncStatus (Finding 1): hai giao dich cung
 * MOT can ho xen ke nhau duoi READ COMMITTED, moi ben doc mot snapshot so cu dan cu roi
 * cung ket luan sai "khong doi" — mot ben ghi sai gia tri, ben kia bo qua khong ghi lai.
 * Chay tren Postgres THAT vi day la hanh vi cua isolation level that, khong the gia lap
 * bang mock.
 *
 * <p>Giong PaymentConcurrencyTest: ghi THANG qua repository, khong di qua ApartmentService/
 * ResidentService. syncStatus la MOT khoi @Transactional nguyen ven nen khong the tam
 * dung giua chung ma khong dam vao code san xuat — test tu dung TransactionTemplate
 * (PROPAGATION_REQUIRES_NEW) de lam lai chinh xac cac buoc cua no (flush cu dan, doc can ho,
 * dem cu dan ACTIVE, so sanh, ghi neu doi) va dieu khien duoc diem "da doc xong, chua ghi"
 * cua tung luong bang CountDownLatch.
 *
 * <p>@DataJpaTest mac dinh boc moi test trong mot transaction roi rollback cuoi cung —
 * Propagation.NOT_SUPPORTED tat no de hai luong worker (moi luong mot ket noi DB rieng)
 * thay du lieu that cua nhau, dung nhu ly do PaymentConcurrencyTest da giai thich.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ApartmentSyncStatusConcurrencyTest {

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

        // Ghim pool nho nhu HouseholdPersistenceTest: hai luong worker (moi luong giu mot
        // ket noi, co luc giu ca luc dang bi khoa chan) cong voi luong test chinh can toi da
        // ba ket noi dong thoi — 5 la du va khong cham max_connections=100 cua DB dev.
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "5");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
    }

    @Autowired ApartmentRepository apartments;
    @Autowired ResidentRepository residents;
    @Autowired PlatformTransactionManager txManager;
    @Autowired JdbcTemplate jdbc;

    private String apartmentCode;

    /**
     * Test nay tat rollback (xem chu thich lop) nen du lieu O LAI that trong DB dev dung
     * chung — don di, cung ly do voi PaymentConcurrencyTest.
     */
    @AfterEach
    void cleanUp() {
        if (apartmentCode == null) return;
        jdbc.update("DELETE FROM residence.resident WHERE apartment_code = ?", apartmentCode);
        jdbc.update("DELETE FROM residence.apartment WHERE code = ?", apartmentCode);
        apartmentCode = null;
    }

    @Test
    @DisplayName("hai giao dich cung can ho xen ke -> khong duoc mat cap nhat: con dang co nguoi o phai la OCCUPIED")
    void interleavedTransactionsDoNotLoseUpdate() throws Exception {
        // Ma can ho rieng cho tung lan chay, tranh dung ma cu con sot lai tu lan chay truoc.
        apartmentCode = "CX-" + (System.nanoTime() % 1_000_000);
        Apartment apartment = apartments.saveAndFlush(new Apartment(apartmentCode, "CX", (short) 1,
                new BigDecimal("50.0"), (short) 2, (short) 1, "OCCUPIED", 1_000_000L, null));
        UUID apartmentId = apartment.getId();
        // id_card la VARCHAR(20) va UNIQUE: chi lay phan du cua nanoTime cho vua cot.
        String suffix = String.valueOf(System.nanoTime() % 100_000_000L);
        Resident r1 = residents.saveAndFlush(new Resident("Nguoi thu nhat", "CX", apartmentCode,
                null, null, "ID1-" + suffix, "MALE", "ACTIVE",
                LocalDate.now(), null));

        TransactionTemplate txTemplate = new TransactionTemplate(txManager);
        txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        // aHasRead: bao B biet A da doc xong can ho (co khoa hay khong tuy phien ban dang test).
        // bHasRead: bao A biet B da doc xong — CHI ban duoc neu doc cua B khong bi khoa chan.
        var aHasRead = new CountDownLatch(1);
        var bHasRead = new CountDownLatch(1);
        var errors = new ConcurrentLinkedQueue<Throwable>();
        ExecutorService pool = Executors.newFixedThreadPool(2);

        // tx A: mo phong ResidentService.update() chuyen R1 di roi goi syncStatus.
        Runnable txA = () -> {
            try {
                txTemplate.executeWithoutResult(status -> {
                    Resident r = residents.findById(r1.getId()).orElseThrow();
                    r.setStatus("MOVED_OUT");
                    residents.saveAndFlush(r);

                    Apartment a = apartments.findByCodeForUpdate(apartmentCode).orElseThrow();
                    aHasRead.countDown();
                    long activeCount = residents.countByApartmentCodeAndStatus(apartmentCode, "ACTIVE");

                    // Doi B kip doc truoc khi A ghi, dung thu tu xen ke cua Finding 1. Neu
                    // findByCodeDeGhi co khoa, B dang bi chan trong chinh cau SELECT cua no
                    // nen se KHONG bao gio ban trong 800ms nay — do la hanh vi DUNG, khong
                    // phai loi: A cu tiep tuc va giai phong khoa bang cach commit.
                    awaitQuietly(bHasRead, 800);

                    String newStatus = activeCount > 0 ? "OCCUPIED" : "VACANT";
                    if (!newStatus.equals(a.getStatus())) {
                        a.setStatus(newStatus);
                    }
                });
            } catch (Throwable e) {
                errors.add(e);
            }
        };

        // tx B: mo phong ResidentService.create() them R2 ACTIVE cung can ho roi goi
        // syncStatus. Chi bat dau SAU khi A da doc xong can ho, dung thu tu bang xen ke.
        Runnable txB = () -> {
            try {
                awaitQuietly(aHasRead, 5_000);
                txTemplate.executeWithoutResult(status -> {
                    residents.saveAndFlush(new Resident("Nguoi thu hai", "CX", apartmentCode,
                            null, null, "ID2-" + suffix, "FEMALE", "ACTIVE",
                            LocalDate.now(), null));

                    // Neu findByCodeDeGhi co khoa: cau SELECT nay tu no BI CHAN o day cho
                    // toi khi A commit — dung diem ma ban fix phai bao ve.
                    Apartment b = apartments.findByCodeForUpdate(apartmentCode).orElseThrow();
                    bHasRead.countDown();
                    long activeCount = residents.countByApartmentCodeAndStatus(apartmentCode, "ACTIVE");

                    String newStatus = activeCount > 0 ? "OCCUPIED" : "VACANT";
                    if (!newStatus.equals(b.getStatus())) {
                        b.setStatus(newStatus);
                    }
                });
            } catch (Throwable e) {
                errors.add(e);
            }
        };

        pool.submit(txA);
        pool.submit(txB);
        pool.shutdown();
        assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
        assertThat(errors).as("ca hai luong phai chay xong khong ngoai le").isEmpty();

        long finalActiveCount = residents.countByApartmentCodeAndStatus(apartmentCode, "ACTIVE");
        assertThat(finalActiveCount).as("R2 van dang ACTIVE, R1 da MOVED_OUT").isEqualTo(1);

        Apartment result = apartments.findById(apartmentId).orElseThrow();
        assertThat(result.getStatus())
                .as("con nguoi o (R2) nhung khong duoc mat cap nhat thanh VACANT")
                .isEqualTo("OCCUPIED");
    }

    private static void awaitQuietly(CountDownLatch latch, long millis) {
        try {
            latch.await(millis, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
