package vn.edu.srp.agent.action;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.redis.DataRedisTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.TestPropertySource;
import vn.edu.srp.agent.config.AgentProperties;

@DataRedisTest
@Import({PendingActionStore.class, PendingActionStoreTest.Cfg.class})
@TestPropertySource(properties = {"spring.data.redis.database=7", "spring.data.redis.port=${REDIS_PORT:56379}"})
class PendingActionStoreTest {

    @org.springframework.boot.test.context.TestConfiguration
    static class Cfg {
        @org.springframework.context.annotation.Bean
        AgentProperties props() { return new AgentProperties("http://x", 1000, 20, 200, 5, 30, 20, 10, 5, 0.55, "m", ""); }
        @org.springframework.context.annotation.Bean
        ObjectMapper om() { return new ObjectMapper().findAndRegisterModules(); }
    }

    @Autowired PendingActionStore store;
    @Autowired StringRedisTemplate redis;

    private PendingAction moi(String conv) {
        return new PendingAction(UUID.randomUUID().toString(), UUID.randomUUID(), conv, "soan_dang_ky_khach",
                "POST", "/api/v1/residence/visitors", new ObjectMapper().createObjectNode(), "Đăng ký khách",
                List.of("Minh"), Instant.now());
    }

    @Test
    void takeChiDungMotLan() {
        var a = moi("c1");
        store.save(a, "t1");
        assertThat(store.take(a.id())).isPresent();
        assertThat(store.take(a.id())).isEmpty();
    }

    @Test
    void theLuotSauHuyMoiTheLuotTruoc() {
        var cu1 = moi("c2");
        var cu2 = moi("c2");
        store.save(cu1, "luot-1");
        store.save(cu2, "luot-1");
        var moi = moi("c2");
        store.save(moi, "luot-2");
        assertThat(store.take(cu1.id())).isEmpty();
        assertThat(store.take(cu2.id())).isEmpty();
        assertThat(store.take(moi.id())).isPresent();
    }

    @Test
    void haiTheCungLuotDeuXacNhanDuoc() {
        var minh = moi("c4");
        var lan = moi("c4");
        store.save(minh, "luot-1");
        store.save(lan, "luot-1");
        assertThat(store.take(minh.id())).isPresent();
        assertThat(store.take(lan.id())).isPresent();
    }

    @Test
    void hoiThoaiKhacKhongAnhHuong() {
        var a = moi("c5");
        store.save(a, "luot-1");
        store.save(moi("c6"), "luot-2");
        assertThat(store.take(a.id())).isPresent();
    }

    @Test
    void coHanSuDung() {
        var a = moi("c3");
        store.save(a, "t3");
        assertThat(redis.getExpire("agent:action:" + a.id())).isBetween(1L, 600L);
    }
}
