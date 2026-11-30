package vn.edu.srp.access;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import vn.edu.srp.access.entity.AccessEvent;
import vn.edu.srp.access.repository.AccessEventRepository;
import vn.edu.srp.access.service.AccessSecurityService;
import vn.edu.srp.access.entity.BillingOverdueRead;
import vn.edu.srp.access.repository.BillingOverdueReadRepository;
import vn.edu.srp.access.service.ScanService;
import vn.edu.srp.access.entity.VisitorRead;
import vn.edu.srp.access.repository.VisitorReadRepository;

/**
 * Chot cac CHECK constraint cua access_event nam o tang DB, khong chi o tang service —
 * mot client khac hay mot dong code sau nay quen goi service van khong pha duoc rang buoc
 * o day. Chay tren Postgres that (khong H2, vi H2 khong mo phong dung CHECK phuc tap).
 *
 * <p>Bang nay dung chung voi luong verify cua AccessSecurityService sau khi gop hai bang
 * access_event lam mot. Vi vay rang buoc "tu choi phai co ly do" CHI ap cho hang do
 * ScanService ghi (access_method = 'GATE_SCAN') — xem test cuoi.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class AccessSchemaPersistenceTest {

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

        // Ghim pool nho: Spring TestContext giu moi context da nap (va nguyen pool Hikari
        // cua no) cho den het lan chay, mac dinh 10 ket noi mo san moi context. DB dev chi
        // co max_connections=100 (giong HouseholdPersistenceTest ben residence-service).
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "5");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
        // De o day thay vi mot file src/test/resources/application.yml rieng: file do se
        // nam truoc src/main/resources/application.yml tren classpath test va Spring Boot
        // chi doc file application.yml DAU TIEN no thay — im lang xoa toan bo cau hinh cua
        // main (bao gom spring.mvc.problemdetails.enabled). Bay nay da lam hong
        // ResidentControllerTest ben residence-service o nhanh truoc.
    }

    @Autowired
    private AccessEventRepository accessEvents;

    /** Tra vet theo ma: loc tren findAll() thay vi them truy van chi test dung vao repository. */
    private java.util.List<AccessEvent> eventsOf(String identifier) {
        return accessEvents.findAll().stream().filter(e -> identifier.equals(e.getIdentifier())).toList();
    }

    @Autowired
    private VisitorReadRepository visitorReads;

    @Autowired
    private BillingOverdueReadRepository overdueInvoices;

    private static final String CODE = "A7K2M9QX3RTV";
    private static final String KHACH = "Nguyen Van Khach";
    private static final String CAN_HO = "A1-101";

    @Test
    void directionOutsideInOutRejectedByDb() {
        AccessEvent su = AccessEvent.allow(CODE, KHACH, CAN_HO, "SANG_NGANG", "CONG_CHINH", null);

        assertThatThrownBy(() -> accessEvents.saveAndFlush(su))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void tuChoiWithoutReasonRejectedByDb() {
        AccessEvent su = AccessEvent.refuse(CODE, KHACH, CAN_HO, "IN", "CONG_CHINH", null, null);

        assertThatThrownBy(() -> accessEvents.saveAndFlush(su))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void tuChoiWithReasonSavesSuccessfully() {
        AccessEvent su = AccessEvent.refuse(CODE, KHACH, CAN_HO, "IN", "CONG_CHINH", null, "ma da het han");

        accessEvents.saveAndFlush(su);
    }

    @Test
    void tuChoiWithoutReasonAllowedOutsideGateScan() {
        // Luong verify cua AccessSecurityService co nhanh tra DENIED voi note NULL. Neu CHECK
        // "tu choi phai co ly do" ap cho ca bang thi endpoint do gay — day la hang rao chan.
        AccessEvent su = new AccessEvent("STAFF", "Nhan vien ky thuat", CODE, CAN_HO,
                "CARD", "IN", "DENIED", null, null);

        accessEvents.saveAndFlush(su);
    }

    @Test
    void visitorReadSavesSuccessfully() {
        Instant tu = Instant.now();
        Instant den = tu.plus(1, ChronoUnit.DAYS);
        VisitorRead vr = new VisitorRead(CODE, "Nguyen Van A", CAN_HO, "51H-12345", tu, den, "HIEU_LUC");

        visitorReads.saveAndFlush(vr);
    }

    @Test
    void billingOverdueReadRoundTripsAndDeletesOnSettlement() {
        BillingOverdueRead row = new BillingOverdueRead("invoice-persistence-1", "A1-101",
                "2026-11", Instant.now());

        overdueInvoices.saveAndFlush(row);

        assertThat(overdueInvoices.existsByApartmentCode("A1-101")).isTrue();
        assertThat(overdueInvoices.findById("invoice-persistence-1")).get()
                .extracting(BillingOverdueRead::getPeriod)
                .isEqualTo("2026-11");

        overdueInvoices.deleteById("invoice-persistence-1");
        overdueInvoices.flush();

        assertThat(overdueInvoices.existsByApartmentCode("A1-101")).isFalse();
    }

    @Test
    void face_scan_ghi_duoc_match_score_va_khong_dinh_rang_buoc_cua_gate_scan() {
        // FACE_SCAN nam NGOAI access_tu_choi_phai_co_ly_do (chi ap cho GATE_SCAN),
        // nen mot dong DENIED khong co note van luu duoc.
        AccessEvent su = AccessEvent.faceScan("a1b2c3d4-0000-0000-0000-000000000001",
                KHACH, CAN_HO, "IN", "DENIED", null, 0.1234f, "CONG_CHINH", null);

        accessEvents.saveAndFlush(su);

        assertThat(su.getMatchScore()).isEqualTo(0.1234f);
    }

    @Test
    void face_scan_di_qua_cong_nhieu_lan_deu_ghi_duoc() {
        // Hai partial unique index "mot ma mot lan" chi ap cho GATE_SCAN. Cu dan
        // di qua cong nhieu lan moi ngay nen FACE_SCAN phai nam ngoai.
        String ma = "a1b2c3d4-0000-0000-0000-000000000002";
        accessEvents.saveAndFlush(AccessEvent.faceScan(ma, KHACH, CAN_HO, "IN",
                "ALLOWED", null, 0.91f, "CONG_CHINH", null));
        accessEvents.saveAndFlush(AccessEvent.faceScan(ma, KHACH, CAN_HO, "IN",
                "ALLOWED", null, 0.93f, "CONG_CHINH", null));

        assertThat(eventsOf(ma)).hasSize(2);
    }
}
