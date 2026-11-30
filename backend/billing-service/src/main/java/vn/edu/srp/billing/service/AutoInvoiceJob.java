package vn.edu.srp.billing.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.YearMonth;

/** Tu tao hoa don ky hien tai, mac dinh 06:00 ngay 1 hang thang gio VN (#4). */
@Component
public class AutoInvoiceJob {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(AutoInvoiceJob.class);

    private final AutoInvoiceService service;
    private final boolean enabled;

    AutoInvoiceJob(AutoInvoiceService service, @Value("${srp.billing.auto-generate.enabled:true}") boolean enabled) {
        this.service = service; this.enabled = enabled;
    }

    @Scheduled(cron = "${srp.billing.auto-generate.cron:0 0 6 1 * *}", zone = "Asia/Ho_Chi_Minh")
    public void autoGenerate() {
        if (!enabled) return;
        YearMonth period = YearMonth.now(DueSoonJob.ZONE);
        try {
            if (service.run(period, "AUTO").isEmpty()) {
                log.info("Ky {} da tu tao hoa don truoc do, bo qua", period);
            }
        } catch (Exception e) {
            // Job theo lich: khong nem tiep.
            log.error("Tu tao hoa don ky {} that bai", period, e);
        }
    }
}
