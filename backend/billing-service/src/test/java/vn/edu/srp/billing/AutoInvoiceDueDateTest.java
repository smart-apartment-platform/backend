package vn.edu.srp.billing;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.YearMonth;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import vn.edu.srp.billing.service.AutoInvoiceService;

class AutoInvoiceDueDateTest {

    @Test
    @DisplayName("chay dau thang -> han la ngay due-day cua ky")
    void dauThangLayDueDay() {
        assertThat(AutoInvoiceService.dueDate(YearMonth.of(2026, 11), 15, LocalDate.of(2026, 11, 1)))
                .isEqualTo(LocalDate.of(2026, 11, 15));
    }

    @Test
    @DisplayName("chay tay giua thang, qua due-day -> han lui toi hom nay + 7, khong qua han ngay")
    void giuaThangLuiHan() {
        assertThat(AutoInvoiceService.dueDate(YearMonth.of(2026, 10), 15, LocalDate.of(2026, 10, 26)))
                .isEqualTo(LocalDate.of(2026, 11, 2));
    }

    @Test
    @DisplayName("con it hon 7 ngay toi due-day -> van lui toi hom nay + 7")
    void satDueDayLuiHan() {
        assertThat(AutoInvoiceService.dueDate(YearMonth.of(2026, 10), 15, LocalDate.of(2026, 10, 12)))
                .isEqualTo(LocalDate.of(2026, 10, 19));
    }

    @Test
    @DisplayName("thang ngan: due-day 31 -> ngay cuoi thang")
    void thangNgan() {
        assertThat(AutoInvoiceService.dueDate(YearMonth.of(2026, 2), 31, LocalDate.of(2026, 2, 1)))
                .isEqualTo(LocalDate.of(2026, 2, 28));
    }
}
