package vn.edu.srp.access.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import vn.edu.srp.access.entity.DoorDevice;
import vn.edu.srp.access.repository.DoorDeviceRepository;
import vn.edu.srp.access.repository.GateCameraRepository;
import vn.edu.srp.access.entity.GatePersistenceTest;
import vn.edu.srp.access.repository.GateRepository;
import vn.edu.srp.access.entity.SecurityAlert;
import vn.edu.srp.access.repository.SecurityAlertRepository;

/**
 * Chot V9: thiet bi cua, canh bao cua khong gan access_event. Cong + camera quet mat (V10) o
 * GatePersistenceTest. Chay tren Postgres that, transaction cuon lai sau moi test.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class DoorPersistenceTest {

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

    @Autowired DoorDeviceRepository doors;
    @Autowired GateCameraRepository gateCameras;
    @Autowired GateRepository gates;
    @Autowired SecurityAlertRepository alerts;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void sach() {
        gateCameras.deleteAllInBatch();
        gates.deleteAllInBatch();
        doors.deleteAllInBatch();
        alerts.deleteAllInBatch();
    }

    @Test
    void thietBiMoiLaChoDuyetVaDeviceIdLaDuyNhat() {
        doors.saveAndFlush(new DoorDevice("ESP32-AAAAAA", Instant.now()));
        assertThat(doors.findByDeviceId("ESP32-AAAAAA")).get()
                .extracting(DoorDevice::getTrangThai).isEqualTo(DoorDevice.CHO_DUYET);
        assertThatThrownBy(() -> doors.saveAndFlush(new DoorDevice("ESP32-AAAAAA", Instant.now())))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void hoatDongPhaiCoTen() {
        DoorDevice d = doors.saveAndFlush(new DoorDevice("ESP32-BBBBBB", Instant.now()));
        assertThatThrownBy(() -> jdbc.update("UPDATE door_device SET trang_thai = 'HOAT_DONG' WHERE id = ?", d.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void canhBaoCuaKhongCanAccessEvent() {
        SecurityAlert a = alerts.saveAndFlush(SecurityAlert.cuaMatKetNoi("ESP32-DDDDDD", "Cửa sảnh A",
                "Cửa mất kết nối", Instant.now()));
        SecurityAlert doc = alerts.findById(a.getId()).orElseThrow();
        assertThat(doc.getAccessEventId()).isNull();
        assertThat(doc.getLoai()).isEqualTo("CUA_MAT_KET_NOI");
        assertThat(doc.getMucDo()).isEqualTo("CAO");
        assertThat(doc.getDinhDanh()).isEqualTo("ESP32-DDDDDD");
    }
}
