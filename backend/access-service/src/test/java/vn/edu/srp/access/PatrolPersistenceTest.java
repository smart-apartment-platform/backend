package vn.edu.srp.access;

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
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import vn.edu.srp.access.entity.BanGiao;
import vn.edu.srp.access.repository.BanGiaoRepository;
import vn.edu.srp.access.entity.CaTruc;
import vn.edu.srp.access.repository.CaTrucRepository;
import vn.edu.srp.access.entity.DiemKiemTra;
import vn.edu.srp.access.repository.DiemKiemTraRepository;
import vn.edu.srp.access.entity.KetQuaKiemTra;
import vn.edu.srp.access.repository.KetQuaKiemTraRepository;
import vn.edu.srp.access.entity.KhuVuc;
import vn.edu.srp.access.repository.KhuVucRepository;
import vn.edu.srp.access.entity.PhanCong;
import vn.edu.srp.access.repository.PhanCongRepository;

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
    @Autowired KetQuaKiemTraRepository ketQua;
    @Autowired BanGiaoRepository banGiao;

    @BeforeEach
    void sach() {
        banGiao.deleteAllInBatch();
        ketQua.deleteAllInBatch();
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

    @Test
    void nhanNeuChuaNhanChiThanhCongMotLan() {
        KhuVuc kv = khuVuc.saveAndFlush(new KhuVuc("Ham BG2", null));
        PhanCong giao = phanCongMau(kv);
        PhanCong nhan = phanCongMau(kv);
        BanGiao bg = banGiao.saveAndFlush(new BanGiao(giao.getId(), kv.getId(), nhan.getNgay(), nhan.getCaTrucId(),
                null, "{}"));
        assertThat(banGiao.nhanNeuChuaNhan(bg.getId(), nhan.getId(), "Bao Ve B", java.time.Instant.now())).isEqualTo(1);
        assertThat(banGiao.nhanNeuChuaNhan(bg.getId(), nhan.getId(), "Bao Ve C", java.time.Instant.now())).isEqualTo(0);
        BanGiao doc = banGiao.findById(bg.getId()).orElseThrow();
        assertThat(doc.getNguoiNhanTen()).isEqualTo("Bao Ve B");
    }

    @Test
    void banGiaoLuuNhanVaMotBienBanMotPhanCong() {
        KhuVuc kv = khuVuc.saveAndFlush(new KhuVuc("Ham BG", null));
        PhanCong giao = phanCongMau(kv);
        PhanCong nhan = phanCongMau(kv);
        BanGiao bg = banGiao.saveAndFlush(new BanGiao(giao.getId(), kv.getId(), nhan.getNgay(), nhan.getCaTrucId(),
                "binh cot 3 can thay", "{\"tongDiem\":1}"));
        assertThat(banGiao.findByPhanCongGiaoId(giao.getId())).isPresent();
        assertThat(banGiao.findByPhanCongNhanIdIsNullAndKhuVucIdIn(List.of(kv.getId()))).hasSize(1);

        bg.nhan(nhan.getId(), "Bao Ve B");
        banGiao.saveAndFlush(bg);
        assertThat(banGiao.findById(bg.getId()).orElseThrow().daNhan()).isTrue();
        assertThat(banGiao.findByPhanCongNhanIdIsNullAndKhuVucIdIn(List.of(kv.getId()))).isEmpty();
        assertThat(phanCong.findByKhuVucIdAndNgayBetween(kv.getId(), giao.getNgay(), giao.getNgay())).hasSize(2);

        assertThatThrownBy(() -> banGiao.saveAndFlush(new BanGiao(giao.getId(), kv.getId(), null, null, null, "{}")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private PhanCong phanCongMau(KhuVuc kv) {
        CaTruc sang = ca.saveAndFlush(new CaTruc("Sang " + UUID.randomUUID(), LocalTime.of(6, 0), LocalTime.of(14, 0)));
        return phanCong.saveAndFlush(new PhanCong(LocalDate.of(2026, 10, 20), sang.getId(), kv.getId(),
                UUID.randomUUID(), "Test Bao Ve"));
    }

    @Test
    void luuKetQuaVaTimTheoPhanCong() {
        KhuVuc kv = khuVuc.saveAndFlush(new KhuVuc("Ham B2", null));
        DiemKiemTra d = diem.saveAndFlush(new DiemKiemTra(kv.getId(), "Cua thoat hiem", null, 0));
        PhanCong p = phanCongMau(kv);
        ketQua.saveAndFlush(new KetQuaKiemTra(p.getId(), d.getId(), KetQuaKiemTra.VAN_DE,
                "cua bi chan", "/api/v1/residence/files/a.jpg"));

        assertThat(ketQua.findByPhanCongIdAndDiemKiemTraId(p.getId(), d.getId())).isPresent();
        assertThat(ketQua.existsByPhanCongId(p.getId())).isTrue();
        assertThat(ketQua.findByPhanCongIdIn(List.of(p.getId()))).hasSize(1);
        assertThat(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(p.getBaoVeId(),
                LocalDate.of(2026, 10, 19), LocalDate.of(2026, 10, 21))).hasSize(1);
        assertThat(phanCong.existsByCaTrucId(p.getCaTrucId())).isTrue();
        assertThat(diem.findByKhuVucIdIn(List.of(kv.getId()))).hasSize(1);
    }

    @Test
    void vanDeThieuAnhBiChanOTangDb() {
        KhuVuc kv = khuVuc.saveAndFlush(new KhuVuc("Ham B3", null));
        DiemKiemTra d = diem.saveAndFlush(new DiemKiemTra(kv.getId(), "Den su co", null, 0));
        PhanCong p = phanCongMau(kv);
        assertThatThrownBy(() -> ketQua.saveAndFlush(new KetQuaKiemTra(p.getId(), d.getId(),
                KetQuaKiemTra.VAN_DE, "den chay", null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void moiDiemMotKetQuaTrongMotPhanCong() {
        KhuVuc kv = khuVuc.saveAndFlush(new KhuVuc("Ham B4", null));
        DiemKiemTra d = diem.saveAndFlush(new DiemKiemTra(kv.getId(), "Binh cuu hoa", null, 0));
        PhanCong p = phanCongMau(kv);
        ketQua.saveAndFlush(new KetQuaKiemTra(p.getId(), d.getId(), KetQuaKiemTra.OK, null, null));
        assertThatThrownBy(() -> ketQua.saveAndFlush(new KetQuaKiemTra(p.getId(), d.getId(),
                KetQuaKiemTra.OK, null, null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
