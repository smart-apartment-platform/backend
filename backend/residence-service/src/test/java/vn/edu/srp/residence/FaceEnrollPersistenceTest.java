package vn.edu.srp.residence;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.controller.ResidentControllerTest;
import vn.edu.srp.residence.repository.ResidentRepository;

/**
 * Hai co dang ky khuon mat tren ho so cu dan (V22__face_enrollment.sql).
 *
 * <p>Chi la co hien thi ("Da dang ky 4 anh"). Vector dac trung khuon mat nam o
 * schema `ai` do ai-service so huu — residence chi so huu QUYEN dang ky. Chay
 * tren Postgres that (khong H2) de xac nhan migration ap dung dung.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class FaceEnrollPersistenceTest {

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

        // Ghim pool nho: Spring TestContext giu moi context da nap (va nguyen pool Hikari
        // cua no) cho den het lan chay, mac dinh 10 ket noi mo san moi context. DB dev chi
        // co max_connections=100.
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "5");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
        // De o day thay vi mot file src/test/resources/application.yml rieng: file do se
        // nam truoc src/main/resources/application.yml tren classpath test (Maven dat
        // target/test-classes truoc target/classes) va Spring Boot chi doc file
        // application.yml DAU TIEN no thay — im lang xoa toan bo cau hinh cua main (bao gom
        // spring.mvc.problemdetails.enabled ma ResidentControllerTest can). Ca module nay
        // chi co dung mot lop test cham DB nen mot file dung chung khong loi duoc gi, ma con
        // gay mat cau hinh nhu vay.
    }

    @Autowired
    private ResidentRepository residents;

    /** Can de flush + clear, buoc doc lai that su cham Postgres. */
    @Autowired
    private jakarta.persistence.EntityManager em;

    @Test
    void cu_dan_moi_mac_dinh_chua_dang_ky_khuon_mat() {
        Resident r = residents.saveAndFlush(new Resident("Nguyen Van A", "A1", "A1-101",
                "0901111111", "a@srp.local", "999900000001", "MALE", "ACTIVE",
                LocalDate.of(2024, 1, 1), null));

        assertThat(r.getFaceEnrolledCount()).isZero();
        assertThat(r.getFaceEnrolledAt()).isNull();
    }

    @Test
    void ghi_va_doc_lai_duoc_hai_co() {
        Resident r = residents.saveAndFlush(new Resident("Nguyen Van B", "A1", "A1-101",
                "0901111112", "b@srp.local", "999900000002", "MALE", "ACTIVE",
                LocalDate.of(2024, 1, 1), null));
        Instant luc = Instant.now();

        r.setFaceEnrolled(4, luc);
        residents.saveAndFlush(r);

        // PHAI clear persistence context truoc khi doc lai. Khong clear thi
        // findById tra ve dung object vua sua trong RAM (session cache) — test
        // se tu so lai gia tri minh vua gan, khong chung minh duoc gi ve viec
        // cot smallint/timestamptz that su luu va doc dung qua JDBC.
        em.flush();
        em.clear();

        Resident doc = residents.findById(r.getId()).orElseThrow();
        assertThat(doc).isNotSameAs(r);   // chot rang day la ban doc MOI
        assertThat(doc.getFaceEnrolledCount()).isEqualTo(4);
        assertThat(doc.getFaceEnrolledAt()).isCloseTo(luc, within(1, ChronoUnit.MILLIS));
    }
}
