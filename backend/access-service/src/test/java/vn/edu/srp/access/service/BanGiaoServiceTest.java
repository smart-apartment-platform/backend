package vn.edu.srp.access.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import vn.edu.srp.access.exception.AccessApiException;
import vn.edu.srp.access.entity.SecurityIncident;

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
import vn.edu.srp.access.entity.BanGiao;
import vn.edu.srp.access.dto.BanGiaoDto;
import vn.edu.srp.access.repository.BanGiaoRepository;
import vn.edu.srp.access.entity.CaTruc;
import vn.edu.srp.access.util.CaTrucClock;
import vn.edu.srp.access.repository.CaTrucRepository;
import vn.edu.srp.access.entity.KhuVuc;
import vn.edu.srp.access.repository.KhuVucRepository;
import vn.edu.srp.access.entity.PhanCong;
import vn.edu.srp.access.repository.PhanCongRepository;
import vn.edu.srp.access.dto.TuanTraDto;

class BanGiaoServiceTest {

    PhanCongRepository phanCong = mock(PhanCongRepository.class);
    KhuVucRepository khuVuc = mock(KhuVucRepository.class);
    CaTrucRepository ca = mock(CaTrucRepository.class);
    BanGiaoRepository banGiao = mock(BanGiaoRepository.class);
    PatrolGuardService guard = mock(PatrolGuardService.class);
    SuCoDangMo suCo = mock(SuCoDangMo.class);
    ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule());

    static final LocalDate NGAY = LocalDate.of(2026, 10, 20);
    static final UUID BAO_VE_A = UUID.randomUUID();
    static final UUID BAO_VE_B = UUID.randomUUID();
    KhuVuc ham = new KhuVuc("Tang ham B1", null);
    CaTruc sang = new CaTruc("Sang", LocalTime.of(6, 0), LocalTime.of(14, 0));
    CaTruc chieu = new CaTruc("Chieu", LocalTime.of(14, 0), LocalTime.of(22, 0));
    CaTruc dem = new CaTruc("Dem", LocalTime.of(22, 0), LocalTime.of(6, 0));
    PhanCong giaoSang = new PhanCong(NGAY, sang.getId(), ham.getId(), BAO_VE_A, "Bao Ve A");
    PhanCong nhanChieu = new PhanCong(NGAY, chieu.getId(), ham.getId(), BAO_VE_B, "Bao Ve B");
    PhanCong dangDem = new PhanCong(NGAY, dem.getId(), ham.getId(), BAO_VE_B, "Bao Ve B");

    BanGiaoService luc(int ngay, int gio, int phut) {
        ZonedDateTime t = ZonedDateTime.of(2026, 10, ngay, gio, phut, 0, 0, CaTrucClock.VN);
        CaTrucClock clock = new CaTrucClock(Clock.fixed(t.toInstant(), CaTrucClock.VN), Duration.ofMinutes(15));
        return new BanGiaoService(phanCong, khuVuc, ca, banGiao, guard, suCo, clock, json);
    }

    @BeforeEach
    void dung() {
        when(khuVuc.findAll()).thenReturn(List.of(ham));
        when(ca.findAll()).thenReturn(List.of(sang, chieu, dem));
        when(phanCong.findById(giaoSang.getId())).thenReturn(Optional.of(giaoSang));
        when(phanCong.findById(nhanChieu.getId())).thenReturn(Optional.of(nhanChieu));
        when(phanCong.findByKhuVucIdAndNgayBetween(ham.getId(), NGAY, NGAY.plusDays(2)))
                .thenReturn(List.of(dangDem, giaoSang, nhanChieu));
        when(guard.checklist(giaoSang)).thenReturn(List.of(
                new TuanTraDto.DiemChecklist(UUID.randomUUID(), "Binh chua chay", null, 0, true, "OK", null, null, null),
                new TuanTraDto.DiemChecklist(UUID.randomUUID(), "Cua thoat hiem", null, 1, true, "VAN_DE",
                        "bi chan", "/api/v1/residence/files/a.jpg", null),
                new TuanTraDto.DiemChecklist(UUID.randomUUID(), "Den su co", null, 2, true, null, null, null, null)));
        when(suCo.danhSach()).thenReturn(List.of(
                new SecurityIncident("Mat dien ham", "KHAC", "CAO", "Ham B1", "chap dien", UUID.randomUUID())));
        when(banGiao.save(any(BanGiao.class))).thenAnswer(i -> i.getArgument(0));
    }

    private static HttpStatus status(Throwable t) { return ((AccessApiException) t).getStatus(); }

    @Test
    void giaoChupNoiDungVaChonCaKeTiepSomNhat() {
        var bg = luc(20, 13, 55).giao(BAO_VE_A, giaoSang.getId(), "  binh cot 3 can thay  ");

        assertThat(bg.nhanNgay()).isEqualTo(NGAY);
        assertThat(bg.nhanCaTruc()).isEqualTo("Chieu");   // 14:00 som hon Dem 22:00
        assertThat(bg.ghiChu()).isEqualTo("binh cot 3 can thay");
        assertThat(bg.noiDung().tongDiem()).isEqualTo(3);
        assertThat(bg.noiDung().daKiemTra()).isEqualTo(2);
        assertThat(bg.noiDung().vanDe()).extracting(BanGiaoDto.VanDe::diem).containsExactly("Cua thoat hiem");
        assertThat(bg.noiDung().suCoMo()).extracting(BanGiaoDto.SuCo::tieuDe).containsExactly("Mat dien ham");
        ArgumentCaptor<BanGiao> luu = ArgumentCaptor.forClass(BanGiao.class);
        verify(banGiao).save(luu.capture());
        assertThat(luu.getValue().getNoiDung()).contains("Cua thoat hiem").contains("Mat dien ham");
    }

    @Test
    void khongCoCaSauThiONhanTrong() {
        when(phanCong.findByKhuVucIdAndNgayBetween(ham.getId(), NGAY, NGAY.plusDays(2))).thenReturn(List.of(giaoSang));
        var bg = luc(20, 13, 55).giao(BAO_VE_A, giaoSang.getId(), null);
        assertThat(bg.nhanNgay()).isNull();
        assertThat(bg.nhanCaTruc()).isNull();
    }

    @Test
    void nguoiKhacKhongGiaoDuoc() {
        assertThatThrownBy(() -> luc(20, 13, 55).giao(BAO_VE_B, giaoSang.getId(), null))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.FORBIDDEN));
        verify(banGiao, never()).save(any());
    }

    @Test
    void ngoaiCaKhongGiaoDuoc() {
        assertThatThrownBy(() -> luc(20, 15, 0).giao(BAO_VE_A, giaoSang.getId(), null))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void giaoHaiLanTra409() {
        when(banGiao.existsByPhanCongGiaoId(giaoSang.getId())).thenReturn(true);
        assertThatThrownBy(() -> luc(20, 13, 55).giao(BAO_VE_A, giaoSang.getId(), null))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.CONFLICT));
    }

    private BanGiao bienBanChoChieu() {
        return new BanGiao(giaoSang.getId(), ham.getId(), NGAY, chieu.getId(), null,
                "{\"tongDiem\":3,\"daKiemTra\":2,\"vanDe\":[],\"suCoMo\":[]}");
    }

    @Test
    void nguoiNhanCaKeTiepNhanDuoc() {
        BanGiao bg = bienBanChoChieu();
        when(banGiao.findById(bg.getId())).thenReturn(Optional.of(bg));
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE_B, NGAY.minusDays(1), NGAY.plusDays(1)))
                .thenReturn(List.of(nhanChieu, dangDem));

        when(banGiao.nhanNeuChuaNhan(any(), any(), any(), any())).thenReturn(1);
        BanGiao daNhan = bienBanChoChieu();
        daNhan.nhan(nhanChieu.getId(), "Bao Ve B");
        when(banGiao.findById(bg.getId())).thenReturn(Optional.of(bg), Optional.of(daNhan));

        var kq = luc(20, 13, 50).nhan(BAO_VE_B, bg.getId());   // 13:50 nam trong khoang du truoc ca chieu

        assertThat(kq.nguoiNhan()).isEqualTo("Bao Ve B");
        verify(banGiao).nhanNeuChuaNhan(org.mockito.ArgumentMatchers.eq(bg.getId()),
                org.mockito.ArgumentMatchers.eq(nhanChieu.getId()), org.mockito.ArgumentMatchers.eq("Bao Ve B"), any());
    }

    @Test
    void nhanDongThoiNguoiSauTra409() {
        BanGiao bg = bienBanChoChieu();
        when(banGiao.findById(bg.getId())).thenReturn(Optional.of(bg));
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE_B, NGAY.minusDays(1), NGAY.plusDays(1)))
                .thenReturn(List.of(nhanChieu, dangDem));
        when(banGiao.nhanNeuChuaNhan(any(), any(), any(), any())).thenReturn(0);
        assertThatThrownBy(() -> luc(20, 13, 50).nhan(BAO_VE_B, bg.getId()))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void khongPhaiNguoiNhanTra403() {
        BanGiao bg = bienBanChoChieu();
        when(banGiao.findById(bg.getId())).thenReturn(Optional.of(bg));
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE_A, NGAY.minusDays(1), NGAY.plusDays(1)))
                .thenReturn(List.of(giaoSang));
        assertThatThrownBy(() -> luc(20, 13, 50).nhan(BAO_VE_A, bg.getId()))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void nhanHaiLanTra409() {
        BanGiao bg = bienBanChoChieu();
        bg.nhan(nhanChieu.getId(), "Bao Ve B");
        when(banGiao.findById(bg.getId())).thenReturn(Optional.of(bg));
        assertThatThrownBy(() -> luc(20, 14, 5).nhan(BAO_VE_B, bg.getId()))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void choNhanChiGomBienBanCoONhanKhopPhanCongCuaToi() {
        BanGiao choChieu = bienBanChoChieu();
        BanGiao choDem = new BanGiao(UUID.randomUUID(), ham.getId(), NGAY.plusDays(5), dem.getId(), null,
                "{\"tongDiem\":0,\"daKiemTra\":0,\"vanDe\":[],\"suCoMo\":[]}");
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE_B, NGAY.minusDays(1), NGAY.plusDays(1)))
                .thenReturn(List.of(nhanChieu));
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE_B, NGAY.minusDays(1), NGAY))
                .thenReturn(List.of(nhanChieu));
        when(banGiao.findByPhanCongNhanIdIsNullAndKhuVucIdIn(any())).thenReturn(List.of(choChieu, choDem));
        when(banGiao.findByPhanCongGiaoIdIn(any())).thenReturn(List.of());
        when(phanCong.findAllById(any())).thenReturn(List.of(giaoSang));

        var cuaToi = luc(20, 13, 50).cuaToi(BAO_VE_B);

        assertThat(cuaToi.choNhan()).extracting(BanGiaoDto.BanGiaoView::id).containsExactly(choChieu.getId());
    }

    @Test
    void baoVeChiThayBienBanMinhGiaoHoacNhan() {
        BanGiao cuaA = bienBanChoChieu();
        when(phanCong.findByNgayBetweenOrderByNgayAsc(NGAY, NGAY)).thenReturn(List.of(giaoSang, nhanChieu));
        when(banGiao.findByPhanCongGiaoIdIn(any())).thenReturn(List.of(cuaA));
        when(phanCong.findAllById(any())).thenReturn(List.of(giaoSang));

        assertThat(luc(20, 16, 0).danhSach(NGAY, NGAY, BAO_VE_A)).hasSize(1);
        assertThat(luc(20, 16, 0).danhSach(NGAY, NGAY, UUID.randomUUID())).isEmpty();
        assertThat(luc(20, 16, 0).danhSach(NGAY, NGAY, null)).hasSize(1);
    }

    private BanGiao bienBanChuaCoONhan() {
        return new BanGiao(giaoSang.getId(), ham.getId(), null, null, null,
                "{\"tongDiem\":0,\"daKiemTra\":0,\"vanDe\":[],\"suCoMo\":[]}");
    }

    private void cuaB() {
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE_B, NGAY.minusDays(1), NGAY.plusDays(1)))
                .thenReturn(List.of(nhanChieu));
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE_B, NGAY.minusDays(1), NGAY))
                .thenReturn(List.of(nhanChieu));
        when(banGiao.findByPhanCongGiaoIdIn(any())).thenReturn(List.of());
        when(phanCong.findAllById(any())).thenReturn(List.of(giaoSang));
    }

    @Test
    void bienBanONhanNullTuGiaiQuyetKhiCoCaKeTiep() {
        BanGiao bg = bienBanChuaCoONhan();
        cuaB();
        when(banGiao.findByPhanCongNhanIdIsNullAndKhuVucIdIn(any())).thenReturn(List.of(bg));

        var cho = luc(20, 13, 50).cuaToi(BAO_VE_B).choNhan();

        assertThat(cho).extracting(BanGiaoDto.BanGiaoView::id).containsExactly(bg.getId());
        assertThat(bg.getNhanNgay()).isNull();   // cuaToi chi doc
    }

    @Test
    void nhanBienBanONhanNullGanONhanRoiNhan() {
        BanGiao bg = bienBanChuaCoONhan();
        cuaB();
        when(banGiao.findById(bg.getId())).thenReturn(Optional.of(bg));
        when(banGiao.nhanNeuChuaNhan(any(), any(), any(), any())).thenReturn(1);

        luc(20, 13, 50).nhan(BAO_VE_B, bg.getId());

        assertThat(bg.getNhanNgay()).isEqualTo(NGAY);
        assertThat(bg.getNhanCaTrucId()).isEqualTo(chieu.getId());
        verify(banGiao).save(bg);
        verify(banGiao).nhanNeuChuaNhan(org.mockito.ArgumentMatchers.eq(bg.getId()),
                org.mockito.ArgumentMatchers.eq(nhanChieu.getId()), any(), any());
    }

    @Test
    void nhanBienBanONhanNullVanKhongCoCaKeTiepTra403() {
        BanGiao bg = bienBanChuaCoONhan();
        cuaB();
        when(phanCong.findByKhuVucIdAndNgayBetween(ham.getId(), NGAY, NGAY.plusDays(2))).thenReturn(List.of(giaoSang));
        when(banGiao.findById(bg.getId())).thenReturn(Optional.of(bg));
        assertThatThrownBy(() -> luc(20, 13, 50).nhan(BAO_VE_B, bg.getId()))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.FORBIDDEN));
        verify(banGiao, never()).save(any());
    }

    @Test
    void coTheNhanChiKhiCaNhanDangTrongCa() {
        BanGiao choChieu = bienBanChoChieu();
        cuaB();
        when(banGiao.findByPhanCongNhanIdIsNullAndKhuVucIdIn(any())).thenReturn(List.of(choChieu));

        assertThat(luc(20, 13, 30).cuaToi(BAO_VE_B).choNhan()).singleElement()
                .satisfies(v -> assertThat(v.coTheNhan()).isFalse());   // truoc ca, ngoai khoang du
        assertThat(luc(20, 14, 10).cuaToi(BAO_VE_B).choNhan()).singleElement()
                .satisfies(v -> assertThat(v.coTheNhan()).isTrue());
    }

    @Test
    void bienBanCoCaNhanDaKetThucKhongConTrongChoNhan() {
        BanGiao choChieu = bienBanChoChieu();
        cuaB();
        when(banGiao.findByPhanCongNhanIdIsNullAndKhuVucIdIn(any())).thenReturn(List.of(choChieu));
        assertThat(luc(20, 23, 0).cuaToi(BAO_VE_B).choNhan()).isEmpty();
    }

    @Test
    void docNoiDungThieuTruongHoacHongKhongNem() {
        BanGiao thieu = new BanGiao(giaoSang.getId(), ham.getId(), NGAY, chieu.getId(), null, "{\"tongDiem\":2}");
        BanGiao hong = new BanGiao(giaoSang.getId(), ham.getId(), NGAY, chieu.getId(), null, "khong phai json");
        when(phanCong.findByNgayBetweenOrderByNgayAsc(NGAY, NGAY)).thenReturn(List.of(giaoSang));
        when(banGiao.findByPhanCongGiaoIdIn(any())).thenReturn(List.of(thieu, hong));
        when(phanCong.findAllById(any())).thenReturn(List.of(giaoSang));

        var ds = luc(20, 16, 0).danhSach(NGAY, NGAY, null);

        assertThat(ds).hasSize(2);
        assertThat(ds).extracting(v -> v.noiDung().tongDiem()).containsExactlyInAnyOrder(2, 0);
        assertThat(ds).allSatisfy(v -> {
            assertThat(v.noiDung().vanDe()).isEmpty();
            assertThat(v.noiDung().suCoMo()).isEmpty();
        });
    }

    @Test
    void docNoiDungBoQuaTruongLa() {
        BanGiao la = new BanGiao(giaoSang.getId(), ham.getId(), NGAY, chieu.getId(), null,
                "{\"tongDiem\":4,\"truongMoi\":\"x\"}");
        when(phanCong.findByNgayBetweenOrderByNgayAsc(NGAY, NGAY)).thenReturn(List.of(giaoSang));
        when(banGiao.findByPhanCongGiaoIdIn(any())).thenReturn(List.of(la));
        when(phanCong.findAllById(any())).thenReturn(List.of(giaoSang));
        assertThat(luc(20, 16, 0).danhSach(NGAY, NGAY, null)).singleElement()
                .satisfies(v -> assertThat(v.noiDung().tongDiem()).isEqualTo(4));
    }

    @Test
    void chiChupToiDa50SuCoMoMoiNhat() {
        List<SecurityIncident> nhieu = new java.util.ArrayList<>();
        for (int i = 0; i < 60; i++) nhieu.add(new SecurityIncident("Su co " + i, "KHAC", "CAO", "Ham", "mo ta", UUID.randomUUID()));
        when(suCo.danhSach()).thenReturn(nhieu);
        var bg = luc(20, 13, 55).giao(BAO_VE_A, giaoSang.getId(), null);
        assertThat(bg.noiDung().suCoMo()).hasSize(50);
        assertThat(bg.noiDung().suCoMo().get(0).tieuDe()).isEqualTo("Su co 0");
    }
}
