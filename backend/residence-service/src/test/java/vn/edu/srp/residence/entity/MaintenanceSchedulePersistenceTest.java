package vn.edu.srp.residence.entity;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import vn.edu.srp.residence.repository.ApartmentRepository;
import vn.edu.srp.residence.repository.MaintenanceScheduleRepository;

/** V33__lich_bao_tri.sql va truy van pham vi tren Postgres THAT. Moi test tu rollback. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class MaintenanceSchedulePersistenceTest {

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

    @Autowired MaintenanceScheduleRepository schedules;
    @Autowired ApartmentRepository apartments;

    private final Instant now = Instant.now();
    private final UUID manager = UUID.randomUUID();

    private MaintenanceSchedule luu(String phamVi, String toa, String can, Instant batDau, Instant ketThuc) {
        return schedules.saveAndFlush(new MaintenanceSchedule("BAO_TRI", "t", null, batDau, ketThuc, phamVi, toa, can, manager));
    }

    private String blockLa() { return "T" + ThreadLocalRandom.current().nextInt(100000, 999999); }

    @Test
    void cuDanToaAKhongThayLichToaB() {
        String a = blockLa(), b = blockLa();
        MaintenanceSchedule lichA = luu("TOA", a, null, now.plus(1, ChronoUnit.HOURS), now.plus(2, ChronoUnit.HOURS));
        MaintenanceSchedule lichB = luu("TOA", b, null, now.plus(1, ChronoUnit.HOURS), now.plus(2, ChronoUnit.HOURS));

        assertThat(schedules.findUpcomingFor(now, a, a + "-101")).extracting(MaintenanceSchedule::getId)
                .contains(lichA.getId()).doesNotContain(lichB.getId());
    }

    @Test
    void lichCanHoChiCanDoThayVaTatCaToanToaDuocThay() {
        String toa = blockLa();
        MaintenanceSchedule can101 = luu("CAN_HO", null, toa + "-101", now.plus(1, ChronoUnit.HOURS), now.plus(2, ChronoUnit.HOURS));
        MaintenanceSchedule toanToa = luu("TOAN_TOA", null, null, now.plus(1, ChronoUnit.HOURS), now.plus(2, ChronoUnit.HOURS));

        assertThat(schedules.findUpcomingFor(now, toa, toa + "-101")).extracting(MaintenanceSchedule::getId)
                .contains(can101.getId(), toanToa.getId());
        assertThat(schedules.findUpcomingFor(now, toa, toa + "-102")).extracting(MaintenanceSchedule::getId)
                .contains(toanToa.getId()).doesNotContain(can101.getId());
    }

    @Test
    void lichDaHuyHoacDaKetThucBiAn() {
        String toa = blockLa();
        MaintenanceSchedule daHuy = luu("TOA", toa, null, now.plus(1, ChronoUnit.HOURS), now.plus(2, ChronoUnit.HOURS));
        daHuy.huy();
        MaintenanceSchedule daXong = luu("TOA", toa, null, now.minus(3, ChronoUnit.HOURS), now.minus(1, ChronoUnit.HOURS));
        MaintenanceSchedule dangDienRa = luu("TOA", toa, null, now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.HOURS));
        schedules.flush();

        assertThat(schedules.findUpcomingFor(now, toa, toa + "-101")).extracting(MaintenanceSchedule::getId)
                .containsExactly(dangDienRa.getId());
    }

    @Test
    void layMaCanTheoToa() {
        String toa = blockLa();
        apartments.saveAndFlush(new Apartment(toa + "-101", toa, (short) 1, BigDecimal.TEN, (short) 1, (short) 1, "VACANT", 0L, null));
        apartments.saveAndFlush(new Apartment(toa + "-102", toa, (short) 1, BigDecimal.TEN, (short) 1, (short) 1, "VACANT", 0L, null));

        assertThat(schedules.apartmentCodesOfBlock(toa)).containsExactly(toa + "-101", toa + "-102");
        assertThat(schedules.apartmentExists(toa + "-101")).isTrue();
        assertThat(schedules.apartmentExists(toa + "-999")).isFalse();
    }

    @Test
    void toaKhopKhongPhanBietHoaThuongVaKhoangTrang() {
        String toa = blockLa();   // T123456 - chu T hoa
        apartments.saveAndFlush(new Apartment(toa + "-101", toa, (short) 1, BigDecimal.TEN, (short) 1, (short) 1, "VACANT", 0L, null));
        MaintenanceSchedule lich = luu("TOA", toa, null, now.plus(1, ChronoUnit.HOURS), now.plus(2, ChronoUnit.HOURS));

        assertThat(schedules.canonicalBlocks(" " + toa.toLowerCase() + " ")).containsExactly(toa);
        assertThat(schedules.canonicalBlocks("KHONGCO")).isEmpty();
        assertThat(schedules.findUpcomingFor(now, toa.toLowerCase(), toa + "-101")).extracting(MaintenanceSchedule::getId)
                .contains(lich.getId());
    }

    @Test
    void checkChanKetThucKhongSauBatDauVaPhamViThieuCot() {
        assertThatThrownBy(() -> luu("TOAN_TOA", null, null, now, now))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void checkChanPhamViToaKhongCoToa() {
        assertThatThrownBy(() -> luu("TOA", null, null, now, now.plus(1, ChronoUnit.HOURS)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
