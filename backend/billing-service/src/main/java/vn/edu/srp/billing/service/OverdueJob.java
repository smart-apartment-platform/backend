package vn.edu.srp.billing.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;
import vn.edu.srp.billing.BillingServiceApplication;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.repository.InvoiceRepository;

/**
 * Don trang thai hoa don theo lich: go hoa don ket o PROCESSING, roi chuyen hoa don UNPAID da
 * qua han sang OVERDUE.
 *
 * <p>@EnableScheduling da bat san o BillingServiceApplication cho OutboxPublisher —
 * khong can them cau hinh.
 */
@Component
public class OverdueJob {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(OverdueJob.class);

    private final InvoiceRepository invoices;
    private final OverdueInvoiceProcessor invoiceProcessor;
    private final PaymentService payments;

    OverdueJob(InvoiceRepository invoices, OverdueInvoiceProcessor invoiceProcessor, PaymentService payments) {
        this.invoices = invoices; this.invoiceProcessor = invoiceProcessor; this.payments = payments;
    }

    @Scheduled(cron = "${srp.billing.overdue-cron:0 0 1 * * *}")
    public int markOverdue() {
        releaseInvoicesFromProcessing();
        List<Invoice> overdueInvoices;
        try {
            overdueInvoices = invoices.findByStatusAndDueDateBefore("UNPAID", LocalDate.now());
        } catch (Exception e) {
            // Job chay theo lich, khong ai bat ngoai kia: truy van hong (mat ket noi DB,
            // timeout, pool can) khong duoc nem tiep, chi ghi log va coi nhu khong co gi de xu ly.
            log.error("Truy van hoa don qua han that bai", e);
            return 0;
        }
        int markedCount = 0;
        for (Invoice inv : overdueInvoices) {
            try {
                // markOneOverdue doc lai CO KHOA roi moi quyet dinh (xem OverdueInvoiceProcessor);
                // false nghia la hoa don da bi mot IPN/lan thu tien khac chot truoc luc job toi
                // luot no — do la BO QUA, khong phai THAT BAI, nen khong duoc dem vao markedCount.
                if (invoiceProcessor.markOneOverdue(inv)) markedCount++;
            } catch (Exception e) {
                // Job chay theo lich, khong ai bat ngoai kia: mot hoa don loi (vi du outbox
                // khong serialize duoc) phai duoc nuot va ghi log o day, khong duoc nem tiep de
                // khong lam ca job dung han gio sau vinh vien. Giao dich rieng cua hoa don nay
                // (xem OverdueInvoiceProcessor) da rollback dung mot minh no, khong dung tiep.
                log.error("Danh dau qua han that bai cho hoa don id={}", inv.getId(), e);
            }
        }
        if (markedCount > 0) log.info("Da danh dau {} hoa don qua han", markedCount);
        return markedCount;
    }

    /**
     * Luoi cuoi cho hoa don ket PROCESSING. Phai chay TRUOC vong quet ben tren, vi vong do chi
     * nhin thay status='UNPAID': mot hoa don ket PROCESSING khong bao gio thanh OVERDUE.
     *
     * <p>Hau het loi ra khoi PROCESSING deu co ai do bao tin (MoMo loi -> releaseInvoiceFromProcessing, IPN
     * that bai -> settle, thu tien mat -> recordManual). Con lai mot loi ra khong ai bao: cu dan
     * mo trang MoMo roi dong tab. Vong nay don dung nhung hoa don do.
     *
     * <p>Chi doi trang thai HOA DON, khong dung toi hang payment: mot don PENDING het han van co
     * the nhan tien, va IPN ve sau van chot duoc no thanh PAID.
     */
    private void releaseInvoicesFromProcessing() {
        List<Invoice> stuckInvoices;
        try {
            stuckInvoices = invoices.findProcessingWithNoLiveMomoOrder(java.time.Instant.now());
        } catch (Exception e) {
            log.error("Truy van hoa don ket PROCESSING that bai", e);
            return;
        }
        int releasedCount = 0;
        for (Invoice inv : stuckInvoices) {
            try {
                payments.releaseInvoiceFromProcessing(inv.getId());
                releasedCount++;
            } catch (Exception e) {
                // Nhu vong quet qua han: mot hoa don loi khong duoc chan nhung hoa don con lai,
                // va TUYET DOI khong duoc lam ca job dung — no la duong duy nhat go trang thai nay.
                log.error("Khong go duoc hoa don khoi PROCESSING. invoiceId={}", inv.getId(), e);
            }
        }
        if (releasedCount > 0) log.info("Da go {} hoa don ket o PROCESSING", releasedCount);
    }
}
