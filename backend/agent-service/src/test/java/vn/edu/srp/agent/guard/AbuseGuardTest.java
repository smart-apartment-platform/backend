package vn.edu.srp.agent.guard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.redis.DataRedisTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import vn.edu.srp.agent.config.AgentProperties;
import vn.edu.srp.agent.web.AgentException;

@DataRedisTest
@Import({AbuseGuard.class, AbuseGuardTest.Cfg.class})
@TestPropertySource(properties = {"spring.data.redis.database=7", "spring.data.redis.port=${REDIS_PORT:56379}"})
class AbuseGuardTest {

    @TestConfiguration
    static class Cfg {
        @Bean AgentProperties props() { return new AgentProperties("http://x", 10, 3, 5, 5, 30, 20, 10, 5, 0.55, "m", ""); }
        @Bean AbuseGuard.ClassifierCall classifier() {
            return msg -> msg.contains("bài văn") ? "{\"trongPhamVi\":false,\"loai\":\"NGOAI_LE\"}" : "{\"trongPhamVi\":true,\"loai\":null}";
        }
    }

    @Autowired AbuseGuard guard;

    @Test
    void quaDai() {
        assertThatThrownBy(() -> guard.checkLength("12345678901")).isInstanceOf(AgentException.class).extracting("status").hasToString("400 BAD_REQUEST");
    }

    @Test
    void vuotLuot5Phut() {
        UUID u = UUID.randomUUID();
        guard.checkRate(u); guard.checkRate(u); guard.checkRate(u);
        assertThatThrownBy(() -> guard.checkRate(u)).isInstanceOf(AgentException.class).extracting("status").hasToString("429 TOO_MANY_REQUESTS");
    }

    @Test
    void tra429KemRetryAfter() {
        UUID u = UUID.randomUUID();
        guard.checkRate(u); guard.checkRate(u); guard.checkRate(u);
        assertThatThrownBy(() -> guard.checkRate(u)).isInstanceOfSatisfying(AgentException.class, e -> {
            long s = Long.parseLong(e.headers().get("Retry-After"));
            assertThat(s).isBetween(1L, 300L);
        });
    }

    @Test
    void phanLoai() {
        assertThat(guard.classify("viết giúp tôi bài văn tả mẹ").inScope()).isFalse();
        assertThat(guard.classify("tháng này tôi còn nợ bao nhiêu").inScope()).isTrue();
    }
}
