package vn.edu.srp.billing.service;

import org.junit.jupiter.api.*;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.entity.Payment;
import vn.edu.srp.billing.repository.PaymentRepository;

/** P0-5: so lieu bao cao thu phi (tong hop theo ky, cong no theo can, chi tiet). */
class RevenueReportServiceTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    // "Hom nay" = 2026-10-25 gio VN.
    Clock clock = Clock.fixed(Instant.parse("2026-10-25T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
    RevenueReportService service = new RevenueReportService(invoices, payments, clock);

    static Invoice inv(String code, String can, String ky, String status, LocalDate han, long tong) {
        return new Invoice(code, can, ky, status, han.minusDays(15), han, tong, null);
    }

    static Payment paid(Invoice i, long amount, String at) {
        Payment p = new Payment(i.getId(), amount, "MANUAL", "SUCCEEDED", null);
        p.setPaidAt(Instant.parse(at));
        return p;
    }

    @Test @DisplayName("RESIDENT -> 403, khong doc du lieu")
    void resident403() {
        assertThatThrownBy(() -> service.baoCao("RESIDENT", "2026-09", "2026-10"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
        verifyNoInteractions(invoices, payments);
    }

    @Test @DisplayName("from > to hoac sai dinh dang -> 400")
    void khoangSai400() {
        for (String[] r : List.of(new String[]{"2026-10", "2026-09"}, new String[]{"2026-13", "2026-12"},
                new String[]{"2026/09", "2026-10"})) {
            assertThatThrownBy(() -> service.baoCao("MANAGER", r[0], r[1]))
                    .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        }
    }

    @Test @DisplayName("mac dinh 12 ky gan nhat: 2025-11 .. 2026-10")
    void macDinh12Ky() {
        when(invoices.findByPeriodBetweenOrderByPeriodAscCodeAsc("2025-11", "2026-10")).thenReturn(List.of());
        var bc = service.baoCao("MANAGER", null, null);
        assertThat(bc.from()).isEqualTo("2025-11");
        assertThat(bc.to()).isEqualTo("2026-10");
        assertThat(bc.tongHop()).hasSize(12);
        assertThat(bc.tongHop().get(0).ky()).isEqualTo("2025-11");
        assertThat(bc.tongHop().get(11).soHoaDon()).isZero();
    }

    @Test @DisplayName("tong hop / cong no / chi tiet; bo CANCELLED khoi tong, tinh thu mot phan")
    void tongHop() {
        Invoice a = inv("HD-1", "A1-101", "2026-09", "PAID", LocalDate.of(2026, 9, 15), 1_000_000);
        Invoice b = inv("HD-2", "A1-102", "2026-09", "OVERDUE", LocalDate.of(2026, 9, 15), 800_000);
        Invoice c = inv("HD-3", "A1-102", "2026-10", "UNPAID", LocalDate.of(2026, 10, 30), 500_000);
        Invoice d = inv("HD-4", "A1-103", "2026-10", "CANCELLED", LocalDate.of(2026, 10, 30), 700_000);
        // UNPAID nhung han da qua (job chua chay) -> van tinh qua han.
        Invoice e = inv("HD-5", "A1-101", "2026-10", "UNPAID", LocalDate.of(2026, 10, 20), 300_000);
        when(invoices.findByPeriodBetweenOrderByPeriodAscCodeAsc("2026-09", "2026-10"))
                .thenReturn(List.of(a, b, c, d, e));
        when(payments.findByInvoiceIdInAndStatus(anyCollection(), eq("SUCCEEDED"))).thenReturn(List.of(
                paid(a, 600_000, "2026-09-10T02:00:00Z"), paid(a, 400_000, "2026-09-12T20:00:00Z"),
                paid(b, 200_000, "2026-09-20T02:00:00Z")));

        var bc = service.baoCao("ADMIN,MANAGER,SECURITY", "2026-09", "2026-10");

        assertThat(bc.tongHop()).hasSize(2);
        var t9 = bc.tongHop().get(0);
        assertThat(t9.ky()).isEqualTo("2026-09");
        assertThat(t9.soHoaDon()).isEqualTo(2);
        assertThat(t9.tongPhatHanh()).isEqualTo(1_800_000);
        assertThat(t9.daThu()).isEqualTo(1_200_000);
        assertThat(t9.conNo()).isEqualTo(600_000);
        assertThat(t9.soQuaHan()).isEqualTo(1);
        var t10 = bc.tongHop().get(1);
        assertThat(t10.soHoaDon()).isEqualTo(2);            // HD-4 CANCELLED bi bo
        assertThat(t10.tongPhatHanh()).isEqualTo(800_000);
        assertThat(t10.daThu()).isZero();
        assertThat(t10.conNo()).isEqualTo(800_000);
        assertThat(t10.soQuaHan()).isEqualTo(1);            // HD-5

        // Cong no: sap theo tong no giam dan.
        assertThat(bc.congNo()).extracting(RevenueReportService.CongNoCanHo::canHo)
                .containsExactly("A1-102", "A1-101");
        var n102 = bc.congNo().get(0);
        assertThat(n102.soHoaDonChuaThu()).isEqualTo(2);
        assertThat(n102.tongNo()).isEqualTo(1_100_000);     // 600k con lai cua HD-2 + 500k HD-3
        assertThat(n102.maQuaHanLauNhat()).isEqualTo("HD-2");
        assertThat(n102.hanQuaHanLauNhat()).isEqualTo(LocalDate.of(2026, 9, 15));
        var n101 = bc.congNo().get(1);
        assertThat(n101.tongNo()).isEqualTo(300_000);
        assertThat(n101.maQuaHanLauNhat()).isEqualTo("HD-5");

        // Chi tiet: moi hoa don (ca CANCELLED), ngay thanh toan = lan thu cuoi theo gio VN, chi khi PAID.
        assertThat(bc.chiTiet()).hasSize(5);
        var ctA = bc.chiTiet().get(0);
        assertThat(ctA.ma()).isEqualTo("HD-1");
        assertThat(ctA.trangThai()).isEqualTo("PAID");
        assertThat(ctA.ngayThanhToan()).isEqualTo(LocalDate.of(2026, 9, 13)); // 20:00Z = 03:00 hom sau o VN
        assertThat(bc.chiTiet().get(1).ngayThanhToan()).isNull();
    }
}
