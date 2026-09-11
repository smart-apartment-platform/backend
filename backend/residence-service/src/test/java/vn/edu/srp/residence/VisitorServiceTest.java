package vn.edu.srp.residence;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.common.event.Topics;
import vn.edu.srp.residence.dto.CreateVisitorRequest;
import vn.edu.srp.residence.dto.VisitorResponse;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Kiem thu nghiep vu dang ky va huy luot khach tham.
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
    void trungMaThiSinhLaiRoiThanhCong() {
        // Khong gian ma 32^12 khien trung gan nhu khong the, nhung "gan nhu" khong phai
        // "khong the" — mot lan trung UNIQUE(ma) phai duoc am tham sinh lai, khong duoc
        // roi thanh 500 vo co cho cu dan.
        when(residents.findByUserId(any())).thenReturn(Optional.of(cuDanA1101));
        when(visitors.saveAndFlush(any()))
                .thenThrow(new DataIntegrityViolationException("trung ma"))
                .thenReturn(null);

        VisitorResponse r = visitorService.dangKy(yeuCau(null), "RESIDENT", UUID.randomUUID());

        assertThat(r.ma()).hasSize(12);
        verify(visitors, times(2)).saveAndFlush(any());
    }

    @Test
    void trungMaBaLanLienTiepThiNemLoiChuKhongLapVoHan() {
        when(residents.findByUserId(any())).thenReturn(Optional.of(cuDanA1101));
        when(visitors.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("trung ma"));

        assertThatThrownBy(() -> visitorService.dangKy(yeuCau(null), "RESIDENT", UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);

        verify(visitors, times(3)).saveAndFlush(any());
    }
}
