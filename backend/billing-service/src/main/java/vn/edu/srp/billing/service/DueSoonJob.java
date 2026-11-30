package vn.edu.srp.billing.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.repository.InvoiceRepository;

/** Nhac hoa don UNPAID sap den han (trong 3 ngay toi, tinh ca hom nay) — moi hoa don mot lan. */
@Component
public class DueSoonJob {

    public static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    static final int SO_NGAY_TRUOC_HAN = 3;

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(DueSoonJob.class);

    private final InvoiceRepository invoices;
    private final DueSoonInvoiceProcessor processor;

    DueSoonJob(InvoiceRepository invoices, DueSoonInvoiceProcessor processor) {
        this.invoices = invoices; this.processor = processor;
    }

    @Scheduled(cron = "${srp.billing.due-soon-cron:0 0 8 * * *}", zone = "Asia/Ho_Chi_Minh")
    public int remindDueSoon() {
        LocalDate today = LocalDate.now(ZONE);
        List<Invoice> candidates;
        try {
            candidates = invoices.findByStatusAndDueDateBetweenAndDueSoonNotifiedAtIsNull(
                    "UNPAID", today, today.plusDays(SO_NGAY_TRUOC_HAN));
        } catch (Exception e) {
            log.error("Truy van hoa don sap den han that bai", e);
            return 0;
        }
        int reminded = 0;
        for (Invoice inv : candidates) {
            try {
                if (processor.remindOne(inv)) reminded++;
            } catch (Exception e) {
                // Nhu OverdueJob: mot hoa don loi khong duoc chan ca lo.
                log.error("Nhac sap han that bai cho hoa don id={}", inv.getId(), e);
            }
        }
        if (reminded > 0) log.info("Da nhac {} hoa don sap den han", reminded);
        return reminded;
    }
}
