package vn.edu.srp.access.entity;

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
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import vn.edu.srp.access.repository.DoorDeviceRepository;
import vn.edu.srp.access.repository.GateCameraRepository;
import vn.edu.srp.access.repository.GateRepository;

/**
 * Chot V10/V11: bang gate + gate_camera (moi cong toi da mot camera) va security_camera tro lai chi con cot giam sat.
 * Chay tren Postgres that, transaction cuon lai sau moi test.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
public class GatePersistenceTest {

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

    @Autowired GateRepository gates;
    @Autowired GateCameraRepository cameras;
    @Autowired DoorDeviceRepository doors;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void sach() {
        cameras.deleteAllInBatch();
        gates.deleteAllInBatch();
    }

    private Gate cong(String ten, String ma, UUID doorId) {
        return gates.saveAndFlush(new Gate(ten, ma, doorId, Instant.now()));
    }

    @Test
    void tenCongDuyNhatKhongPhanBietHoaThuong() {
        cong("Cổng chính", "CONG_CHINH", null);
        assertThatThrownBy(() -> cong("cổng CHÍNH", "CONG_CHINH_2", null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void maCongDuyNhat() {
        cong("Cổng A", "CONG_A", null);
        assertThatThrownBy(() -> cong("Cổng A khác", "CONG_A", null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void moiCuaToiDaMotCong() {
        DoorDevice d = doors.saveAndFlush(new DoorDevice("ESP32-GATE01", Instant.now()));
        Gate g = cong("Cổng A", "CONG_A", d.getId());
        cong("Cổng B", "CONG_B", null);
        cong("Cổng C", "CONG_C", null);   // nhieu cong khong cua van duoc
        assertThat(gates.findByDoorId(d.getId())).get().extracting(Gate::getId).isEqualTo(g.getId());
        assertThat(gates.findByMa("CONG_A")).isPresent();
        // Loi rang buoc lam hong transaction Postgres -> de cuoi test.
        assertThatThrownBy(() -> cong("Cổng D", "CONG_D", d.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void cameraRtspPhaiCoUrl() {
        Gate g = cong("Cổng A", "CONG_A", null);
        assertThatThrownBy(() -> cameras.saveAndFlush(new GateCamera(g.getId(), "Cam", "RTSP", null, "IN", Instant.now())))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void loaiCameraChiKioskHoacRtsp() {
        Gate g = cong("Cổng A", "CONG_A", null);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO gate_camera (id, gate_id, ten, loai, direction, tao_luc) "
                + "VALUES (?, ?, 'Cam', 'USB', 'IN', now())", UUID.randomUUID(), g.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void chieuCameraChiInHoacOut() {
        Gate g = cong("Cổng A", "CONG_A", null);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO gate_camera (id, gate_id, ten, loai, direction, tao_luc) "
                + "VALUES (?, ?, 'Cam', 'KIOSK', 'UP', now())", UUID.randomUUID(), g.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void moiCongToiDaMotCamera() {
        Gate g = cong("Cổng A", "CONG_A", null);
        cameras.saveAndFlush(new GateCamera(g.getId(), "Kiosk 1", "KIOSK", null, "IN", Instant.now()));
        assertThat(cameras.findByGateId(g.getId())).isPresent();
        assertThatThrownBy(() -> cameras.saveAndFlush(new GateCamera(g.getId(), "Kiosk 2", "KIOSK", null, "OUT", Instant.now())))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void xoaCongXoaLuonCameraQuaCascade() {
        Gate g = cong("Cổng A", "CONG_A", null);
        GateCamera c = cameras.saveAndFlush(new GateCamera(g.getId(), "Kiosk", "KIOSK", null, "IN", Instant.now()));
        jdbc.update("DELETE FROM gate WHERE id = ?", g.getId());
        Integer con = jdbc.queryForObject("SELECT count(*) FROM gate_camera WHERE id = ?", Integer.class, c.getId());
        assertThat(con).isZero();
    }

    @Test
    void traCameraTheoCongVaTheoLoai() {
        Gate a = cong("Cổng A", "CONG_A", null);
        Gate b = cong("Cổng B", "CONG_B", null);
        GateCamera k = cameras.saveAndFlush(new GateCamera(a.getId(), "Kiosk A", "KIOSK", null, "IN", Instant.now()));
        assertThat(cameras.findByGateId(a.getId())).get().extracting(GateCamera::getId).isEqualTo(k.getId());
        GateCamera r = cameras.saveAndFlush(new GateCamera(b.getId(), "Tapo B", "RTSP",
                "rtsp://u:p@10.0.0.5:554/stream2", "OUT", Instant.now()));
        assertThat(cameras.findByGateIdOrderByTaoLucAsc(a.getId())).extracting(GateCamera::getId).containsExactly(k.getId());
        assertThat(cameras.findByLoai("RTSP")).extracting(GateCamera::getId).containsExactly(r.getId());
        assertThat(cameras.findByGateIdIn(List.of(a.getId(), b.getId()))).hasSize(2);
        assertThat(gates.findAllByOrderByTenAsc()).extracting(Gate::getMa).containsExactly("CONG_A", "CONG_B");
        assertThat(gates.findByTenIgnoreCase("cổng a")).isPresent();
    }

    @Test
    void ghiKetNoiLuuTrucTuyenVaKhungCuoi() {
        Gate g = cong("Cổng A", "CONG_A", null);
        GateCamera c = cameras.saveAndFlush(new GateCamera(g.getId(), "Tapo", "RTSP",
                "rtsp://u:p@10.0.0.5:554/stream2", "IN", Instant.now()));
        Instant luc = Instant.parse("2026-10-19T09:12:03Z");
        c.ghiKetNoi(true, luc);
        cameras.saveAndFlush(c);
        Integer tt = jdbc.queryForObject(
                "SELECT CASE WHEN truc_tuyen THEN 1 ELSE 0 END FROM gate_camera WHERE id = ?", Integer.class, c.getId());
        java.sql.Timestamp khung = jdbc.queryForObject(
                "SELECT khung_cuoi_luc FROM gate_camera WHERE id = ?", java.sql.Timestamp.class, c.getId());
        assertThat(tt).isEqualTo(1);
        assertThat(khung.toInstant()).isEqualTo(luc);
    }

    @Test
    void securityCameraKhongConCotV9() {
        List<String> cot = jdbc.queryForList("SELECT column_name FROM information_schema.columns "
                + "WHERE table_schema = 'access' AND table_name = 'security_camera'", String.class);
        assertThat(cot).containsExactlyInAnyOrder("id", "name", "location", "status", "ip_address",
                "resolution", "brand", "created_at", "updated_at", "rtsp_url");
        Integer index = jdbc.queryForObject("SELECT count(*) FROM pg_indexes WHERE schemaname = 'access' "
                + "AND indexname = 'idx_security_camera_loi_di'", Integer.class);
        assertThat(index).isZero();
    }
}
