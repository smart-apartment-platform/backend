package vn.edu.srp.access.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import vn.edu.srp.access.exception.AccessApiException;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.access.repository.BanGiaoRepository;
import vn.edu.srp.access.entity.CaTruc;
import vn.edu.srp.access.util.CaTrucClock;
import vn.edu.srp.access.repository.CaTrucRepository;
import vn.edu.srp.access.entity.DiemKiemTra;
import vn.edu.srp.access.repository.DiemKiemTraRepository;
import vn.edu.srp.access.entity.KetQuaKiemTra;
import vn.edu.srp.access.repository.KetQuaKiemTraRepository;
import vn.edu.srp.access.entity.KhuVuc;
import vn.edu.srp.access.repository.KhuVucRepository;
import vn.edu.srp.access.entity.PhanCong;
import vn.edu.srp.access.repository.PhanCongRepository;
import vn.edu.srp.access.dto.TuanTraDto;

class PatrolGuardServiceTest {

    PhanCongRepository phanCong = mock(PhanCongRepository.class);
    KhuVucRepository khuVuc = mock(KhuVucRepository.class);
    CaTrucRepository ca = mock(CaTrucRepository.class);
    DiemKiemTraRepository diem = mock(DiemKiemTraRepository.class);
    KetQuaKiemTraRepository ketQua = mock(KetQuaKiemTraRepository.class);
    BanGiaoRepository banGiao = mock(BanGiaoRepository.class);

    static final UUID BAO_VE = UUID.randomUUID();
    static final LocalDate NGAY = LocalDate.of(2026, 10, 20);
    KhuVuc ham = new KhuVuc("Tang ham B1", null);
    CaTruc sang = new CaTruc("Sang", LocalTime.of(6, 0), LocalTime.of(14, 0));
    PhanCong p = new PhanCong(NGAY, sang.getId(), ham.getId(), BAO_VE, "Test Bao Ve");
    DiemKiemTra binh = new DiemKiemTra(ham.getId(), "Binh chua chay", "xem dong ho", 0);
    DiemKiemTra cua = new DiemKiemTra(ham.getId(), "Cua thoat hiem", null, 1);

    /** Service voi dong ho co dinh tai gio VN cua ngay 20. */
    PatrolGuardService luc(int gio, int phut) {
        return lucNgay(20, gio, phut);
    }

    PatrolGuardService lucNgay(int ngay, int gio, int phut) {
        ZonedDateTime t = ZonedDateTime.of(2026, 10, ngay, gio, phut, 0, 0, CaTrucClock.VN);
        CaTrucClock clock = new CaTrucClock(Clock.fixed(t.toInstant(), CaTrucClock.VN), Duration.ofMinutes(15));
        return new PatrolGuardService(phanCong, khuVuc, ca, diem, ketQua, clock, banGiao);
    }

    @BeforeEach
    void dung() {
        when(khuVuc.findAll()).thenReturn(List.of(ham));
        when(ca.findAll()).thenReturn(List.of(sang));
        when(ca.findById(sang.getId())).thenReturn(Optional.of(sang));
        when(phanCong.findById(p.getId())).thenReturn(Optional.of(p));
        when(diem.findById(binh.getId())).thenReturn(Optional.of(binh));
        when(diem.findByKhuVucIdOrderByThuTuAscTenAsc(ham.getId())).thenReturn(List.of(binh, cua));
        when(ketQua.save(any(KetQuaKiemTra.class))).thenAnswer(i -> i.getArgument(0));
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE, NGAY.minusDays(1), NGAY.plusDays(7)))
                .thenReturn(List.of(p));
    }

    @Test
    void trongCaTraChecklistVaTienDo() {
        when(ketQua.findByPhanCongId(p.getId()))
                .thenReturn(List.of(new KetQuaKiemTra(p.getId(), binh.getId(), KetQuaKiemTra.OK, null, null)));

        var kq = luc(10, 0).hienTai(BAO_VE);

        assertThat(kq.dangTrongCa()).isTrue();
        assertThat(kq.phanCong().khuVucTen()).isEqualTo("Tang ham B1");
        assertThat(kq.tongDiem()).isEqualTo(2);
        assertThat(kq.daKiemTra()).isEqualTo(1);
        assertThat(kq.diem()).extracting(TuanTraDto.DiemChecklist::trangThai).containsExactly("OK", null);
    }

    @Test
    void ngoaiCaTraCaSapToiChiXem() {
        when(ketQua.findByPhanCongId(p.getId())).thenReturn(List.of());
        var kq = luc(4, 0).hienTai(BAO_VE);   // 04:00 — ca sang 06:00 chua toi, ngoai khoang du
        assertThat(kq.dangTrongCa()).isFalse();
        assertThat(kq.phanCong()).isNotNull();
    }

    private void stubCa(CaTruc... cas) {
        when(ca.findAll()).thenReturn(List.of(cas));
    }

    private void stubLich(int ngay, PhanCong... ds) {
        LocalDate homNay = LocalDate.of(2026, 10, ngay);
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE, homNay.minusDays(1), homNay.plusDays(7)))
                .thenReturn(List.of(ds));
    }

    @Test
    void caDemBatDauHomQuaVanDangTrucLuc3Gio() {
        CaTruc dem = new CaTruc("Dem", LocalTime.of(22, 0), LocalTime.of(6, 0));
        PhanCong pd = new PhanCong(NGAY, dem.getId(), ham.getId(), BAO_VE, "Test Bao Ve");
        stubCa(dem);
        stubLich(21, pd);
        when(ketQua.findByPhanCongId(pd.getId())).thenReturn(List.of());
        var kq = lucNgay(21, 3, 0).hienTai(BAO_VE);
        assertThat(kq.dangTrongCa()).isTrue();
        assertThat(kq.phanCong().id()).isEqualTo(pd.getId());
    }

    @Test
    void giaoCaChonCaDaBatDauMuonNhat() {
        CaTruc dem = new CaTruc("Dem", LocalTime.of(22, 0), LocalTime.of(6, 0));
        PhanCong pd = new PhanCong(NGAY, dem.getId(), ham.getId(), BAO_VE, "Test Bao Ve");
        PhanCong ps = new PhanCong(NGAY.plusDays(1), sang.getId(), ham.getId(), BAO_VE, "Test Bao Ve");
        stubCa(sang, dem);
        stubLich(21, pd, ps);
        when(ketQua.findByPhanCongId(any())).thenReturn(List.of());

        var luc0605 = lucNgay(21, 6, 5).hienTai(BAO_VE);
        assertThat(luc0605.dangTrongCa()).isTrue();
        assertThat(luc0605.phanCong().id()).isEqualTo(ps.getId());

        var luc0550 = lucNgay(21, 5, 50).hienTai(BAO_VE);
        assertThat(luc0550.dangTrongCa()).isTrue();
        assertThat(luc0550.phanCong().id()).isEqualTo(pd.getId());
    }

    @Test
    void sapToiChonCaBatDauSomNhat() {
        CaTruc chieu = new CaTruc("Chieu", LocalTime.of(14, 0), LocalTime.of(22, 0));
        CaTruc dem = new CaTruc("Dem", LocalTime.of(22, 0), LocalTime.of(6, 0));
        PhanCong pd = new PhanCong(NGAY, dem.getId(), ham.getId(), BAO_VE, "Test Bao Ve");
        PhanCong pc = new PhanCong(NGAY, chieu.getId(), ham.getId(), BAO_VE, "Test Bao Ve");
        stubCa(chieu, dem);
        stubLich(20, pd, pc);   // thu tu danh sach: Dem truoc Chieu
        when(ketQua.findByPhanCongId(any())).thenReturn(List.of());
        var kq = luc(8, 0).hienTai(BAO_VE);
        assertThat(kq.dangTrongCa()).isFalse();
        assertThat(kq.phanCong().id()).isEqualTo(pc.getId());
    }

    @Test
    void anhDuoiHinhAnhKhongPhanBietHoaThuong() {
        for (String u : new String[]{"a.jpg", "b.PNG", "c.jpeg", "d.WebP", "e.heic", "f.HEIF"}) {
            assertThat(PatrolGuardService.ANH_HOP_LE.matcher("/api/v1/residence/files/" + u).matches()).as(u).isTrue();
        }
    }

    @Test
    void anhDuoiHtmlTra400() {
        assertThatThrownBy(() -> luc(10, 0).danhDau(BAO_VE, p.getId(), binh.getId(),
                new TuanTraDto.DanhDauRequest("VAN_DE", "ap suat thap", "/api/v1/residence/files/a.html")))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void khongCoPhanCongNaoTraRong() {
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE, NGAY.minusDays(1), NGAY.plusDays(7)))
                .thenReturn(List.of());
        var kq = luc(10, 0).hienTai(BAO_VE);
        assertThat(kq.phanCong()).isNull();
        assertThat(kq.diem()).isEmpty();
    }

    @Test
    void hienTaiBaoDaBanGiaoKhiCaDaCoBanGiao() {
        when(banGiao.existsByPhanCongGiaoId(p.getId())).thenReturn(true);
        assertThat(luc(10, 0).hienTai(BAO_VE).daBanGiao()).isTrue();
    }

    @Test
    void hienTaiChuaBanGiaoThiDaBanGiaoFalse() {
        assertThat(luc(10, 0).hienTai(BAO_VE).daBanGiao()).isFalse();
    }

    @Test
    void khongSuaKetQuaSauKhiDaBanGiao() {
        when(banGiao.existsByPhanCongGiaoId(p.getId())).thenReturn(true);
        assertThatThrownBy(() -> luc(10, 0).danhDau(BAO_VE, p.getId(), binh.getId(),
                new TuanTraDto.DanhDauRequest("OK", null, null)))
                .satisfies(t -> assertThat(((AccessApiException) t).getStatus()).isEqualTo(HttpStatus.CONFLICT));
        verify(ketQua, never()).save(any());
    }

    @Test
    void danhDauOkTrongCaGhiMoi() {
        when(ketQua.findByPhanCongIdAndDiemKiemTraId(p.getId(), binh.getId())).thenReturn(Optional.empty());
        var kq = luc(10, 0).danhDau(BAO_VE, p.getId(), binh.getId(), new TuanTraDto.DanhDauRequest("OK", null, null));
        assertThat(kq.trangThai()).isEqualTo("OK");
        verify(ketQua).save(any(KetQuaKiemTra.class));
    }

    @Test
    void danhDauLaiLaCapNhatKhongTaoDongMoi() {
        KetQuaKiemTra cu = new KetQuaKiemTra(p.getId(), binh.getId(), KetQuaKiemTra.OK, null, null);
        when(ketQua.findByPhanCongIdAndDiemKiemTraId(p.getId(), binh.getId())).thenReturn(Optional.of(cu));
        luc(10, 0).danhDau(BAO_VE, p.getId(), binh.getId(),
                new TuanTraDto.DanhDauRequest("VAN_DE", "ap suat thap", "/api/v1/residence/files/a.jpg"));
        assertThat(cu.getTrangThai()).isEqualTo("VAN_DE");
        verify(ketQua).save(cu);
    }

    private static HttpStatus status(Throwable t) { return ((AccessApiException) t).getStatus(); }

    @Test
    void nguoiKhacKhongDanhDauDuoc() {
        assertThatThrownBy(() -> luc(10, 0).danhDau(UUID.randomUUID(), p.getId(), binh.getId(),
                new TuanTraDto.DanhDauRequest("OK", null, null)))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.FORBIDDEN));
        verify(ketQua, never()).save(any());
    }

    @Test
    void ngoaiCaKhongDanhDauDuoc() {
        assertThatThrownBy(() -> luc(15, 0).danhDau(BAO_VE, p.getId(), binh.getId(),
                new TuanTraDto.DanhDauRequest("OK", null, null)))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void diemKhuVucKhacTra400() {
        DiemKiemTra la = new DiemKiemTra(UUID.randomUUID(), "Sanh", null, 0);
        when(diem.findById(la.getId())).thenReturn(Optional.of(la));
        assertThatThrownBy(() -> luc(10, 0).danhDau(BAO_VE, p.getId(), la.getId(),
                new TuanTraDto.DanhDauRequest("OK", null, null)))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void vanDeThieuAnhTra400() {
        assertThatThrownBy(() -> luc(10, 0).danhDau(BAO_VE, p.getId(), binh.getId(),
                new TuanTraDto.DanhDauRequest("VAN_DE", "ap suat thap", null)))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void anhNgoaiHeThongTra400() {
        assertThatThrownBy(() -> luc(10, 0).danhDau(BAO_VE, p.getId(), binh.getId(),
                new TuanTraDto.DanhDauRequest("VAN_DE", "ap suat thap", "https://evil.example/a.jpg")))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void anhDuongDanLenTra400() {
        assertThatThrownBy(() -> luc(10, 0).danhDau(BAO_VE, p.getId(), binh.getId(),
                new TuanTraDto.DanhDauRequest("VAN_DE", "ap suat thap", "/api/v1/residence/files/../x.jpg")))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void anhCoQueryTra400() {
        assertThatThrownBy(() -> luc(10, 0).danhDau(BAO_VE, p.getId(), binh.getId(),
                new TuanTraDto.DanhDauRequest("VAN_DE", "ap suat thap", "/api/v1/residence/files/a.jpg?x=1")))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void anhUuidHopLeDuocLuu() {
        var kq = luc(10, 0).danhDau(BAO_VE, p.getId(), binh.getId(), new TuanTraDto.DanhDauRequest("VAN_DE", "ap suat thap",
                "/api/v1/residence/files/3f2b9c1e-1111-2222-3333-444455556666.jpg"));
        assertThat(kq.trangThai()).isEqualTo("VAN_DE");
        verify(ketQua).save(any(KetQuaKiemTra.class));
    }
}
