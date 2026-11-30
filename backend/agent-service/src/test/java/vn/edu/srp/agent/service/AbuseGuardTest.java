package vn.edu.srp.agent.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.redis.DataRedisTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import vn.edu.srp.agent.config.AgentProperties;
import vn.edu.srp.agent.config.QuotaProperties.Quota;
import vn.edu.srp.agent.exception.AgentException;
import vn.edu.srp.agent.config.QuotaProperties;
import vn.edu.srp.agent.dto.QuotaUsage;

@DataRedisTest
@Import({AbuseGuard.class, AbuseGuardTest.Cfg.class})
@TestPropertySource(properties = {"spring.data.redis.database=7", "spring.data.redis.port=${REDIS_PORT:56379}"})
class AbuseGuardTest {

    @TestConfiguration
    static class Cfg {
        @Bean AgentProperties props() { return new AgentProperties("http://x", 10, 5, 30, 20, 10, 5, 0.55, "m", ""); }
        /** Gia lap LLM: cau ngan khong ngu canh bi xem ngoai le; co cau tro ly vua hoi thi trong pham vi. */
        @Bean AbuseGuard.ClassifierCall classifier() {
            return (lastAssistant, msg) -> {
                boolean traLoiCauHoi = lastAssistant != null && lastAssistant.contains("Tên khách");
                boolean ngoai = msg.contains("bài văn") || (msg.startsWith("Nguyễn Văn A") && !traLoiCauHoi);
                String text = ngoai ? "{\"trongPhamVi\":false,\"loai\":\"NGOAI_LE\"}" : "{\"trongPhamVi\":true,\"loai\":null}";
                if (msg.contains("còn nợ")) text = "Kết quả: {\"trongPhamVi\":true,\"loai\":null,\"nhom\":[\"PHI\",\"LA\",1]}";
                return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
            };
        }
    }

    @Autowired AbuseGuard guard;
    static final Quota Q = new Quota(3, 5, 100, "ROLE");

    @Test
    void quaDai() {
        assertThatThrownBy(() -> guard.checkLength("12345678901")).isInstanceOf(AgentException.class).extracting("status").hasToString("400 BAD_REQUEST");
    }

    @Test
    void vuotLuot5Phut() {
        UUID u = UUID.randomUUID();
        guard.checkRate(u, Q); guard.checkRate(u, Q); guard.checkRate(u, Q);
        assertThatThrownBy(() -> guard.checkRate(u, Q)).isInstanceOf(AgentException.class).extracting("status").hasToString("429 TOO_MANY_REQUESTS");
    }

    @Test
    void luotBiChan5PhutKhongTangBoDem() {
        UUID u = UUID.randomUUID();
        guard.checkRate(u, Q); guard.checkRate(u, Q); guard.checkRate(u, Q);
        for (int i = 0; i < 3; i++) assertThatThrownBy(() -> guard.checkRate(u, Q)).isInstanceOf(AgentException.class);
        assertThat(guard.usage(u, Q).messagesToday()).isEqualTo(3);
    }

    @Test
    void tra429KemRetryAfter() {
        UUID u = UUID.randomUUID();
        guard.checkRate(u, Q); guard.checkRate(u, Q); guard.checkRate(u, Q);
        assertThatThrownBy(() -> guard.checkRate(u, Q)).isInstanceOfSatisfying(AgentException.class, e -> {
            long s = Long.parseLong(e.headers().get("Retry-After"));
            assertThat(s).isBetween(1L, 300L);
        });
    }

    @Test
    void phanLoai() {
        assertThat(guard.classify(null, "viết giúp tôi bài văn tả mẹ").inScope()).isFalse();
        assertThat(guard.classify(null, "tháng này tôi còn nợ bao nhiêu").inScope()).isTrue();
    }

    @Test
    void docNhomToolTuPhanLoai() {
        // Chi lay chuoi; ma la ("LA") de ToolGroups.parse loc, khong nem loi o day.
        assertThat(guard.classify(null, "tháng này tôi còn nợ bao nhiêu").nhom()).containsExactly("PHI", "LA");
        assertThat(guard.classify(null, "chào bạn").nhom()).isEmpty();
    }

    @Test
    void cauTraLoiNganChoCauTroLyHoiLaiDuocChuyenNguCanh() {
        assertThat(guard.classify(null, "Nguyễn Văn A, 7h tối nay").inScope()).isFalse();
        assertThat(guard.classify("Tên khách và giờ đến?", "Nguyễn Văn A, 7h tối nay").inScope()).isTrue();
    }

    @Test
    void vuotLuotNgayTheoHanMucHieuLuc() {
        UUID u = UUID.randomUUID();
        Quota ngay2 = new Quota(10, 2, 100, "ACCOUNT");
        guard.checkRate(u, ngay2); guard.checkRate(u, ngay2);
        assertThatThrownBy(() -> guard.checkRate(u, ngay2)).isInstanceOf(AgentException.class).hasMessage("Bạn đã dùng hết lượt hỏi hôm nay.");
        assertThatThrownBy(() -> guard.checkRate(u, ngay2)).isInstanceOf(AgentException.class);
        assertThat(guard.usage(u, ngay2).messagesToday()).isEqualTo(2);
    }

    @Test
    void hetTokenThiChanLuotSauKemRetryAfterToiNuaDem() {
        UUID u = UUID.randomUUID();
        guard.checkTokens(u, Q);
        guard.addTokens(u, 60);
        guard.checkTokens(u, Q);
        guard.addTokens(u, 40);
        assertThat(guard.usage(u, Q)).isEqualTo(new QuotaUsage(0, 5, 100, 100));
        assertThatThrownBy(() -> guard.checkTokens(u, Q)).isInstanceOfSatisfying(AgentException.class, e -> {
            assertThat(e.status().value()).isEqualTo(429);
            assertThat(e.getMessage()).isEqualTo("Bạn đã dùng hết hạn mức trợ lý AI hôm nay.");
            assertThat(Long.parseLong(e.headers().get("Retry-After"))).isBetween(1L, 86_400L);
        });
    }
}
