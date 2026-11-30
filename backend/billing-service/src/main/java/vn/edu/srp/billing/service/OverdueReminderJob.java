package vn.edu.srp.billing.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.repository.InvoiceRepository;

/**
 * Nhac lai hoa don QUA HAN chua thanh toan moi 7 ngay (#3): phat invoice.overdue_reminder.
 *
 * <p>Lan nhac dau toi han+8 (OverdueJob bao qua han ngay han+1, cach 7 ngay); cac lan sau cach lan
 * nhac cuoi 7 ngay. So theo NGAY (gio VN) chu khong theo dung 7x24h: job chay 08:30 tuan truoc va
 * dat co luc 08:30:01 thi tuan nay van toi luot, khong troi sang ngay thu 8.
 */
@Component
public class OverdueReminderJob {

    static final int SO_NGAY_GIUA_HAI_LAN_NHAC = 7;

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(OverdueReminderJob.class);

    private final InvoiceRepository invoices;
    private final OverdueReminderProcessor processor;

    OverdueReminderJob(InvoiceRepository invoices, OverdueReminderProcessor processor) {
        this.invoices = invoices; this.processor = processor;
    }

    @Scheduled(cron = "${srp.billing.overdue-reminder-cron:0 30 8 * * *}", zone = "Asia/Ho_Chi_Minh")
    public int remindOverdue() {
        LocalDate today = LocalDate.now(DueSoonJob.ZONE);
        LocalDate dueBefore = today.minusDays(SO_NGAY_GIUA_HAI_LAN_NHAC);
        Instant remindedBefore = remindedBefore(today);
        List<Invoice> candidates;
        try {
            candidates = invoices.findOverdueDueForReminder(dueBefore, remindedBefore);
        } catch (Exception e) {
            log.error("Truy van hoa don can nhac lai qua han that bai", e);
            return 0;
        }
        int reminded = 0;
        for (Invoice inv : candidates) {
            try {
                if (processor.remindOne(inv.getId(), dueBefore, remindedBefore)) reminded++;
            } catch (Exception e) {
                // Nhu OverdueJob: mot hoa don loi khong duoc chan ca lo.
                log.error("Nhac lai qua han that bai cho hoa don id={}", inv.getId(), e);
            }
        }
        if (reminded > 0) log.info("Da nhac lai {} hoa don qua han", reminded);
        return reminded;
    }

    /** Dau ngay (today - 6): da nhac vao ngay today-7 hoac som hon thi toi luot. */
    static Instant remindedBefore(LocalDate today) {
        return today.minusDays(SO_NGAY_GIUA_HAI_LAN_NHAC - 1L).atStartOfDay(DueSoonJob.ZONE).toInstant();
    }
}
