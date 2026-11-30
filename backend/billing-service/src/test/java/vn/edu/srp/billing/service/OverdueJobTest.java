package vn.edu.srp.billing.service;

import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import vn.edu.srp.billing.event.BillingEvent;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.repository.PaymentRepository;

class OverdueJobTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);
    PaymentIpnLogWriter ipnLogWriter = mock(PaymentIpnLogWriter.class);
    PaymentService paymentService = new PaymentService(invoices, payments, outbox, null,
            new com.fasterxml.jackson.databind.ObjectMapper(), ipnLogWriter);
    OverdueJob job = new OverdueJob(invoices, new OverdueInvoiceProcessor(invoices, outbox), paymentService);

    Invoice invoice(String status, LocalDate dueDate) {
        return new Invoice("INV-2026-0001", "A1-101", "2026-09", status,
                LocalDate.now().minusDays(30), dueDate, 500_000, null);
    }

    @Test
    @DisplayName("UNPAID va qua han -> OVERDUE + phat dung su kien invoice.overdue")
    void unpaidAndOverdue_marksOverdue() {
        Invoice inv = invoice("UNPAID", LocalDate.now().minusDays(1));
        when(invoices.findByStatusAndDueDateBefore(eq("UNPAID"), any())).thenReturn(List.of(inv));
        // markOneOverdue doc lai CO KHOA truoc khi ghi (khe C1/(k)/I8 cung ho): stub cho no thay
        // dung anh chup con UNPAID nay.
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(java.util.Optional.of(inv));

        int count = job.markOverdue();

        assertThat(count).isEqualTo(1);
        assertThat(inv.getStatus()).isEqualTo("OVERDUE");

        ArgumentCaptor<BillingEvent> captor = ArgumentCaptor.forClass(BillingEvent.class);
        verify(outbox).record(captor.capture());
        assertThat(captor.getValue().eventType()).isEqualTo("invoice.overdue");
        assertThat(captor.getValue().aggregateId()).isEqualTo(inv.getId().toString());
    }

    @Test
    @DisplayName("khong co hoa don qua han -> khong phat su kien nao")
    void noneOverdue_doesNotPublish() {
        when(invoices.findByStatusAndDueDateBefore(eq("UNPAID"), any())).thenReturn(List.of());

        assertThat(job.markOverdue()).isZero();
        verify(outbox, never()).record(any());
    }

    @Test
    @DisplayName("roi PROCESSING: qua han thi ve OVERDUE, con han thi ve UNPAID")
    void recomputesStatus_whenLeavingProcessing() {
        assertThat(invoice("PROCESSING", LocalDate.now().minusDays(1)).statusAfterProcessing())
                .isEqualTo("OVERDUE");
        assertThat(invoice("PROCESSING", LocalDate.now().plusDays(5)).statusAfterProcessing())
                .isEqualTo("UNPAID");
    }

    @Test
    @DisplayName("mot hoa don loi khi ghi outbox khong duoc chan hoa don con lai")
    void oneFailingInvoice_doesNotBlockTheRest() {
        Invoice failing = invoice("UNPAID", LocalDate.now().minusDays(2));
        Invoice succeeding = invoice("UNPAID", LocalDate.now().minusDays(1));
        when(invoices.findByStatusAndDueDateBefore(eq("UNPAID"), any())).thenReturn(List.of(failing, succeeding));
        when(invoices.findByIdForUpdate(failing.getId())).thenReturn(java.util.Optional.of(failing));
        when(invoices.findByIdForUpdate(succeeding.getId())).thenReturn(java.util.Optional.of(succeeding));
        doThrow(new IllegalArgumentException("khong serialize duoc"))
                .when(outbox).record(argThat(e -> e instanceof BillingEvent
                        && ((BillingEvent) e).aggregateId().equals(failing.getId().toString())));

        int count = job.markOverdue();

        assertThat(count).isEqualTo(1);
        assertThat(succeeding.getStatus()).isEqualTo("OVERDUE");
    }

    @Test
    @DisplayName("truy van hoa don qua han that bai (mat ket noi DB) -> khong nem ra ngoai, tra ve 0")
    void queryFails_doesNotThrow_returnsZero() {
        when(invoices.findByStatusAndDueDateBefore(eq("UNPAID"), any()))
                .thenThrow(new RuntimeException("mat ket noi DB"));

        int count = job.markOverdue();

        assertThat(count).isZero();
        verify(outbox, never()).record(any());
    }

    // ---------------------------------------------------------------- I2 (vong 2)

    /**
     * Cu dan mo trang MoMo roi dong tab: khong co IPN, khong ai quay lai goi startMoMo. Hoa don
     * ket PROCESSING va vong quet UNPAID ben duoi khong bao gio nhin thay no.
     */
    @Test
    @DisplayName("I2: hoa don ket PROCESSING khong con don MoMo song -> duoc go, roi moi tinh qua han")
    void releasesInvoiceStuckInProcessing() {
        Invoice stuckInvoice = invoice("PROCESSING", LocalDate.now().minusDays(1));
        when(invoices.findProcessingWithNoLiveMomoOrder(any())).thenReturn(List.of(stuckInvoice));
        // releaseInvoiceFromProcessing doc hoa don CO KHOA (Minor k): khong khoa thi mot lan quet co the ghi
        // de len PAID vua commit va de tien da nhan tren mot hoa don hien UNPAID.
        when(invoices.findByIdForUpdate(stuckInvoice.getId())).thenReturn(java.util.Optional.of(stuckInvoice));
        when(invoices.findByStatusAndDueDateBefore(eq("UNPAID"), any())).thenReturn(List.of());

        job.markOverdue();

        assertThat(stuckInvoice.getStatus())
                .as("trang thai tinh LAI theo due_date: hoa don nay da qua han nen ve thang OVERDUE")
                .isEqualTo("OVERDUE");
    }

    @Test
    @DisplayName("I2: mot hoa don khong go duoc khong duoc chan vong quet qua han")
    void releaseFailure_doesNotBlockSweep() {
        Invoice failing = invoice("PROCESSING", LocalDate.now().minusDays(1));
        Invoice overdue = invoice("UNPAID", LocalDate.now().minusDays(1));
        when(invoices.findProcessingWithNoLiveMomoOrder(any())).thenReturn(List.of(failing));
        when(invoices.findByIdForUpdate(failing.getId())).thenThrow(new RuntimeException("mat ket noi DB"));
        when(invoices.findByStatusAndDueDateBefore(eq("UNPAID"), any())).thenReturn(List.of(overdue));
        when(invoices.findByIdForUpdate(overdue.getId())).thenReturn(java.util.Optional.of(overdue));

        assertThat(job.markOverdue()).isEqualTo(1);
        assertThat(overdue.getStatus()).isEqualTo("OVERDUE");
    }

    // ---------------------------------------------------------------- khoa hoa don (vong nay)

    /**
     * Mo phong o muc mock cua khe da bit bang Postgres that trong QuaHanJobPersistenceTest: anh
     * chup tu vong quet la UNPAID, nhung khi doc lai CO KHOA thi hoa don da duoc mot IPN/lan thu
     * tien khac chot PAID truoc do. Phai BO QUA, khong duoc dap OVERDUE len, va KHONG duoc dem vao
     * so "danh dau qua han thanh cong" — bo qua khac voi thanh cong.
     */
    @Test
    @DisplayName("hoa don da duoc chot PAID truoc khi toi luot ghi -> bo qua, khong dap OVERDUE, khong dem thanh cong")
    void skipsInvoiceAlreadySettledBeforeWrite() {
        Invoice snapshot = invoice("UNPAID", LocalDate.now().minusDays(1));
        when(invoices.findByStatusAndDueDateBefore(eq("UNPAID"), any())).thenReturn(List.of(snapshot));
        // Doc lai CO KHOA thay ban MOI: mot ban rieng, da PAID — mo phong dung cai IPN xen vao
        // giua luc quet (khong khoa) va luc ghi.
        Invoice latest = invoice("PAID", LocalDate.now().minusDays(1));
        when(invoices.findByIdForUpdate(snapshot.getId())).thenReturn(java.util.Optional.of(latest));

        int count = job.markOverdue();

        assertThat(count)
                .as("bo qua vi da PAID khong phai la mot lan danh dau qua han thanh cong")
                .isZero();
        assertThat(latest.getStatus())
                .as("khong duoc dap OVERDUE len hoa don da chot")
                .isEqualTo("PAID");
        verify(outbox, never()).record(any());
    }
}
