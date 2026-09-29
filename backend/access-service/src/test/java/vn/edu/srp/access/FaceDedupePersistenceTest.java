package vn.edu.srp.access;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Chot truy van chong ghi lap cua luong quet mat (ke hoach 2, Task 5).
 *
 * <p>Kiosk ban ~2 khung/giay nen mot nguoi dung truoc camera 10 giay sinh khoang 20 dong
 * giong het nhau. {@code daGhiGanDay} loc theo NAM dieu kien: phuong thuc FACE_SCAN, ma,
 * cong, chieu, ket qua, cong voi cua so thoi gian. Moi dieu kien co mot test rieng o day.
 *
 * <p>Chay tren Postgres that (giong AccessSchemaPersistenceTest cung thu muc): truy van la
 * JPQL chay tren bang that, H2 khong chung minh duoc gi them.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class FaceDedupePersistenceTest {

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
        // co max_connections=100 (giong AccessSchemaPersistenceTest).
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "5");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
        // De o day thay vi mot file src/test/resources/application.yml rieng: file do se
        // nam truoc src/main/resources/application.yml tren classpath test va Spring Boot
        // chi doc file application.yml DAU TIEN no thay — im lang xoa toan bo cau hinh cua
        // main.
    }

    @Autowired
    private AccessEventRepository events;

    private static final String MA = "a1b2c3d4-0000-0000-0000-0000000000aa";

    @Test
    void trong_cua_so_30s_cung_ma_cung_cong_cung_chieu_cung_ket_qua_thi_bao_da_ghi() {
        events.saveAndFlush(AccessEvent.faceScan(MA, "A", "A1-101", "IN",
                "ALLOWED", null, 0.9f, "CONG_CHINH", null));

        boolean da = events.daGhiGanDay(MA, "CONG_CHINH", "IN", "ALLOWED",
                Instant.now().minusSeconds(30));

        assertThat(da).isTrue();
    }

    @Test
    void khac_chieu_thi_khong_tinh_la_trung() {
        events.saveAndFlush(AccessEvent.faceScan(MA, "A", "A1-101", "IN",
                "ALLOWED", null, 0.9f, "CONG_CHINH", null));

        assertThat(events.daGhiGanDay(MA, "CONG_CHINH", "OUT", "ALLOWED",
                Instant.now().minusSeconds(30))).isFalse();
    }

    @Test
    void khac_ket_qua_thi_khong_tinh_la_trung() {
        events.saveAndFlush(AccessEvent.faceScan(MA, "A", "A1-101", "IN",
                "ALLOWED", null, 0.9f, "CONG_CHINH", null));

        assertThat(events.daGhiGanDay(MA, "CONG_CHINH", "IN", "DENIED",
                Instant.now().minusSeconds(30))).isFalse();
    }

    @Test
    void ngoai_cua_so_thi_ghi_lai_binh_thuong() {
        events.saveAndFlush(AccessEvent.faceScan(MA, "A", "A1-101", "IN",
                "ALLOWED", null, 0.9f, "CONG_CHINH", null));

        // Cua so bat dau o TUONG LAI -> dong vua ghi nam ngoai
        assertThat(events.daGhiGanDay(MA, "CONG_CHINH", "IN", "ALLOWED",
                Instant.now().plusSeconds(5))).isFalse();
    }

    @Test
    void khac_phuong_thuc_thi_khong_tinh_la_trung() {
        // Dong GATE_SCAN trung het ma/cong/chieu/ket qua. Luong quet ma khach co quy tac
        // ghi rieng, no khong duoc khoa mieng luong quet mat.
        events.saveAndFlush(AccessEvent.allow(MA, "A", "A1-101", "IN", "CONG_CHINH", null));

        assertThat(events.daGhiGanDay(MA, "CONG_CHINH", "IN", "ALLOWED",
                Instant.now().minusSeconds(30))).isFalse();
    }

    @Test
    void khac_ma_thi_khong_tinh_la_trung() {
        // Nguoi khac dung cung cong cung luc -> khong duoc nuot dong cua nguoi nay.
        events.saveAndFlush(AccessEvent.faceScan("a1b2c3d4-0000-0000-0000-0000000000bb",
                "B", "A1-102", "IN", "ALLOWED", null, 0.9f, "CONG_CHINH", null));

        assertThat(events.daGhiGanDay(MA, "CONG_CHINH", "IN", "ALLOWED",
                Instant.now().minusSeconds(30))).isFalse();
    }

    @Test
    void khac_cong_thi_khong_tinh_la_trung() {
        // Cung mot nguoi quet o cong khac la mot lan ra/vao that, phai ghi.
        events.saveAndFlush(AccessEvent.faceScan(MA, "A", "A1-101", "IN",
                "ALLOWED", null, 0.9f, "CONG_PHU", null));

        assertThat(events.daGhiGanDay(MA, "CONG_CHINH", "IN", "ALLOWED",
                Instant.now().minusSeconds(30))).isFalse();
    }

    @Test
    void bang_rong_thi_khong_co_gi_trung() {
        assertThat(events.daGhiGanDay(MA, "CONG_CHINH", "IN", "ALLOWED",
                Instant.now().minusSeconds(30))).isFalse();
    }

    // --- ketQuaDaDinhDoat: luot di qua nay xong chua ----------------------
    //
    // Nhanh HOI_BAO_VE hoi "luot nay da duoc dinh doat chua?". DINH DOAT = da ALLOWED,
    // HOAC bao ve dich than quyet (operator_id co gia tri). DENIED TU DONG khong tinh: no
    // chi la "khoanh khac nay may khong nhan ra", mot khung hinh tot hon xung dang duoc
    // hoi bao ve. Tam ca duoi day kiem tam menh de: FACE_SCAN, ma, cong, chieu, cua so,
    // "lay dong moi nhat", decision = ALLOWED, operator_id is not null, va viec hai menh
    // de sau la HOAC chu khong phai VA. Cong moi ca mot ten khac nhau, neu khong thi
    // mutant bo gate khoi truy van song sot.

    private static final UUID BAO_VE = UUID.fromString("b0b0b0b0-0000-0000-0000-000000000001");

    @Test
    void tra_ve_quyet_dinh_moi_nhat_trong_cac_dong_da_dinh_doat() {
        // Bao ve tu choi truoc (co operator_id), sau do cho vao. Cai dung la cai MOI NHAT.
        events.saveAndFlush(AccessEvent.faceScan(MA, "A", "A1-101", "IN",
                "DENIED", "bao ve tu choi", 0.44f, "CONG_TAY", BAO_VE));
        events.saveAndFlush(AccessEvent.faceScan(MA, "A", "A1-101", "IN",
                "ALLOWED", null, 0.45f, "CONG_TAY", null));

        assertThat(events.ketQuaDaDinhDoat(MA, "CONG_TAY", "IN", Instant.now().minusSeconds(30)))
                .contains("ALLOWED");
    }

    @Test
    void bao_ve_dich_than_tu_choi_thi_tinh_la_da_dinh_doat() {
        // DENIED nhung CO operator_id: nguoi quyet, khong phai may. Khong hoi lai nua.
        events.saveAndFlush(AccessEvent.faceScan(MA, "A", "A1-101", "OUT",
                "DENIED", "bao ve tu choi sau khi doi chieu", 0.44f, "CONG_HAM_XE", BAO_VE));

        assertThat(events.ketQuaDaDinhDoat(MA, "CONG_HAM_XE", "OUT", Instant.now().minusSeconds(30)))
                .contains("DENIED");
    }

    @Test
    void denied_TU_DONG_thi_KHONG_tinh_la_da_dinh_doat() {
        // Khung dau nhoe vi nguoi dang di -> may tu choi. Khong co bao ve nao o day, nen
        // luot di qua chua xong: khung sau ro hon van phai duoc hoi bao ve.
        events.saveAndFlush(AccessEvent.faceScan(MA, "A", "A1-101", "IN",
                "DENIED", "diem giong nhau qua thap (0.1200)", 0.12f, "CONG_MAT_TIEN", null));

        assertThat(events.ketQuaDaDinhDoat(MA, "CONG_MAT_TIEN", "IN", Instant.now().minusSeconds(30)))
                .isEmpty();
    }

    @Test
    void allowed_TU_DONG_van_tinh_la_da_dinh_doat() {
        // Khong co operator_id, nhung da cho vao roi thi luot di qua xong that.
        events.saveAndFlush(AccessEvent.faceScan(MA, "A", "A1-101", "IN",
                "ALLOWED", null, 0.91f, "CONG_LE_TAN", null));

        assertThat(events.ketQuaDaDinhDoat(MA, "CONG_LE_TAN", "IN", Instant.now().minusSeconds(30)))
                .contains("ALLOWED");
    }

    @Test
    void ketQuaDaDinhDoat_khac_cong_thi_rong() {
        events.saveAndFlush(AccessEvent.faceScan(MA, "A", "A1-101", "IN",
                "ALLOWED", null, 0.45f, "CONG_BAC", null));

        assertThat(events.ketQuaDaDinhDoat(MA, "CONG_NAM", "IN", Instant.now().minusSeconds(30)))
                .isEmpty();
    }

    @Test
    void ketQuaDaDinhDoat_khac_chieu_thi_rong() {
        events.saveAndFlush(AccessEvent.faceScan(MA, "A", "A1-101", "IN",
                "ALLOWED", null, 0.45f, "CONG_SANH", null));

        assertThat(events.ketQuaDaDinhDoat(MA, "CONG_SANH", "OUT", Instant.now().minusSeconds(30)))
                .isEmpty();
    }

    @Test
    void ketQuaDaDinhDoat_khac_ma_thi_rong() {
        events.saveAndFlush(AccessEvent.faceScan("a1b2c3d4-0000-0000-0000-0000000000bb",
                "B", "A1-102", "IN", "ALLOWED", null, 0.45f, "CONG_SAU", null));

        assertThat(events.ketQuaDaDinhDoat(MA, "CONG_SAU", "IN", Instant.now().minusSeconds(30)))
                .isEmpty();
    }

    @Test
    void ketQuaDaDinhDoat_khac_phuong_thuc_thi_rong() {
        // Dong GATE_SCAN cua luong quet ma khach khong duoc khoa mieng luong quet mat.
        events.saveAndFlush(AccessEvent.allow(MA, "A", "A1-101", "IN", "CONG_XE_MAY", null));

        assertThat(events.ketQuaDaDinhDoat(MA, "CONG_XE_MAY", "IN", Instant.now().minusSeconds(30)))
                .isEmpty();
    }

    @Test
    void ketQuaDaDinhDoat_ngoai_cua_so_thi_rong() {
        events.saveAndFlush(AccessEvent.faceScan(MA, "A", "A1-101", "OUT",
                "ALLOWED", null, 0.45f, "CONG_THANG_MAY", null));

        // Cua so bat dau o TUONG LAI -> dong vua ghi nam ngoai.
        assertThat(events.ketQuaDaDinhDoat(MA, "CONG_THANG_MAY", "OUT", Instant.now().plusSeconds(5)))
                .isEmpty();
    }

    @Test
    void ketQuaDaDinhDoat_bang_rong_thi_rong() {
        assertThat(events.ketQuaDaDinhDoat(MA, "CONG_PHU", "IN", Instant.now().minusSeconds(30)))
                .isEmpty();
    }
}
