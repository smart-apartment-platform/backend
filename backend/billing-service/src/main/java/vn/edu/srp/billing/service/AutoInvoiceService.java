package vn.edu.srp.billing.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import vn.edu.srp.billing.dto.AutoRunResponse;
import vn.edu.srp.billing.dto.GenerateRequest;
import vn.edu.srp.billing.dto.GenerateResponse;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import vn.edu.srp.billing.exception.ApiException;

/**
 * Tu tao hoa don hang thang (#4): goi lai dung {@link InvoiceService#generate} (bo qua can da co
 * hoa don ky do), va ghi lai moi lan chay vao billing.auto_generate_run.
 *
 * <p>Chot chan chay hai lan la UNIQUE(period): hang duoc "gianh" bang mot INSERT ... ON CONFLICT
 * TRUOC khi tao hoa don, ngoai moi transaction (tu commit), nen instance thu hai / lan bam thu
 * hai thay hang da co va dung lai. Lan chay truoc LOI (error khac null) thi cho chay lai.
 *
 * <p>Khong {@code @Transactional} o day: gianh hang, tao hoa don (transaction rieng cua generate)
 * va ghi ket qua la ba buoc commit rieng — generate loi thi hang van ghi lai duoc loi.
 */
@Service
public class AutoInvoiceService {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(AutoInvoiceService.class);

    private final InvoiceService invoiceService;
    private final JdbcTemplate jdbc;
    private final int dueDay;

    AutoInvoiceService(InvoiceService invoiceService, JdbcTemplate jdbc,
                       @Value("${srp.billing.auto-generate.due-day:15}") int dueDay) {
        this.invoiceService = invoiceService; this.jdbc = jdbc; this.dueDay = dueDay;
    }

    /** "Chay ngay" cho ky hien tai. Ky da chay (hoac dang chay) -> 409. */
    public AutoRunResponse runNow() {
        return run(YearMonth.now(DueSoonJob.ZONE), "MANUAL")
                .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT,
                        "Kỳ " + YearMonth.now(DueSoonJob.ZONE) + " đã được tạo hóa đơn tự động"));
    }

    /** @return rong neu ky nay da co lan chay (khong loi) — khong tao gi. */
    public java.util.Optional<AutoRunResponse> run(YearMonth period, String trigger) {
        String p = period.toString();
        int claimed = jdbc.update("""
                INSERT INTO billing.auto_generate_run (id, period, started_at, trigger) VALUES (?, ?, now(), ?)
                ON CONFLICT (period) DO UPDATE SET started_at = now(), finished_at = NULL, created_count = NULL,
                    skipped_count = NULL, error = NULL, trigger = EXCLUDED.trigger
                WHERE billing.auto_generate_run.error IS NOT NULL
                """, UUID.randomUUID(), p, trigger);
        if (claimed == 0) return java.util.Optional.empty();
        try {
            GenerateResponse r = invoiceService.generate(new GenerateRequest(p, dueDate(period, dueDay, LocalDate.now(DueSoonJob.ZONE)), null));
            jdbc.update("UPDATE billing.auto_generate_run SET finished_at = now(), created_count = ?, skipped_count = ? "
                    + "WHERE period = ?", r.created(), r.skipped(), p);
            log.info("Tu tao hoa don ky {} ({}): tao {}, bo qua {}", p, trigger, r.created(), r.skipped());
        } catch (RuntimeException e) {
            log.error("Tu tao hoa don ky {} that bai", p, e);
            String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            jdbc.update("UPDATE billing.auto_generate_run SET finished_at = now(), error = ? WHERE period = ?", msg, p);
        }
        return java.util.Optional.of(find(p));
    }

    /** 12 lan gan nhat, ky moi nhat truoc. */
    public List<AutoRunResponse> recentRuns() {
        return jdbc.query("SELECT * FROM billing.auto_generate_run ORDER BY period DESC LIMIT 12", (rs, i) -> map(rs));
    }

    /** Cu dan luon co it nhat chung nay ngay de thanh toan, ke tu luc hoa don duoc tao. */
    static final int SO_NGAY_TOI_THIEU = 7;

    /**
     * Han thanh toan = ngay due-day cua ky (thang ngan hon thi lay ngay cuoi thang), nhung KHONG som
     * hon {@code today} + {@link #SO_NGAY_TOI_THIEU} ngay. Job chay ngay 1 nen thuong la ngay due-day;
     * "Chay ngay" giua thang (vd ngay 26, sau due-day 15) ma giu ngay 15 thi hoa don qua han ngay
     * luc vua tao va bi OverdueJob/nhac no keo theo.
     */
    public static LocalDate dueDate(YearMonth period, int dueDay, LocalDate today) {
        LocalDate theoKy = period.atDay(Math.min(Math.max(dueDay, 1), period.lengthOfMonth()));
        LocalDate toiThieu = today.plusDays(SO_NGAY_TOI_THIEU);
        return theoKy.isBefore(toiThieu) ? toiThieu : theoKy;
    }

    private AutoRunResponse find(String period) {
        return jdbc.queryForObject("SELECT * FROM billing.auto_generate_run WHERE period = ?", (rs, i) -> map(rs), period);
    }

    private static AutoRunResponse map(java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp started = rs.getTimestamp("started_at");
        Timestamp finished = rs.getTimestamp("finished_at");
        return new AutoRunResponse(rs.getString("period"),
                started == null ? null : started.toInstant(),
                finished == null ? null : finished.toInstant(),
                (Integer) rs.getObject("created_count"), (Integer) rs.getObject("skipped_count"),
                rs.getString("error"), rs.getString("trigger"));
    }
}
