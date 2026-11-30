package vn.edu.srp.residence.entity;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import vn.edu.srp.residence.repository.HouseholdInviteRepository;
import vn.edu.srp.residence.repository.HouseholdRepository;
import vn.edu.srp.residence.controller.ResidentControllerTest;
import vn.edu.srp.residence.repository.ResidentRepository;

/**
 * Chot "moi ho nhieu nhat MOT chu ho" nam o tang DB, khong chi o tang service.
 *
 * <p>Luat o service van can (no cho ra loi tieng Viet tu te va bat ca truong hop
 * KHONG co chu ho nao — dieu partial unique index khong dien dat duoc). Nhung mot
 * client khac, mot script sua tay, hay mot dong code sau nay quen goi service deu
 * khong pha duoc rang buoc nay. Chay tren Postgres that (khong H2).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class HouseholdPersistenceTest {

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
    private HouseholdRepository households;

    @Autowired
    private ResidentRepository residents;

    @Autowired
    private HouseholdInviteRepository invites;

    @Test
    void twoHeadsInSameHouseholdRejectedByDb() {
        Household h = new Household("A1-101", LocalDate.of(2023, 1, 15), "APPROVED");
        h.addMember(new HouseholdMember("Nguyen Van A", true, null, LocalDate.of(1985, 5, 12), null, null));
        h.addMember(new HouseholdMember("Tran Thi B", true, null, LocalDate.of(1987, 8, 22), null, null));

        assertThatThrownBy(() -> households.saveAndFlush(h))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void oneHeadAndOneMemberSavesSuccessfully() {
        Household h = new Household("A1-102", LocalDate.of(2023, 1, 15), "APPROVED");
        h.addMember(new HouseholdMember("Le Van C", true, null, LocalDate.of(1985, 5, 12), null, null));
        h.addMember(new HouseholdMember("Le Thi D", false, "SPOUSE", LocalDate.of(1987, 8, 22), null, null));

        households.saveAndFlush(h);
    }

    private static Resident hoSo(String ten, String cccd) {
        return new Resident(ten, "A1", "A1-101", null, null, cccd, "MALE", "ACTIVE", LocalDate.of(2024, 1, 1), null);
    }

    @Test
    void hai_cu_dan_khong_cccd_cung_ton_tai() {
        residents.saveAndFlush(hoSo("Be Mot", null));
        residents.saveAndFlush(hoSo("Be Hai", null));
    }

    @Test
    void cccd_khi_co_van_la_duy_nhat() {
        residents.saveAndFlush(hoSo("Nguoi Mot", "009900000077"));

        assertThatThrownBy(() -> residents.saveAndFlush(hoSo("Nguoi Hai", "009900000077")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void ma_moi_luu_va_xoa_ma_chua_dung_theo_ho_so() {
        Resident r = residents.saveAndFlush(hoSo("Be Moi", null));
        java.time.Instant han = java.time.Instant.now().plusSeconds(3600);
        invites.saveAndFlush(new HouseholdInvite("TESTMA0001", r.getId(), java.util.UUID.randomUUID(), han));
        HouseholdInvite daDung = new HouseholdInvite("TESTMA0002", r.getId(), java.util.UUID.randomUUID(), han);
        daDung.markUsed(java.time.Instant.now());
        invites.saveAndFlush(daDung);

        invites.deleteUnusedByResidentId(r.getId());

        org.assertj.core.api.Assertions.assertThat(invites.findById("TESTMA0001")).isEmpty();
        org.assertj.core.api.Assertions.assertThat(invites.findById("TESTMA0002")).isPresent();
    }
}
