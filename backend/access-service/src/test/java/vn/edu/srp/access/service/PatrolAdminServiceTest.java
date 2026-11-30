package vn.edu.srp.access.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import vn.edu.srp.access.exception.AccessApiException;

import java.time.LocalDate;
import java.time.LocalTime;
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
import vn.edu.srp.access.repository.CaTrucRepository;
import vn.edu.srp.access.entity.DiemKiemTra;
import vn.edu.srp.access.repository.DiemKiemTraRepository;
import vn.edu.srp.access.repository.KetQuaKiemTraRepository;
import vn.edu.srp.access.entity.KhuVuc;
import vn.edu.srp.access.repository.KhuVucRepository;
import vn.edu.srp.access.dto.PatrolDto;
import vn.edu.srp.access.entity.PhanCong;
import vn.edu.srp.access.repository.PhanCongRepository;

class PatrolAdminServiceTest {

    KhuVucRepository khuVuc = mock(KhuVucRepository.class);
    DiemKiemTraRepository diem = mock(DiemKiemTraRepository.class);
    CaTrucRepository ca = mock(CaTrucRepository.class);
    PhanCongRepository phanCong = mock(PhanCongRepository.class);
    KetQuaKiemTraRepository ketQua = mock(KetQuaKiemTraRepository.class);
    BanGiaoRepository banGiao = mock(BanGiaoRepository.class);
    PatrolAdminService service;

    @BeforeEach
    void dung() {
        service = new PatrolAdminService(khuVuc, diem, ca, phanCong, ketQua, banGiao);
        when(khuVuc.save(any(KhuVuc.class))).thenAnswer(i -> i.getArgument(0));
        when(diem.save(any(DiemKiemTra.class))).thenAnswer(i -> i.getArgument(0));
        when(ca.save(any(CaTruc.class))).thenAnswer(i -> i.getArgument(0));
        when(phanCong.save(any(PhanCong.class))).thenAnswer(i -> i.getArgument(0));
    }

    private static HttpStatus status(Throwable t) { return ((AccessApiException) t).getStatus(); }

    @Test
    void taoKhuVucCatKhoangTrangVaDemDiem() {
        var kq = service.taoKhuVuc(new PatrolDto.KhuVucRequest("  Tang ham B1 ", " bai xe ", null));
        assertThat(kq.ten()).isEqualTo("Tang ham B1");
        assertThat(kq.moTa()).isEqualTo("bai xe");
        assertThat(kq.dangDung()).isTrue();
        assertThat(kq.soDiem()).isZero();
    }

    @Test
    void trungTenKhuVucTra409() {
        when(khuVuc.existsByTenIgnoreCase("Sanh A")).thenReturn(true);
        assertThatThrownBy(() -> service.taoKhuVuc(new PatrolDto.KhuVucRequest("Sanh A", null, null)))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.CONFLICT));
        verify(khuVuc, never()).save(any());
    }

    @Test
    void tatKhuVucChiDoiCoDangDung() {
        KhuVuc kv = new KhuVuc("Sanh A", null);
        when(khuVuc.findById(kv.getId())).thenReturn(Optional.of(kv));
        service.tatKhuVuc(kv.getId());
        assertThat(kv.isDangDung()).isFalse();
        verify(khuVuc, never()).delete(any());
    }

    @Test
    void khongThemDiemVaoKhuVucDaTat() {
        KhuVuc kv = new KhuVuc("Sanh A", null);
        kv.sua("Sanh A", null, false);
        when(khuVuc.findById(kv.getId())).thenReturn(Optional.of(kv));
        assertThatThrownBy(() -> service.taoDiem(kv.getId(), new PatrolDto.DiemRequest("Cua so 1", null, 0, null)))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void khongBatLaiDiemKhiKhuVucDaTat() {
        KhuVuc kv = new KhuVuc("Sanh A", null);
        kv.sua("Sanh A", null, false);
        DiemKiemTra d = new DiemKiemTra(kv.getId(), "Cua so 1", null, 0);
        d.sua("Cua so 1", null, 0, false);
        when(diem.findById(d.getId())).thenReturn(Optional.of(d));
        when(khuVuc.findById(kv.getId())).thenReturn(Optional.of(kv));
        assertThatThrownBy(() -> service.suaDiem(d.getId(), new PatrolDto.DiemRequest("Cua so 1", null, 0, true)))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThat(d.isDangDung()).isFalse();
    }

    @Test
    void caCoGioBatDauBangKetThucTra400() {
        assertThatThrownBy(() -> service.taoCa(new PatrolDto.CaTrucRequest("Loi", LocalTime.of(8, 0), LocalTime.of(8, 0), null)))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void caDemDuocDanhDauQuaDem() {
        var kq = service.taoCa(new PatrolDto.CaTrucRequest("Dem", LocalTime.of(22, 0), LocalTime.of(6, 0), null));
        assertThat(kq.quaDem()).isTrue();
    }

    @Test
    void phanCongVaoCaDaTatTra400() {
        KhuVuc kv = new KhuVuc("Sanh A", null);
        CaTruc sang = new CaTruc("Sang", LocalTime.of(6, 0), LocalTime.of(14, 0));
        sang.sua("Sang", LocalTime.of(6, 0), LocalTime.of(14, 0), false);
        when(khuVuc.findById(kv.getId())).thenReturn(Optional.of(kv));
        when(ca.findById(sang.getId())).thenReturn(Optional.of(sang));
        var req = new PatrolDto.PhanCongRequest(LocalDate.of(2026, 10, 20), sang.getId(), kv.getId(), UUID.randomUUID(), "A");
        assertThatThrownBy(() -> service.phanCong(req))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void phanCongTrungTra409() {
        KhuVuc kv = new KhuVuc("Sanh A", null);
        CaTruc sang = new CaTruc("Sang", LocalTime.of(6, 0), LocalTime.of(14, 0));
        UUID baoVe = UUID.randomUUID();
        LocalDate ngay = LocalDate.of(2026, 10, 20);
        when(khuVuc.findById(kv.getId())).thenReturn(Optional.of(kv));
        when(ca.findById(sang.getId())).thenReturn(Optional.of(sang));
        when(phanCong.existsByNgayAndCaTrucIdAndKhuVucIdAndBaoVeId(ngay, sang.getId(), kv.getId(), baoVe)).thenReturn(true);
        assertThatThrownBy(() -> service.phanCong(new PatrolDto.PhanCongRequest(ngay, sang.getId(), kv.getId(), baoVe, "A")))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void baoVeDaCoKhuVucKhacTrongCaNayTra409() {
        KhuVuc kv = new KhuVuc("Sanh A", null);
        CaTruc sang = new CaTruc("Sang", LocalTime.of(6, 0), LocalTime.of(14, 0));
        UUID baoVe = UUID.randomUUID();
        LocalDate ngay = LocalDate.of(2026, 10, 20);
        when(khuVuc.findById(kv.getId())).thenReturn(Optional.of(kv));
        when(ca.findById(sang.getId())).thenReturn(Optional.of(sang));
        when(phanCong.existsByNgayAndCaTrucIdAndBaoVeId(ngay, sang.getId(), baoVe)).thenReturn(true);
        assertThatThrownBy(() -> service.phanCong(new PatrolDto.PhanCongRequest(ngay, sang.getId(), kv.getId(), baoVe, "A")))
                .satisfies(t -> {
                    assertThat(status(t)).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(t.getMessage()).isEqualTo("bao ve da duoc phan cong khu vuc khac trong ca nay");
                });
        verify(phanCong, never()).save(any());
    }

    @Test
    void lichPhanCongGanTenCaVaKhuVuc() {
        KhuVuc kv = new KhuVuc("Sanh A", null);
        CaTruc sang = new CaTruc("Sang", LocalTime.of(6, 0), LocalTime.of(14, 0));
        LocalDate ngay = LocalDate.of(2026, 10, 20);
        when(phanCong.findByNgayBetweenOrderByNgayAsc(ngay, ngay.plusDays(6)))
                .thenReturn(List.of(new PhanCong(ngay, sang.getId(), kv.getId(), UUID.randomUUID(), "Test Bao Ve")));
        when(khuVuc.findAll()).thenReturn(List.of(kv));
        when(ca.findAll()).thenReturn(List.of(sang));

        var lich = service.lichPhanCong(ngay, ngay.plusDays(6));

        assertThat(lich).singleElement().satisfies(p -> {
            assertThat(p.caTrucTen()).isEqualTo("Sang");
            assertThat(p.khuVucTen()).isEqualTo("Sanh A");
            assertThat(p.baoVeTen()).isEqualTo("Test Bao Ve");
        });
    }

    @Test
    void lichQuaDaiHoacNguocTra400() {
        LocalDate from = LocalDate.of(2026, 10, 1);
        assertThatThrownBy(() -> service.lichPhanCong(from, from.plusDays(62)))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> service.lichPhanCong(from, from.minusDays(1)))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void xoaPhanCongKhongTonTaiTra404() {
        UUID id = UUID.randomUUID();
        when(phanCong.existsById(id)).thenReturn(false);
        assertThatThrownBy(() -> service.xoaPhanCong(id))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void khongXoaPhanCongDaCoKetQua() {
        UUID id = UUID.randomUUID();
        when(phanCong.existsById(id)).thenReturn(true);
        when(ketQua.existsByPhanCongId(id)).thenReturn(true);
        assertThatThrownBy(() -> service.xoaPhanCong(id))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.CONFLICT));
        verify(phanCong, never()).deleteById(any());
    }

    @Test
    void khongXoaPhanCongDaCoBienBanBanGiao() {
        UUID id = UUID.randomUUID();
        when(phanCong.existsById(id)).thenReturn(true);
        when(banGiao.existsByPhanCongGiaoIdOrPhanCongNhanId(id, id)).thenReturn(true);
        assertThatThrownBy(() -> service.xoaPhanCong(id))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.CONFLICT))
                .hasMessageContaining("ban giao");
        verify(phanCong, never()).deleteById(any());
    }

    @Test
    void khongDoiGioCaDaCoLich() {
        CaTruc sang = new CaTruc("Sang", LocalTime.of(6, 0), LocalTime.of(14, 0));
        when(ca.findById(sang.getId())).thenReturn(Optional.of(sang));
        when(phanCong.existsByCaTrucId(sang.getId())).thenReturn(true);
        assertThatThrownBy(() -> service.suaCa(sang.getId(),
                new PatrolDto.CaTrucRequest("Sang", LocalTime.of(7, 0), LocalTime.of(15, 0), null)))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void caDaCoLichVanDoiTenDuoc() {
        CaTruc sang = new CaTruc("Sang", LocalTime.of(6, 0), LocalTime.of(14, 0));
        when(ca.findById(sang.getId())).thenReturn(Optional.of(sang));
        when(phanCong.existsByCaTrucId(sang.getId())).thenReturn(true);
        var kq = service.suaCa(sang.getId(),
                new PatrolDto.CaTrucRequest("Ca sang", LocalTime.of(6, 0), LocalTime.of(14, 0), null));
        assertThat(kq.ten()).isEqualTo("Ca sang");
    }
}
