package vn.edu.srp.agent;

import java.time.YearMonth;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import vn.edu.srp.agent.service.ChatService;

class RevenueQuestionTest {
    @ParameterizedTest
    @ValueSource(strings = {"tháng 11/2026", "tháng 11 năm 2026", "kỳ 2026-11", "kỳ 2026/11"})
    void usesTheRequestedBillingPeriod(String periodText) {
        assertThat(ChatService.kyDoanhThu("Tổng doanh thu " + periodText + " là bao nhiêu?"))
                .isEqualTo("2026-11");
    }

    @Test
    void handlesTheCurrentPeriodAndVietnameseLetterD() {
        String question = "Số tiền đã thu kỳ này là bao nhiêu?";
        assertThat(ChatService.laCauHoiDoanhThu(question)).isTrue();
        assertThat(ChatService.kyDoanhThu(question)).isEqualTo(YearMonth.now(ZoneId.of("Asia/Ho_Chi_Minh")).toString());
    }
}
