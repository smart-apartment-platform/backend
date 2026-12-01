package vn.edu.srp.access.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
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
import vn.edu.srp.access.dto.TuanTraDto;

class PatrolReportServiceTest {

    PhanCongRepository phanCong = mock(PhanCongRepository.class);
    KhuVucRepository khuVuc = mock(KhuVucRepository.class);
    CaTrucRepository ca = mock(CaTrucRepository.class);
    DiemKiemTraRepository diem = mock(DiemKiemTraRepository.class);
    KetQuaKiemTraRepository ketQua = mock(KetQuaKiemTraRepository.class);
    /** Mac dinh "bay gio" la ngay hom sau: moi ca trong NGAY da qua. */
    static vn.edu.srp.access.util.CaTrucClock dongHo(java.time.ZonedDateTime luc) {
        return new vn.edu.srp.access.util.CaTrucClock(
                java.time.Clock.fixed(luc.toInstant(), vn.edu.srp.access.util.CaTrucClock.VN), java.time.Duration.ofMinutes(15));
    }
    PatrolReportService service = new PatrolReportService(phanCong, khuVuc, ca, diem, ketQua,
            dongHo(LocalDate.of(2026, 10, 21).atStartOfDay(vn.edu.srp.access.util.CaTrucClock.VN)));

    static final LocalDate NGAY = LocalDate.of(2026, 10, 20);
    KhuVuc ham = new KhuVuc("Tang ham B1", null);
    CaTruc sang = new CaTruc("Sang", LocalTime.of(6, 0), LocalTime.of(14, 0));
    UUID baoVeA = UUID.randomUUID();
    UUID baoVeB = UUID.randomUUID();
    PhanCong pA = new PhanCong(NGAY, sang.getId(), ham.getId(), baoVeA, "Bao Ve A");
    PhanCong pB = new PhanCong(NGAY, sang.getId(), ham.getId(), baoVeB, "Bao Ve B");
    DiemKiemTra binh = new DiemKiemTra(ham.getId(), "Binh chua chay", null, 0);
    DiemKiemTra cua = new DiemKiemTra(ham.getId(), "Cua thoat hiem", null, 1);
    DiemKiemTra cu = new DiemKiemTra(ham.getId(), "Diem cu", null, 2);

    @BeforeEach
    void dung() {
        cu.sua("Diem cu", null, 2, false);   // da tat
        when(khuVuc.findAll()).thenReturn(List.of(ham));
        when(ca.findAll()).thenReturn(List.of(sang));
        when(phanCong.findByNgayBetweenOrderByNgayAsc(NGAY, NGAY)).thenReturn(List.of(pA, pB));
        when(diem.findByKhuVucIdIn(any())).thenReturn(List.of(cu, cua, binh));
        when(ketQua.findByPhanCongIdIn(any())).thenReturn(List.of(
                new KetQuaKiemTra(pA.getId(), binh.getId(), KetQuaKiemTra.OK, null, null),
                new KetQuaKiemTra(pA.getId(), cua.getId(), KetQuaKiemTra.VAN_DE, "bi chan", "/api/v1/residence/files/a.jpg"),
                new KetQuaKiemTra(pB.getId(), cu.getId(), KetQuaKiemTra.OK, null, null)));
    }

    @Test
    void diemChuaKiemTraVanCoDong() {
        var bc = service.baoCao(NGAY, NGAY, null, null, null);
        assertThat(bc.chiTiet()).filteredOn(d -> d.phanCongId().equals(pB.getId()))
                .extracting(TuanTraDto.DongBaoCao::diem, TuanTraDto.DongBaoCao::trangThai)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("Binh chua chay", "CHUA_KIEM_TRA"),
                        org.assertj.core.groups.Tuple.tuple("Cua thoat hiem", "CHUA_KIEM_TRA"),
                        org.assertj.core.groups.Tuple.tuple("Diem cu", "OK"));
    }

    @Test
    void diemDaTatKhongCoKetQuaThiBoQua() {
        var bc = service.baoCao(NGAY, NGAY, null, null, null);
        assertThat(bc.chiTiet()).filteredOn(d -> d.phanCongId().equals(pA.getId()))
                .extracting(TuanTraDto.DongBaoCao::diem).containsExactly("Binh chua chay", "Cua thoat hiem");
    }

    @Test
    void tongHopDemDung() {
        var bc = service.baoCao(NGAY, NGAY, null, null, null);
        var a = bc.tongHop().stream().filter(t -> t.phanCongId().equals(pA.getId())).findFirst().orElseThrow();
        assertThat(a.tongDiem()).isEqualTo(2);
        assertThat(a.daKiemTra()).isEqualTo(2);
        assertThat(a.ok()).isEqualTo(1);
        assertThat(a.vanDe()).isEqualTo(1);
        assertThat(a.chuaKiemTra()).isZero();
    }

    @Test
    void baoVeChiThayPhanCongCuaMinh() {
        var bc = service.baoCao(NGAY, NGAY, null, null, baoVeA);
        assertThat(bc.tongHop()).extracting(TuanTraDto.TongHop::baoVe).containsExactly("Bao Ve A");
        assertThat(bc.chiTiet()).allMatch(d -> d.phanCongId().equals(pA.getId()));
    }

    @Test
    void caChuaToiGioKhongTinhLaChuaKiemTra() {
        CaTruc chieu = new CaTruc("Chieu", LocalTime.of(14, 0), LocalTime.of(22, 0));
        PhanCong pChieu = new PhanCong(NGAY, chieu.getId(), ham.getId(), baoVeB, "Bao Ve B");
        when(ca.findAll()).thenReturn(List.of(sang, chieu));
        when(phanCong.findByNgayBetweenOrderByNgayAsc(NGAY, NGAY)).thenReturn(List.of(pA, pChieu));
        // 10:00 NGAY: ca sang dang chay, ca chieu (14:00) chua toi.
        var svc = new PatrolReportService(phanCong, khuVuc, ca, diem, ketQua,
                dongHo(NGAY.atTime(10, 0).atZone(vn.edu.srp.access.util.CaTrucClock.VN)));

        var bc = svc.baoCao(NGAY, NGAY, null, null, null);

        assertThat(bc.tongHop()).extracting(TuanTraDto.TongHop::phanCongId).containsExactly(pA.getId());
        assertThat(bc.chiTiet()).noneMatch(d -> d.phanCongId().equals(pChieu.getId()));
    }

    @Test
    void khongCoPhanCongTraRongKhongTruyVanThem() {
        when(phanCong.findByNgayBetweenOrderByNgayAsc(NGAY, NGAY)).thenReturn(List.of());
        var bc = service.baoCao(NGAY, NGAY, null, null, null);
        assertThat(bc.tongHop()).isEmpty();
        assertThat(bc.chiTiet()).isEmpty();
    }
}
