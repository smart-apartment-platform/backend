package vn.edu.srp.billing;

import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class QuaHanJobTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);
    PaymentIpnLogWriter nhatKy = mock(PaymentIpnLogWriter.class);
    PaymentService paymentService = new PaymentService(invoices, payments, outbox, null,
            new com.fasterxml.jackson.databind.ObjectMapper(), nhatKy);
    QuaHanJob job = new QuaHanJob(invoices, new QuaHanInvoiceProcessor(invoices, outbox), paymentService);

    Invoice hoaDon(String status, LocalDate dueDate) {
        return new Invoice("INV-2026-0001", "A1-101", "2026-09", status,
                LocalDate.now().minusDays(30), dueDate, 500_000, null);
    }

    @Test
    @DisplayName("UNPAID va qua han -> OVERDUE + phat dung su kien invoice.overdue")
    void unpaid_qua_han_thi_overdue() {
        Invoice inv = hoaDon("UNPAID", LocalDate.now().minusDays(1));
        when(invoices.findByStatusAndDueDateBefore(eq("UNPAID"), any())).thenReturn(List.of(inv));

        int soLuong = job.danhDauQuaHan();

        assertThat(soLuong).isEqualTo(1);
        assertThat(inv.getStatus()).isEqualTo("OVERDUE");

        ArgumentCaptor<BillingEvent> captor = ArgumentCaptor.forClass(BillingEvent.class);
        verify(outbox).record(captor.capture());
        assertThat(captor.getValue().eventType()).isEqualTo("invoice.overdue");
        assertThat(captor.getValue().aggregateId()).isEqualTo(inv.getId().toString());
    }

    @Test
    @DisplayName("khong co hoa don qua han -> khong phat su kien nao")
    void khong_co_thi_khong_phat() {
        when(invoices.findByStatusAndDueDateBefore(eq("UNPAID"), any())).thenReturn(List.of());

        assertThat(job.danhDauQuaHan()).isZero();
        verify(outbox, never()).record(any());
    }

    @Test
    @DisplayName("roi PROCESSING: qua han thi ve OVERDUE, con han thi ve UNPAID")
    void tinh_lai_trang_thai_khi_roi_processing() {
        assertThat(hoaDon("PROCESSING", LocalDate.now().minusDays(1)).trangThaiKhiRoiXuLy())
                .isEqualTo("OVERDUE");
        assertThat(hoaDon("PROCESSING", LocalDate.now().plusDays(5)).trangThaiKhiRoiXuLy())
                .isEqualTo("UNPAID");
    }

    @Test
    @DisplayName("mot hoa don loi khi ghi outbox khong duoc chan hoa don con lai")
    void mot_hoa_don_loi_khong_chan_ca_me() {
        Invoice loi = hoaDon("UNPAID", LocalDate.now().minusDays(2));
        Invoice on = hoaDon("UNPAID", LocalDate.now().minusDays(1));
        when(invoices.findByStatusAndDueDateBefore(eq("UNPAID"), any())).thenReturn(List.of(loi, on));
        doThrow(new IllegalArgumentException("khong serialize duoc"))
                .when(outbox).record(argThat(e -> e instanceof BillingEvent
                        && ((BillingEvent) e).aggregateId().equals(loi.getId().toString())));

        int soLuong = job.danhDauQuaHan();

        assertThat(soLuong).isEqualTo(1);
        assertThat(on.getStatus()).isEqualTo("OVERDUE");
    }

    @Test
    @DisplayName("truy van hoa don qua han that bai (mat ket noi DB) -> khong nem ra ngoai, tra ve 0")
    void truy_van_that_bai_khong_nem_ra_ngoai() {
        when(invoices.findByStatusAndDueDateBefore(eq("UNPAID"), any()))
                .thenThrow(new RuntimeException("mat ket noi DB"));

        int soLuong = job.danhDauQuaHan();

        assertThat(soLuong).isZero();
        verify(outbox, never()).record(any());
    }

    // ---------------------------------------------------------------- I2 (vong 2)

    /**
     * Cu dan mo trang MoMo roi dong tab: khong co IPN, khong ai quay lai goi startMoMo. Hoa don
     * ket PROCESSING va vong quet UNPAID ben duoi khong bao gio nhin thay no.
     */
    @Test
    @DisplayName("I2: hoa don ket PROCESSING khong con don MoMo song -> duoc go, roi moi tinh qua han")
    void go_hoa_don_ket_processing() {
        Invoice ket = hoaDon("PROCESSING", LocalDate.now().minusDays(1));
        when(invoices.findProcessingKhongConDonMoMoSong(any())).thenReturn(List.of(ket));
        // goHoaDonKhoiXuLy doc hoa don CO KHOA (Minor k): khong khoa thi mot lan quet co the ghi
        // de len PAID vua commit va de tien da nhan tren mot hoa don hien UNPAID.
        when(invoices.findByIdForUpdate(ket.getId())).thenReturn(java.util.Optional.of(ket));
        when(invoices.findByStatusAndDueDateBefore(eq("UNPAID"), any())).thenReturn(List.of());

        job.danhDauQuaHan();

        assertThat(ket.getStatus())
                .as("trang thai tinh LAI theo due_date: hoa don nay da qua han nen ve thang OVERDUE")
                .isEqualTo("OVERDUE");
    }

    @Test
    @DisplayName("I2: mot hoa don khong go duoc khong duoc chan vong quet qua han")
    void go_that_bai_khong_chan_vong_quet() {
        Invoice loi = hoaDon("PROCESSING", LocalDate.now().minusDays(1));
        Invoice quaHan = hoaDon("UNPAID", LocalDate.now().minusDays(1));
        when(invoices.findProcessingKhongConDonMoMoSong(any())).thenReturn(List.of(loi));
        when(invoices.findById(loi.getId())).thenThrow(new RuntimeException("mat ket noi DB"));
        when(invoices.findByStatusAndDueDateBefore(eq("UNPAID"), any())).thenReturn(List.of(quaHan));

        assertThat(job.danhDauQuaHan()).isEqualTo(1);
        assertThat(quaHan.getStatus()).isEqualTo("OVERDUE");
    }
}
