package vn.edu.srp.access;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import vn.edu.srp.access.entity.AccessEvent;
import vn.edu.srp.access.repository.AccessEventRepository;
import vn.edu.srp.access.service.AccessRetentionService;

/**
 * Chot tac vu xoa nhat ky ra vao qua han (AccessRetentionService + xoaCuHon).
 *
 * <p>DAY LA LENH XOA. Menh de quan trong nhat o day khong phai "dong cu bi xoa" ma la
 * "dong con trong han KHONG bi dung toi": mot dau so sanh nguoc hay mot dieu kien thoi
 * gian bi bo la xoa mat du lieu that, khong lay lai duoc.
 *
 * <p>Chay tren Postgres that (giong AccessSchemaPersistenceTest cung thu muc): DELETE
 * ... WHERE la SQL chay tren bang that. @DataJpaTest chay trong transaction va cuon lai,
 * nen khong dong nao cua DB dev bi mat.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class AccessRetentionPersistenceTest {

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
        // cua no) cho den het lan chay. DB dev chi co max_connections=100.
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "5");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
    }

    @Autowired
    private AccessEventRepository events;

    private AccessRetentionService donDep;

    private static final int SO_NGAY_GIU = 30;

    @BeforeEach
    void dungTacVu() {
        donDep = new AccessRetentionService(events);
        // @Value khong chay khi tu tay dung doi tuong.
        ReflectionTestUtils.setField(donDep, "soNgayGiu", SO_NGAY_GIU);
        // Bat dau tu bang rong: DB dev co san nhung dong quet mat that cua nguoi dung,
        // dem chung vao thi ket qua doi theo tung may. Transaction cuon lai nen chung
        // khong he mat.
        events.deleteAllInBatch();
    }

    /** Mot dong nhat ky dat dung vao moc thoi gian mong muon. */
    private AccessEvent ghiLuc(String ma, String gate, String direction, String decision,
                               Instant luc) {
        AccessEvent su = AccessEvent.faceScan(ma, "Nguyen Van A", "A1-101",
                direction, decision, decision.equals("DENIED") ? "diem thap" : null,
                0.9f, gate, null);
        // occurredAt do constructor dat cung Instant.now(); khong co setter vi nhat ky
        // khong duoc phep sua. Test la cho duy nhat can gia mot moc thoi gian khac.
        ReflectionTestUtils.setField(su, "occurredAt", luc);
        return events.saveAndFlush(su);
    }

    private static Instant truoc(long ngay) {
        return Instant.now().minus(ngay, ChronoUnit.DAYS);
    }

    private List<String> maConLai() {
        return events.findAll().stream().map(AccessEvent::getIdentifier).sorted().toList();
    }

    @Test
    @DisplayName("dong cu hon han luu tru thi bi xoa")
    void dong_qua_han_thi_bi_xoa() {
        ghiLuc("cu-31-ngay", "CONG_CHINH", "IN", "ALLOWED", truoc(31));
        ghiLuc("cu-90-ngay", "CONG_BAC", "OUT", "DENIED", truoc(90));

        donDep.donNhatKyQuaHan();

        assertThat(maConLai()).isEmpty();
    }

    @Test
    @DisplayName("dong con trong han thi GIU NGUYEN — ca dong vua ghi lan dong sat moc")
    void dong_con_trong_han_thi_giu_nguyen() {
        // Sat moc nhat: 29 ngay 23 gio. Neu dau so sanh bi dao hay dieu kien thoi gian bi
        // bo thi ba dong nay bien mat.
        ghiLuc("moi-tinh", "CONG_CHINH", "IN", "ALLOWED", Instant.now());
        ghiLuc("con-29-ngay", "CONG_HAM_XE", "OUT", "DENIED", truoc(29));
        ghiLuc("sat-moc", "CONG_LE_TAN", "IN", "ALLOWED",
                truoc(SO_NGAY_GIU).plus(1, ChronoUnit.HOURS));

        donDep.donNhatKyQuaHan();

        assertThat(maConLai()).containsExactly("con-29-ngay", "moi-tinh", "sat-moc");
    }

    @Test
    @DisplayName("lan trong cung bang: chi dong qua han di, dong trong han o lai")
    void lan_lon_thi_cat_dung_cho() {
        ghiLuc("cu-45-ngay", "CONG_NAM", "IN", "ALLOWED", truoc(45));
        ghiLuc("con-10-ngay", "CONG_TAY", "OUT", "ALLOWED", truoc(10));
        ghiLuc("cu-31-ngay", "CONG_SAU", "OUT", "DENIED", truoc(31));
        ghiLuc("con-1-ngay", "CONG_THANG_MAY", "IN", "DENIED", truoc(1));

        int soDong = donDep.donNhatKyQuaHan();

        assertThat(soDong).isEqualTo(2);
        assertThat(maConLai()).containsExactly("con-1-ngay", "con-10-ngay");
    }

    @Test
    @DisplayName("xoa MOI access_method, khong rieng FACE_SCAN")
    void xoa_moi_phuong_thuc() {
        // GATE_SCAN (luong quet ma khach) va CARD (luong verify cua bao ve) cung nam trong
        // bang nay. Han luu tru la chinh sach cua ca bang.
        AccessEvent gateScan = AccessEvent.allow("MA-KHACH-CU", "Khach", "A1-101",
                "IN", "CONG_CHINH", null);
        ReflectionTestUtils.setField(gateScan, "occurredAt", truoc(40));
        events.saveAndFlush(gateScan);
        AccessEvent the = new AccessEvent("STAFF", "Nhan vien", "THE-CU", "A1-101",
                "CARD", "OUT", "DENIED", null, UUID.randomUUID());
        ReflectionTestUtils.setField(the, "occurredAt", truoc(60));
        events.saveAndFlush(the);
        ghiLuc("mat-cu", "CONG_PHU", "IN", "ALLOWED", truoc(35));

        donDep.donNhatKyQuaHan();

        assertThat(maConLai()).isEmpty();
    }

    @Test
    @DisplayName("bang rong thi chay khong no, va khong xoa gi")
    void bang_rong_thi_khong_no() {
        assertThatCode(() -> donDep.donNhatKyQuaHan()).doesNotThrowAnyException();
        assertThat(donDep.donNhatKyQuaHan()).isZero();
    }

    @Test
    @DisplayName("han luu tru doc tu cau hinh, khong phai 30 ngay cung trong ma")
    void han_luu_tru_doc_tu_cau_hinh() {
        ghiLuc("cu-10-ngay", "CONG_BAO_VE", "OUT", "ALLOWED", truoc(10));
        ghiLuc("cu-3-ngay", "CONG_MAT_TIEN", "IN", "DENIED", truoc(3));
        ReflectionTestUtils.setField(donDep, "soNgayGiu", 7);

        donDep.donNhatKyQuaHan();

        // Voi han 30 ngay thi ca hai deu o lai; han 7 ngay cat dung dong 10 ngay.
        assertThat(maConLai()).containsExactly("cu-3-ngay");
    }
}
