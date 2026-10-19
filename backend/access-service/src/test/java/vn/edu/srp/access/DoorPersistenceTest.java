package vn.edu.srp.access;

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

/**
 * Chot V9: thiet bi cua, camera ghep cua theo loi di (gate, direction), canh bao cua khong gan
 * access_event. Chay tren Postgres that, transaction cuon lai sau moi test.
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
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "5");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
    }

    @Autowired DoorDeviceRepository doors;
    @Autowired SecurityCameraRepository cameras;
    @Autowired SecurityAlertRepository alerts;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void sach() {
        cameras.deleteAllInBatch();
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
    void traCuaTheoLoiDi() {
        DoorDevice d = doors.saveAndFlush(new DoorDevice("ESP32-CCCCCC", Instant.now()));
        SecurityCamera c = new SecurityCamera("Cam A", "Sảnh A", "ONLINE", "10.0.0.5", "1080P", "Tapo");
        c.datLoiDi(SecurityCamera.TYPE_RTSP, "rtsp://u:p@10.0.0.5:554/stream2", "SANH_A", "IN", d.getId());
        cameras.saveAndFlush(c);
        SecurityCamera khongGhep = new SecurityCamera("Cam B", "Sảnh A", "ONLINE", "10.0.0.6", "1080P", "Tapo");
        khongGhep.datLoiDi(SecurityCamera.TYPE_KIOSK, null, "SANH_A", "IN", null);
        cameras.saveAndFlush(khongGhep);

        assertThat(cameras.findByGateAndDirectionAndDoorIdIsNotNull("SANH_A", "IN"))
                .extracting(SecurityCamera::getDoorId).containsExactly(d.getId());
        assertThat(cameras.findByGateAndDirectionAndDoorIdIsNotNull("SANH_A", "OUT")).isEmpty();
        assertThat(cameras.findByDoorId(d.getId())).hasSize(1);
    }

    @Test
    void cameraCuMacDinhLaKioskCongChinhChieuVao() {
        SecurityCamera c = cameras.saveAndFlush(new SecurityCamera("Cam D", "Sảnh", "ONLINE", "10.0.0.8", "720P", "Ezviz"));
        SecurityCamera doc = cameras.findById(c.getId()).orElseThrow();
        assertThat(doc.getType()).isEqualTo(SecurityCamera.TYPE_KIOSK);
        assertThat(doc.getGate()).isEqualTo("CONG_CHINH");
        assertThat(doc.getDirection()).isEqualTo("IN");
        assertThat(doc.getDoorId()).isNull();
    }

    @Test
    void rtspPhaiCoUrl() {
        SecurityCamera c = new SecurityCamera("Cam C", "Sảnh", "ONLINE", "10.0.0.7", "1080P", "Tapo");
        c.datLoiDi(SecurityCamera.TYPE_RTSP, null, "SANH_A", "IN", null);
        assertThatThrownBy(() -> cameras.saveAndFlush(c)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void danhSachNoiBoChiLayRtspKhongBaoTri() {
        SecurityCamera chay = new SecurityCamera("Cam R1", "Sảnh", "ONLINE", "10.0.0.11", "1080P", "Tapo");
        chay.datLoiDi(SecurityCamera.TYPE_RTSP, "rtsp://u:p@10.0.0.11:554/stream2", "SANH_A", "IN", null);
        SecurityCamera baoTri = new SecurityCamera("Cam R2", "Sảnh", "MAINTENANCE", "10.0.0.12", "1080P", "Tapo");
        baoTri.datLoiDi(SecurityCamera.TYPE_RTSP, "rtsp://u:p@10.0.0.12:554/stream2", "SANH_A", "IN", null);
        SecurityCamera kiosk = new SecurityCamera("Cam K", "Sảnh", "ONLINE", "10.0.0.13", "1080P", "Tapo");
        cameras.saveAndFlush(chay);
        cameras.saveAndFlush(baoTri);
        cameras.saveAndFlush(kiosk);

        assertThat(cameras.findByTypeAndStatusNot(SecurityCamera.TYPE_RTSP, "MAINTENANCE"))
                .extracting(SecurityCamera::getId).containsExactly(chay.getId());
    }

    @Test
    void ghiKetNoiLuuTrucTuyenVaKhungCuoi() {
        SecurityCamera c = cameras.saveAndFlush(new SecurityCamera("Cam E", "Sảnh", "ONLINE", "10.0.0.14", "720P", "Ezviz"));
        Instant luc = Instant.parse("2026-10-19T09:12:03Z");
        c.ghiKetNoi(true, luc);
        cameras.saveAndFlush(c);
        Integer tt = jdbc.queryForObject(
                "SELECT CASE WHEN truc_tuyen THEN 1 ELSE 0 END FROM security_camera WHERE id = ?", Integer.class, c.getId());
        java.sql.Timestamp khung = jdbc.queryForObject(
                "SELECT khung_cuoi_luc FROM security_camera WHERE id = ?", java.sql.Timestamp.class, c.getId());
        assertThat(tt).isEqualTo(1);
        assertThat(khung.toInstant()).isEqualTo(luc);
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
