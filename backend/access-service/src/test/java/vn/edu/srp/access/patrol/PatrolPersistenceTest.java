package vn.edu.srp.access.patrol;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Chot bang tuan tra V12 tren Postgres that. Chay voi TEST_DB_URL tro vao DB nhap
 * srp_tuantra_test — KHONG dung DB chung srp (lech migration voi feat/cong-ra-vao).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class PatrolPersistenceTest {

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

    @Autowired KhuVucRepository khuVuc;
    @Autowired DiemKiemTraRepository diem;
    @Autowired CaTrucRepository ca;
    @Autowired PhanCongRepository phanCong;

    @BeforeEach
    void sach() {
        phanCong.deleteAllInBatch();
        diem.deleteAllInBatch();
        ca.deleteAllInBatch();
        khuVuc.deleteAllInBatch();
    }

    @Test
    void luuVaDocLaiDuBonBang() {
        KhuVuc kv = khuVuc.saveAndFlush(new KhuVuc("Tang ham B1", "bai xe"));
        diem.saveAndFlush(new DiemKiemTra(kv.getId(), "Binh chua chay cot 3", "kiem tra dong ho ap suat", 1));
        CaTruc dem = ca.saveAndFlush(new CaTruc("Dem", LocalTime.of(22, 0), LocalTime.of(6, 0)));
        UUID baoVe = UUID.randomUUID();
        phanCong.saveAndFlush(new PhanCong(LocalDate.of(2026, 10, 20), dem.getId(), kv.getId(), baoVe, "Test Bao Ve"));

        assertThat(khuVuc.findById(kv.getId()).orElseThrow().isDangDung()).isTrue();
        assertThat(diem.findByKhuVucIdOrderByThuTuAscTenAsc(kv.getId())).extracting(DiemKiemTra::getTen)
                .containsExactly("Binh chua chay cot 3");
        assertThat(ca.findById(dem.getId()).orElseThrow().quaDem()).isTrue();
        assertThat(phanCong.findByNgayBetweenOrderByNgayAsc(LocalDate.of(2026, 10, 19), LocalDate.of(2026, 10, 25)))
                .extracting(PhanCong::getBaoVeTen).containsExactly("Test Bao Ve");
    }

    @Test
    void trungTenKhuVucBiChan() {
        khuVuc.saveAndFlush(new KhuVuc("Sanh A", null));
        assertThatThrownBy(() -> khuVuc.saveAndFlush(new KhuVuc("Sanh A", null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void trungTenKhuVucKhacHoaThuongBiChan() {
        khuVuc.saveAndFlush(new KhuVuc("Sanh A", null));
        assertThatThrownBy(() -> khuVuc.saveAndFlush(new KhuVuc("sanh a", null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void caCoGioBatDauBangGioKetThucBiChan() {
        assertThatThrownBy(() -> ca.saveAndFlush(new CaTruc("Loi", LocalTime.of(8, 0), LocalTime.of(8, 0))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void trungPhanCongBiChan() {
        KhuVuc kv = khuVuc.saveAndFlush(new KhuVuc("Sanh B", null));
        CaTruc sang = ca.saveAndFlush(new CaTruc("Sang", LocalTime.of(6, 0), LocalTime.of(14, 0)));
        UUID baoVe = UUID.randomUUID();
        LocalDate ngay = LocalDate.of(2026, 10, 21);
        phanCong.saveAndFlush(new PhanCong(ngay, sang.getId(), kv.getId(), baoVe, "A"));
        assertThatThrownBy(() -> phanCong.saveAndFlush(new PhanCong(ngay, sang.getId(), kv.getId(), baoVe, "A")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
