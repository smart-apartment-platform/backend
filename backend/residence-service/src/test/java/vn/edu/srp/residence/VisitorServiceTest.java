package vn.edu.srp.residence;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.HttpStatus;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.common.event.Topics;
import vn.edu.srp.common.web.PageResponse;
import vn.edu.srp.residence.dto.CreateVisitorRequest;
import vn.edu.srp.residence.dto.VisitorResponse;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Kiem thu nghiep vu dang ky, huy va xem luot khach tham.
 *
 * <p>Trong tam: apartmentCode cua RESIDENT PHAI tra tu ho so cu dan, khong duoc tin tu
 * than request (spec muc 6.1) — day la diem cu dan mot can co the dang ky khach vao can
 * khac neu service tin nham.
 */
@ExtendWith(MockitoExtension.class)
class VisitorServiceTest {

    @Mock VisitorRepository visitors;
    @Mock ResidentRepository residents;
    @Mock OutboxRecorder outbox;
    @InjectMocks VisitorService visitorService;

    private final Resident cuDanA1101 = new Resident(
            "Nguyen Van A", "A1", "A1-101", "0901111111", null,
            "001234567890", "MALE", "ACTIVE", LocalDate.of(2022, 3, 15), null);

    private static CreateVisitorRequest yeuCau(String apartmentCode) {
        return new CreateVisitorRequest("Nguyen Van Khach", "0909999999", "51F-12345",
                apartmentCode, Instant.parse("2026-09-11T08:00:00Z"),
                Instant.parse("2026-09-11T18:00:00Z"), null);
    }

    private static CreateVisitorRequest yeuCauVoiKhoangHieuLuc(Instant tu, Instant den) {
        return new CreateVisitorRequest("Nguyen Van Khach", "0909999999", "51F-12345",
                null, tu, den, null);
    }

    private static Visitor luotCua(UUID nguoiMoiId) {
        return new Visitor("A7K2M9QX3RTV", "Nguyen Van Khach", null, "51F-12345", "A1-101",
                nguoiMoiId, "CU_DAN", Instant.parse("2026-09-11T08:00:00Z"),
                Instant.parse("2026-09-11T18:00:00Z"), null);
    }

    @Test
    void cuDanDangKyThiLayMaCanTuHoSo_khongLayTuThanRequest() {
        // Cu dan gui len apartmentCode cua CAN KHAC. Neu service tin than request thi
        // nguoi o A1-101 dang ky duoc khach vao B2-305 — gateway khong chan noi vi no
        // khong doc than request.
        when(residents.findByUserId(any())).thenReturn(Optional.of(cuDanA1101));

        VisitorResponse r = visitorService.dangKy(
                yeuCau("B2-305"), "RESIDENT", UUID.randomUUID());

        assertThat(r.apartmentCode()).isEqualTo("A1-101");
    }

    @Test
    void cuDanChuaGanHoSoThiTraLoiRoRang() {
        when(residents.findByUserId(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> visitorService.dangKy(yeuCau(null), "RESIDENT", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void baoVeDangKyThiBatBuocCoMaCan() {
        assertThatThrownBy(() -> visitorService.dangKy(yeuCau(null), "SECURITY", null))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void maSinhRaDung12KyTuVaKhongChuaKyTuDeNhamLan() {
        when(residents.findByUserId(any())).thenReturn(Optional.of(cuDanA1101));

        String ma = visitorService.dangKy(yeuCau(null), "RESIDENT", UUID.randomUUID()).ma();

        assertThat(ma).hasSize(12).matches("[ABCDEFGHJKMNPQRSTUVWXYZ23456789]+");
    }

    @Test
    void haiLanSinhMaKhongTrungNhau() {
        // Khong chung minh duoc tinh ngau nhien bang mot test, nhung bat duoc loi
        // "sinh ma tu mot seed co dinh" — loi da tung xay ra that trong cac codebase khac.
        when(residents.findByUserId(any())).thenReturn(Optional.of(cuDanA1101));
        var id = UUID.randomUUID();

        String a = visitorService.dangKy(yeuCau(null), "RESIDENT", id).ma();
        String b = visitorService.dangKy(yeuCau(null), "RESIDENT", id).ma();

        assertThat(a).isNotEqualTo(b);
    }

    @Test
    void khoangHieuLucSaiThiTraLoi400RoRang_khongPhaiLoiCCCD() {
        // DB CHECK visitor_khoang_hieu_luc se tu choi, nhung neu service khong kiem truoc
        // thi loi DataIntegrityViolationException roi vao ApiExceptionHandler dung chung,
        // tra ve "CCCD da ton tai?" — sai hoan toan cho mot form khong he hoi CCCD.
        when(residents.findByUserId(any())).thenReturn(Optional.of(cuDanA1101));
        CreateVisitorRequest req = yeuCauVoiKhoangHieuLuc(
                Instant.parse("2026-09-11T18:00:00Z"), Instant.parse("2026-09-11T08:00:00Z"));

        assertThatThrownBy(() -> visitorService.dangKy(req, "RESIDENT", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);

        verify(visitors, never()).save(any());
        verify(outbox, never()).record(any());
    }

    @Test
    void huyLuotCuaNguoiKhacThiBiTuChoi() {
        // Hai cu dan khac nhau. Neu chi kiem "co phai RESIDENT khong" ma khong kiem
        // "co phai luot CUA MINH khong" thi bat ky cu dan nao cung huy duoc ma cua
        // nguoi khac — mot kieu pha hoai im lang, nan nhan chi biet khi bi chan o cong.
        UUID nguoiKhac = UUID.randomUUID();
        Visitor luot = luotCua(nguoiKhac);
        when(visitors.findById(any())).thenReturn(Optional.of(luot));
        when(residents.findByUserId(any())).thenReturn(Optional.of(cuDanA1101));

        assertThatThrownBy(() -> visitorService.huy(luot.getId(), "RESIDENT", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);

        assertThat(luot.getTrangThai()).isEqualTo("HIEU_LUC");
    }

    @Test
    void baoVeHuyThiBiTuChoi403_khongPhaiLoiThieuHoSoCuDan() {
        // SECURITY khong nam trong danh sach duoc huy (spec 6.1: chi RESIDENT voi luot
        // cua minh, va MANAGER), nhung gateway van cho /visitors/** toi SECURITY (spec
        // 6.3) nen duong nay se bi cham thuc su. Phai chan rieng, khong duoc roi xuong
        // nhanh RESIDENT ben duoi va bao sai "tai khoan chua gan voi ho so cu dan".
        Visitor luot = luotCua(UUID.randomUUID());
        when(visitors.findById(luot.getId())).thenReturn(Optional.of(luot));

        assertThatThrownBy(() -> visitorService.huy(luot.getId(), "SECURITY", null))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);

        assertThat(luot.getTrangThai()).isEqualTo("HIEU_LUC");
    }

    @Test
    void quanLyHuyThiChuyenDaHuyVaGhiSuKienVisitorCancelled() {
        // VisitorEvent.daHuy la duong DUY NHAT thu hoi mot ma da phat: neu outbox.record
        // o day bi mat, read model access-service khong bao gio nhan da_huy = true, va
        // ma bi thu hoi van mo duoc cong toi khi het han.
        Visitor luot = luotCua(UUID.randomUUID());
        when(visitors.findById(luot.getId())).thenReturn(Optional.of(luot));

        visitorService.huy(luot.getId(), "MANAGER", null);

        assertThat(luot.getTrangThai()).isEqualTo("DA_HUY");
        ArgumentCaptor<VisitorEvent> bat = ArgumentCaptor.forClass(VisitorEvent.class);
        verify(outbox).record(bat.capture());
        assertThat(bat.getValue().eventType()).isEqualTo("visitor.cancelled");
    }

    @Test
    void dangKyThiGhiSuKienVaoOutbox() {
        when(residents.findByUserId(any())).thenReturn(Optional.of(cuDanA1101));

        visitorService.dangKy(yeuCau(null), "RESIDENT", UUID.randomUUID());

        ArgumentCaptor<VisitorEvent> bat = ArgumentCaptor.forClass(VisitorEvent.class);
        verify(outbox).record(bat.capture());
        assertThat(bat.getValue().eventType()).isEqualTo("visitor.invited");
        assertThat(bat.getValue().topic()).isEqualTo(Topics.VISITOR_EVENTS);
        // Payload phai mang du sau truong Task 3 se doc — thieu mot truong la consumer
        // dung visitor_read sai ma khong ai biet cho toi luc bao ve quet.
        assertThat(bat.getValue().data().toString())
                .contains("A1-101").contains("hieuLucTu").contains("hieuLucDen");
    }

    @Test
    void trungMaThiSinhMaKhacRoiThanhCong() {
        // Khong gian ma 31^12 khien trung gan nhu khong the, nhung "gan nhu" khong phai
        // "khong the" — existsByMa bao trung mot lan phai am tham sinh MA KHAC, khong
        // duoc lap lai cung mot ma (do moi la loi that: sinh lai vo nghia) va khong duoc
        // roi thanh loi vo co cho cu dan.
        when(residents.findByUserId(any())).thenReturn(Optional.of(cuDanA1101));
        when(visitors.existsByMa(any())).thenReturn(true).thenReturn(false);

        VisitorResponse r = visitorService.dangKy(yeuCau(null), "RESIDENT", UUID.randomUUID());

        ArgumentCaptor<String> maDaKiemTra = ArgumentCaptor.forClass(String.class);
        verify(visitors, times(2)).existsByMa(maDaKiemTra.capture());
        List<String> cacMa = maDaKiemTra.getAllValues();
        // Diem then chot: hai lan kiem PHAI la hai ma KHAC nhau. Neu ai do xoa dong
        // "v.doiMa(sinhMa())" trong luuVoiMaDuyNhat, ca hai lan se cung mot ma va dong
        // assert nay se bat duoc — khac voi test cu chi dem so lan goi.
        assertThat(cacMa.get(0)).isNotEqualTo(cacMa.get(1));
        assertThat(r.ma()).hasSize(12).isEqualTo(cacMa.get(1));
        verify(visitors, times(1)).save(any());
    }

    @Test
    void trungMaBaLanLienTiepThiNemLoiChuKhongLapVoHan() {
        when(residents.findByUserId(any())).thenReturn(Optional.of(cuDanA1101));
        when(visitors.existsByMa(any())).thenReturn(true);

        assertThatThrownBy(() -> visitorService.dangKy(yeuCau(null), "RESIDENT", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);

        verify(visitors, times(3)).existsByMa(any());
        verify(visitors, never()).save(any());
    }

    @Test
    void cuaToiChiChoResident_khongChoManagerHaySecurity() {
        assertThatThrownBy(() -> visitorService.cuaToi("MANAGER", UUID.randomUUID(), null, null))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void cuaToiLocTheoNguoiMoi_khongTheoApartmentCode() {
        // Hai cu dan CUNG can A1-101 nhung KHAC id — day la ca `spec muc 8` bat buoc:
        // GET /visitors/toi khong duoc lo mot cai bay loc theo apartmentCode, vi nhu vay
        // cu dan nay se doc duoc luot khach cu dan kia moi chi vi o chung mot can.
        Resident cuDanB = new Resident("Tran Thi B", "A1", "A1-101", "0902222222", null,
                "001234567891", "FEMALE", "ACTIVE", LocalDate.of(2022, 3, 15), null);
        UUID userIdB = UUID.randomUUID();
        when(residents.findByUserId(userIdB)).thenReturn(Optional.of(cuDanB));

        Visitor luotCuaB = luotCua(cuDanB.getId());
        when(visitors.findAllByNguoiMoiId(eq(cuDanB.getId()), any()))
                .thenReturn(new PageImpl<>(List.of(luotCuaB)));
        // Co y KHONG stub findAllByNguoiMoiId(cuDanA1101.getId(), ...): neu service lo
        // loc theo apartmentCode (ca hai cu dan cung "A1-101") thay vi nguoi_moi_id rieng
        // cua tung nguoi, no se goi repository voi tham so khac va buoc verify ben duoi
        // se that bai ro rang, khong am tham tra nham du lieu cua nguoi khac.

        PageResponse<VisitorResponse> ket = visitorService.cuaToi("RESIDENT", userIdB, null, null);

        assertThat(ket.items()).hasSize(1);
        assertThat(ket.items().get(0).ma()).isEqualTo(luotCuaB.getMa());
        verify(visitors).findAllByNguoiMoiId(eq(cuDanB.getId()), any());
    }

    @Test
    void tatCaChoManagerVaSecurity_khongChoResident() {
        assertThatThrownBy(() ->
                visitorService.tatCa("RESIDENT", null, null, null, null, null, null))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void tatCaChoManagerXemDuocToanBo() {
        Visitor luot = luotCua(UUID.randomUUID());
        when(visitors.timTheoBoLoc(any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(luot)));

        PageResponse<VisitorResponse> ket = visitorService.tatCa(
                "MANAGER", "A1-101", null, null, null, null, null);

        assertThat(ket.items()).hasSize(1);
        assertThat(ket.items().get(0).ma()).isEqualTo(luot.getMa());
    }
}
