package vn.edu.srp.billing;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

/**
 * Chuyen hoa don UNPAID da qua han sang OVERDUE.
 *
 * <p>@EnableScheduling da bat san o BillingServiceApplication cho OutboxPublisher —
 * khong can them cau hinh.
 */
@Component
public class QuaHanJob {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(QuaHanJob.class);

    private final InvoiceRepository invoices;
    private final QuaHanInvoiceProcessor xuLyHoaDon;

    QuaHanJob(InvoiceRepository invoices, QuaHanInvoiceProcessor xuLyHoaDon) {
        this.invoices = invoices; this.xuLyHoaDon = xuLyHoaDon;
    }

    @Scheduled(cron = "${srp.billing.overdue-cron:0 0 1 * * *}")
    public int danhDauQuaHan() {
        List<Invoice> quaHan = invoices.findByStatusAndDueDateBefore("UNPAID", LocalDate.now());
        int thanhCong = 0;
        for (Invoice inv : quaHan) {
            try {
                xuLyHoaDon.danhDauMotHoaDon(inv);
                thanhCong++;
            } catch (Exception e) {
                // Job chay theo lich, khong ai bat ngoai kia: mot hoa don loi (vi du outbox
                // khong serialize duoc) phai duoc nuot va ghi log o day, khong duoc nem tiep de
                // khong lam ca job dung han gio sau vinh vien. Giao dich rieng cua hoa don nay
                // (xem QuaHanInvoiceProcessor) da rollback dung mot minh no, khong dung tiep.
                log.error("Danh dau qua han that bai cho hoa don id={}", inv.getId(), e);
            }
        }
        if (thanhCong > 0) log.info("Da danh dau {} hoa don qua han", thanhCong);
        return thanhCong;
    }
}
