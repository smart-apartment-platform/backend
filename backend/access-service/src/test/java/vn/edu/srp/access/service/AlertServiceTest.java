package vn.edu.srp.access.service;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.util.ReflectionTestUtils;
import vn.edu.srp.access.dto.AlertResponse;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import vn.edu.srp.access.exception.AccessApiException;
import vn.edu.srp.access.entity.AccessEvent;
import vn.edu.srp.access.event.AlertChanged;
import vn.edu.srp.access.entity.SecurityAlert;
import vn.edu.srp.access.event.SecurityAlertEvent;
import vn.edu.srp.access.repository.SecurityAlertRepository;
import vn.edu.srp.access.entity.SecurityIncident;
import vn.edu.srp.access.repository.SecurityIncidentRepository;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({AlertService.class, AlertClassifier.class, OutboxRecorder.class})
@ImportAutoConfiguration(JacksonAutoConfiguration.class)
@RecordApplicationEvents
class AlertServiceTest {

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

    @Autowired AlertService service;
    @Autowired SecurityAlertRepository alerts;
    @Autowired SecurityIncidentRepository incidents;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @Autowired ApplicationEvents springEvents;

    private static final UUID BAO_VE = UUID.randomUUID();

    @BeforeEach
    void sach() {
        alerts.deleteAllInBatch();
        jdbc.update("delete from access.outbox where topic = 'security.alerts'");
    }

    private static AccessEvent matLa(String gate) {
        return AccessEvent.faceScan(null, null, null, "IN", "DENIED", "khong nhan ra", 0.1f, gate, null);
    }

    private int soOutbox(String eventType) {
        em.flush(); // outbox.save chua flush; JdbcTemplate doc truc tiep DB
        return jdbc.queryForObject("select count(*) from access.outbox where topic = 'security.alerts' and event_type = ?",
                Integer.class, eventType);
    }

    @Test
    void eventChoPhepKhongTaoGi() {
        AccessEvent ok = AccessEvent.faceScan("r1", "A", "A1-101", "IN", "ALLOWED", null, 0.9f, "G", null);
        assertThat(service.tuEvent(ok)).isEmpty();
        assertThat(alerts.count()).isZero();
        assertThat(springEvents.stream(AlertChanged.class)).isEmpty();
    }

    @Test
    void nguoiLaTaoCanhBaoGhiOutboxVaPhatSuKien() {
        AlertResponse r = service.tuEvent(matLa("CONG_CHINH")).orElseThrow();

        assertThat(r.loai()).isEqualTo("NGUOI_LA");
        assertThat(r.mucDo()).isEqualTo("CAO");
        assertThat(r.soLan()).isEqualTo(1);
        assertThat(alerts.count()).isEqualTo(1);
        assertThat(soOutbox("alert.raised")).isEqualTo(1);
        assertThat(springEvents.stream(AlertChanged.class))
                .singleElement().satisfies(e -> {
                    assertThat(e.type()).isEqualTo(AlertChanged.MOI);
                    assertThat(e.data().id()).isEqualTo(r.id());
                });
    }

    @Test
    void lapLaiTrong60GiayThiGopVaoMotDong() {
        AlertResponse dau = service.tuEvent(matLa("G")).orElseThrow();
        AlertResponse sau = service.tuEvent(matLa("G")).orElseThrow();

        assertThat(sau.id()).isEqualTo(dau.id());
        assertThat(sau.soLan()).isEqualTo(2);
        assertThat(alerts.count()).isEqualTo(1);
        assertThat(soOutbox("alert.repeated")).isEqualTo(1);
    }

    @Test
    void lapLaiSauKhiDaXuLyTaoCanhBaoMoiKhongGhiDe() {
        AlertResponse dau = service.tuEvent(matLa("G")).orElseThrow();
        service.xuLy(dau.id(), "da kiem", BAO_VE);

        AlertResponse sau = service.tuEvent(matLa("G")).orElseThrow();

        assertThat(sau.id()).isNotEqualTo(dau.id());
        assertThat(sau.soLan()).isEqualTo(1);
        SecurityAlert cu = alerts.findById(dau.id()).orElseThrow();
        assertThat(cu.getTrangThai()).isEqualTo(SecurityAlert.DA_XU_LY);
        assertThat(cu.getGhiChu()).isEqualTo("da kiem");
    }

    @Test
    void khacCongThiKhongGop() {
        service.tuEvent(matLa("G1"));
        service.tuEvent(matLa("G2"));
        assertThat(alerts.count()).isEqualTo(2);
    }

    @Test
    void xuLyChuyenMoiSangDaXuLyVaLanHaiBi409() {
        AlertResponse r = service.tuEvent(matLa("G")).orElseThrow();

        AlertResponse xong = service.xuLy(r.id(), "  da kiem tra camera  ", BAO_VE);
        assertThat(xong.trangThai()).isEqualTo(SecurityAlert.DA_XU_LY);
        assertThat(xong.ghiChu()).isEqualTo("da kiem tra camera");
        assertThat(springEvents.stream(AlertChanged.class)).extracting(AlertChanged::type)
                .containsExactly(AlertChanged.MOI, AlertChanged.CAP_NHAT);

        assertThatThrownBy(() -> service.xuLy(r.id(), null, BAO_VE))
                .isInstanceOf(AccessApiException.class)
                .satisfies(ex -> assertThat(((AccessApiException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void xuLyIdKhongCoThi404() {
        assertThatThrownBy(() -> service.xuLy(UUID.randomUUID(), null, BAO_VE))
                .isInstanceOf(AccessApiException.class)
                .satisfies(ex -> assertThat(((AccessApiException) ex).getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void chuyenSuCoTaoIncidentVaLienKet() {
        AlertResponse r = service.tuEvent(matLa("CONG_CHINH")).orElseThrow();

        AlertResponse xong = service.chuyenSuCo(r.id(), "nghi dot nhap", BAO_VE);

        assertThat(xong.trangThai()).isEqualTo(SecurityAlert.DA_CHUYEN_SU_CO);
        assertThat(xong.incidentId()).isNotNull();
        SecurityIncident inc = incidents.findById(xong.incidentId()).orElseThrow();
        assertThat(inc.getIncidentType()).isEqualTo("NGUOI_LA");
        assertThat(inc.getSeverity()).isEqualTo("HIGH");
        assertThat(inc.getLocation()).isEqualTo("CONG_CHINH");
        assertThat(inc.getDescription()).contains("khong nhan ra").contains("nghi dot nhap");
        assertThat(inc.getReporterId()).isEqualTo(BAO_VE);
    }

    @Test
    void chuyenSuCoKhiDaXuLyThi409VaKhongTaoIncident() {
        AlertResponse r = service.tuEvent(matLa("G")).orElseThrow();
        service.xuLy(r.id(), null, BAO_VE);
        long truoc = incidents.count();

        assertThatThrownBy(() -> service.chuyenSuCo(r.id(), null, BAO_VE))
                .isInstanceOf(AccessApiException.class);
        assertThat(incidents.count()).isEqualTo(truoc);
    }

    @Test
    void danhSachTrangThaiSaiThi400() {
        assertThatThrownBy(() -> service.danhSach("LUNG_TUNG", 0, 50))
                .isInstanceOf(AccessApiException.class)
                .satisfies(ex -> assertThat(((AccessApiException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void danhSachVaDemMoi() {
        service.tuEvent(matLa("G1"));
        service.tuEvent(matLa("G2"));
        assertThat(service.danhSach("MOI", 0, 50)).hasSize(2);
        assertThat(service.demMoi()).isEqualTo(2);
    }

    @Test
    void tuEventAnToanKhongNemKhiGhiHong() {
        // Ep loi bang dinh danh vuot 120 ky tu (dinh_danh VARCHAR(120)).
        AccessEvent hong = AccessEvent.faceScan("x".repeat(200), "A", null, "IN", "DENIED", "x", 0.9f, "G", null);
        assertThatCode(() -> service.tuEventAnToan(hong)).doesNotThrowAnyException();
    }

    @Test
    void donCanhBaoQuaHan90Ngay() {
        ReflectionTestUtils.setField(service, "soNgayGiu", 90);
        alerts.saveAndFlush(new SecurityAlert("NGUOI_LA", "CAO", matLa("A"), Instant.now().minusSeconds(91 * 86400L)));
        alerts.saveAndFlush(new SecurityAlert("NGUOI_LA", "CAO", matLa("B"), Instant.now()));

        assertThat(service.donCanhBaoQuaHan()).isEqualTo(1);
        assertThat(alerts.count()).isEqualTo(1);
    }

    // --- V9: cua tu dong mat ket noi ----------------------------------------

    @Test
    void cuaMatKetNoiTaoCanhBaoCaoKhongGanEvent() {
        AlertResponse r = service.cuaMatKetNoi("ESP32-AAAAAA", "Cửa sảnh A", "Cửa mất kết nối").orElseThrow();
        assertThat(r.loai()).isEqualTo("CUA_MAT_KET_NOI");
        assertThat(r.mucDo()).isEqualTo("CAO");
        assertThat(r.dinhDanh()).isEqualTo("ESP32-AAAAAA");
        assertThat(r.accessEventId()).isNull();
        assertThat(soOutbox(SecurityAlertEvent.RAISED)).isEqualTo(1);
    }

    @Test
    void cuaMatKetNoiLapLaiTrong60GiayThiGop() {
        service.cuaMatKetNoi("ESP32-AAAAAA", "Cửa sảnh A", "Cửa mất kết nối");
        AlertResponse lan2 = service.cuaMatKetNoi("ESP32-AAAAAA", "Cửa sảnh A", "Cửa mất kết nối").orElseThrow();
        assertThat(alerts.count()).isEqualTo(1);
        assertThat(lan2.soLan()).isEqualTo(2);
    }

    @Test
    void cuaMatKetNoiAnToanKhongNem() {
        // deviceId qua dai -> vi pham do dai cot, phai nuot loi
        assertThatCode(() -> service.cuaMatKetNoiAnToan("X".repeat(200), "Cửa", "x")).doesNotThrowAnyException();
    }
}
