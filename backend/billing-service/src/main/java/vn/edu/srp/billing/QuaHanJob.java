package vn.edu.srp.billing;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.outbox.OutboxRecorder;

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
    private final OutboxRecorder outbox;

    QuaHanJob(InvoiceRepository invoices, OutboxRecorder outbox) {
        this.invoices = invoices; this.outbox = outbox;
    }

    @Scheduled(cron = "${srp.billing.overdue-cron:0 0 1 * * *}")
    @Transactional
    public int danhDauQuaHan() {
        List<Invoice> quaHan = invoices.findByStatusAndDueDateBefore("UNPAID", LocalDate.now());
        for (Invoice inv : quaHan) {
            inv.setStatus("OVERDUE");
            outbox.record(BillingEvent.overdue(inv));
        }
        if (!quaHan.isEmpty()) log.info("Da danh dau {} hoa don qua han", quaHan.size());
        return quaHan.size();
    }
}
