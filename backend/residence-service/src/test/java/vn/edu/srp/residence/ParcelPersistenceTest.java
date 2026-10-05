package vn.edu.srp.residence;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Rang buoc cua V25__don_hang.sql tren Postgres THAT, va cac truy van cua ParcelRepository /
 * ResidentRepository.searchParcelRecipients. Moi test tu rollback.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class ParcelPersistenceTest {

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
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "5");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
    }

    @Autowired ParcelRepository parcels;
    @Autowired ResidentRepository residents;
    @Autowired JdbcTemplate jdbc;

    /** CCCD ngau nhien: DB dev dung chung, idCard la UNIQUE. */
    private Resident saveResident(String fullName, String apartmentCode, String phone, String status, boolean withAccount) {
        String idCard = String.valueOf(ThreadLocalRandom.current().nextLong(100_000_000_000L, 999_999_999_999L));
        Resident r = new Resident(fullName, apartmentCode.substring(0, 2), apartmentCode, phone, null,
                idCard, "MALE", status, LocalDate.of(2024, 1, 1), null);
        if (withAccount) r.setUserId(UUID.randomUUID());
        return residents.saveAndFlush(r);
    }

    private Parcel saveParcel(Resident r) {
        return parcels.saveAndFlush(new Parcel(r, 2, "Shopee", UUID.randomUUID()));
    }

    @Test
    @DisplayName("don moi o trang thai WAITING, chup ten va ma can cua nguoi nhan")
    void newParcelIsWaiting() {
        Resident r = saveResident("Tran Thi Nhan", "A1-101", "0901000001", "ACTIVE", true);
        Parcel p = saveParcel(r);

        var row = jdbc.queryForMap("SELECT status, resident_name, apartment_code, recipient_user_id "
                + "FROM residence.parcel WHERE id = ?", p.getId());
        assertThat(row.get("status")).isEqualTo("WAITING");
        assertThat(row.get("resident_name")).isEqualTo("Tran Thi Nhan");
        assertThat(row.get("apartment_code")).isEqualTo("A1-101");
        assertThat(row.get("recipient_user_id")).isEqualTo(r.getUserId());
    }

    @Test
    @DisplayName("quantity = 0 -> DB tu choi")
    void zeroQuantityRejected() {
        Parcel p = saveParcel(saveResident("Tran Thi Nhan", "A1-101", "0901000001", "ACTIVE", true));

        assertThatThrownBy(() -> jdbc.update("UPDATE residence.parcel SET quantity = 0 WHERE id = ?", p.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("status la -> DB tu choi")
    void unknownStatusRejected() {
        Parcel p = saveParcel(saveResident("Tran Thi Nhan", "A1-101", "0901000001", "ACTIVE", true));

        assertThatThrownBy(() -> jdbc.update("UPDATE residence.parcel SET status = 'LOST' WHERE id = ?", p.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("PICKED_UP ma thieu closed_by -> DB tu choi")
    void pickedUpWithoutCloserRejected() {
        Parcel p = saveParcel(saveResident("Tran Thi Nhan", "A1-101", "0901000001", "ACTIVE", true));

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE residence.parcel SET status = 'PICKED_UP', closed_at = now() WHERE id = ?", p.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("REQUESTED ma thieu requested_at -> DB tu choi")
    void requestedWithoutTimestampRejected() {
        Parcel p = saveParcel(saveResident("Tran Thi Nhan", "A1-101", "0901000001", "ACTIVE", true));

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE residence.parcel SET status = 'REQUESTED' WHERE id = ?", p.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
