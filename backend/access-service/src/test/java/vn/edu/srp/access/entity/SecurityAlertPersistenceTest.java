package vn.edu.srp.access.entity;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import vn.edu.srp.access.repository.SecurityAlertRepository;

/**
 * Chot bang security_alert (V8): CHECK, truy van gop 60 giay (ke ca cong null) va cap nhat
 * co dieu kien "chi tu MOI". Chay tren Postgres that, transaction cuon lai sau moi test.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class SecurityAlertPersistenceTest {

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

    @Autowired SecurityAlertRepository alerts;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void sach() { alerts.deleteAllInBatch(); }

    private static AccessEvent matLa(String gate) {
        return AccessEvent.faceScan(null, null, null, "IN", "DENIED", "khong nhan ra", 0.1f, gate, null);
    }

    @Test
    void luuVaDocLaiDuCot() {
        Instant now = Instant.now();
        AccessEvent e = matLa("CONG_CHINH");
        SecurityAlert a = alerts.saveAndFlush(new SecurityAlert("NGUOI_LA", "CAO", e, now));

        SecurityAlert doc = alerts.findById(a.getId()).orElseThrow();
        assertThat(doc.getDinhDanh()).isEqualTo("UNKNOWN");
        assertThat(doc.getCong()).isEqualTo("CONG_CHINH");
        assertThat(doc.getMoTa()).isEqualTo("khong nhan ra");
        assertThat(doc.getAccessEventId()).isEqualTo(e.getId());
        assertThat(doc.getSoLan()).isEqualTo(1);
        assertThat(doc.getTrangThai()).isEqualTo(SecurityAlert.MOI);
    }

    @Test
    void checkChanLoaiLa() {
        UUID id = UUID.randomUUID();
        assertThatThrownBy(() -> jdbc.update("""
                insert into access.security_alert (id, loai, muc_do, dinh_danh, mo_ta, access_event_id,
                  so_lan, lan_dau, lan_cuoi, trang_thai)
                values (?, 'BAY_BA', 'CAO', 'x', 'x', ?, 1, now(), now(), 'MOI')""", id, id))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void timDeGopTheoCuaSoVaCongNull() {
        Instant now = Instant.now();
        alerts.saveAndFlush(new SecurityAlert("NGUOI_LA", "CAO", matLa(null), now.minusSeconds(30)));
        alerts.saveAndFlush(new SecurityAlert("NGUOI_LA", "CAO", matLa("CONG_PHU"), now.minusSeconds(90)));

        assertThat(alerts.timDeGop("NGUOI_LA", "UNKNOWN", null, now.minusSeconds(60))).hasSize(1);
        // Ngoai cua so 60s thi khong gop.
        assertThat(alerts.timDeGop("NGUOI_LA", "UNKNOWN", "CONG_PHU", now.minusSeconds(60))).isEmpty();
        // Khac cong thi khong gop.
        assertThat(alerts.timDeGop("NGUOI_LA", "UNKNOWN", "CONG_CHINH", now.minusSeconds(60))).isEmpty();
    }

    @Test
    void timDeGopBoQuaCanhBaoDaXuLy() {
        Instant now = Instant.now();
        SecurityAlert a = alerts.saveAndFlush(new SecurityAlert("NGUOI_LA", "CAO", matLa("G"), now));
        alerts.chotTuMoi(a.getId(), SecurityAlert.DA_XU_LY, UUID.randomUUID(), now, null, null);

        assertThat(alerts.timDeGop("NGUOI_LA", "UNKNOWN", "G", now.minusSeconds(60))).isEmpty();
    }

    @Test
    void chotTuMoiChiThanhCongMotLan() {
        Instant now = Instant.now();
        SecurityAlert a = alerts.saveAndFlush(new SecurityAlert("NGUOI_LA", "CAO", matLa("G"), now));
        UUID nguoi = UUID.randomUUID();

        assertThat(alerts.chotTuMoi(a.getId(), SecurityAlert.DA_XU_LY, nguoi, now, "da kiem", null)).isEqualTo(1);
        assertThat(alerts.chotTuMoi(a.getId(), SecurityAlert.DA_XU_LY, nguoi, now, "lan 2", null)).isEqualTo(0);

        SecurityAlert doc = alerts.findById(a.getId()).orElseThrow();
        assertThat(doc.getTrangThai()).isEqualTo(SecurityAlert.DA_XU_LY);
        assertThat(doc.getGhiChu()).isEqualTo("da kiem");
        assertThat(doc.getNguoiXuLy()).isEqualTo(nguoi);
    }

    @Test
    void tangLapLaiChiKhiConMoi() {
        Instant now = Instant.now();
        SecurityAlert a = alerts.saveAndFlush(new SecurityAlert("NGUOI_LA", "CAO", matLa("G"), now));

        assertThat(alerts.tangLapLai(a.getId(), now.plusSeconds(5))).isEqualTo(1);
        assertThat(alerts.findById(a.getId()).orElseThrow().getSoLan()).isEqualTo(2);

        alerts.chotTuMoi(a.getId(), SecurityAlert.DA_XU_LY, UUID.randomUUID(), now, "da kiem", null);
        assertThat(alerts.tangLapLai(a.getId(), now.plusSeconds(10))).isEqualTo(0);

        SecurityAlert doc = alerts.findById(a.getId()).orElseThrow();
        assertThat(doc.getTrangThai()).isEqualTo(SecurityAlert.DA_XU_LY);
        assertThat(doc.getGhiChu()).isEqualTo("da kiem");
        assertThat(doc.getSoLan()).isEqualTo(2);
    }

    @Test
    void danhSachVaDemTheoTrangThai() {
        Instant now = Instant.now();
        alerts.saveAndFlush(new SecurityAlert("NGUOI_LA", "CAO", matLa("A"), now.minusSeconds(10)));
        alerts.saveAndFlush(new SecurityAlert("NGUOI_LA", "CAO", matLa("B"), now));

        assertThat(alerts.countByTrangThai(SecurityAlert.MOI)).isEqualTo(2);
        assertThat(alerts.findByTrangThaiOrderByLanCuoiDesc(SecurityAlert.MOI, PageRequest.of(0, 50)))
                .extracting(SecurityAlert::getCong).containsExactly("B", "A");
    }

    @Test
    void xoaCuHonChiXoaDongQuaHan() {
        Instant now = Instant.now();
        alerts.saveAndFlush(new SecurityAlert("NGUOI_LA", "CAO", matLa("A"), now.minusSeconds(100 * 86400L)));
        alerts.saveAndFlush(new SecurityAlert("NGUOI_LA", "CAO", matLa("B"), now));

        assertThat(alerts.xoaCuHon(now.minusSeconds(90 * 86400L))).isEqualTo(1);
        assertThat(alerts.findAll()).extracting(SecurityAlert::getCong).containsExactly("B");
    }
}
