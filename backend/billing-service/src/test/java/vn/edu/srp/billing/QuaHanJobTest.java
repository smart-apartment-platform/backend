package vn.edu.srp.billing;

import org.junit.jupiter.api.*;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class QuaHanJobTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);
    QuaHanJob job = new QuaHanJob(invoices, outbox);

    Invoice hoaDon(String status, LocalDate dueDate) {
        return new Invoice("INV-2026-0001", "A1-101", "2026-09", status,
                LocalDate.now().minusDays(30), dueDate, 500_000, null);
    }

    @Test
    @DisplayName("UNPAID va qua han -> OVERDUE + phat su kien")
    void unpaid_qua_han_thi_overdue() {
        Invoice inv = hoaDon("UNPAID", LocalDate.now().minusDays(1));
        when(invoices.findByStatusAndDueDateBefore(eq("UNPAID"), any())).thenReturn(List.of(inv));

        int soLuong = job.danhDauQuaHan();

        assertThat(soLuong).isEqualTo(1);
        assertThat(inv.getStatus()).isEqualTo("OVERDUE");
        verify(outbox).record(any(BillingEvent.class));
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
}
