package vn.edu.srp.agent.repository;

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
import vn.edu.srp.agent.entity.PendingAction;

@DataRedisTest
@Import({PendingActionStore.class, PendingActionStoreTest.Cfg.class})
@TestPropertySource(properties = {"spring.data.redis.database=7", "spring.data.redis.port=${REDIS_PORT:56379}"})
class PendingActionStoreTest {

    @org.springframework.boot.test.context.TestConfiguration
    static class Cfg {
        @org.springframework.context.annotation.Bean
        AgentProperties props() { return new AgentProperties("http://x", 1000, 5, 30, 20, 10, 5, 0.55, "m", ""); }
        @org.springframework.context.annotation.Bean
        ObjectMapper om() { return new ObjectMapper().findAndRegisterModules(); }
    }

    static final String RUN = UUID.randomUUID().toString();

    @Autowired PendingActionStore store;
    @Autowired StringRedisTemplate redis;

    private PendingAction moi(String conv) {
        // Hoi thoai ngau nhien moi lan chay: Redis db 7 giu lai du lieu cua lan truoc.
        return new PendingAction(UUID.randomUUID().toString(), UUID.randomUUID(), conv + "-" + RUN, "soan_dang_ky_khach",
                "POST", "/api/v1/residence/visitors", new ObjectMapper().createObjectNode(), "Đăng ký khách",
                List.of("Minh"), Instant.now(), null);
    }

    @Test
    void takeChiDungMotLan() {
        var a = moi("c1");
        store.save(a, 1L);
        assertThat(store.take(a.id())).isPresent();
        assertThat(store.take(a.id())).isEmpty();
    }

    @Test
    void theLuotSauHuyMoiTheLuotTruoc() {
        var cu1 = moi("c2");
        var cu2 = moi("c2");
        store.save(cu1, 100L);
        store.save(cu2, 100L);
        var moi = moi("c2");
        store.save(moi, 200L);
        assertThat(store.take(cu1.id())).isEmpty();
        assertThat(store.take(cu2.id())).isEmpty();
        assertThat(store.take(moi.id())).isPresent();
    }

    @Test
    void haiTheCungLuotDeuXacNhanDuoc() {
        var minh = moi("c4");
        var lan = moi("c4");
        store.save(minh, 100L);
        store.save(lan, 100L);
        assertThat(store.take(minh.id())).isPresent();
        assertThat(store.take(lan.id())).isPresent();
    }

    @Test
    void luotCuLuuSauKhongXoaTheLuotMoiHon() {
        var moi = moi("c7");
        store.save(moi, 200L);        // luot moi hon soan truoc
        var cham = moi("c7");
        store.save(cham, 100L);       // luot cu hon (chay dong thoi) luu sau
        assertThat(store.take(moi.id())).isPresent();
    }

    @Test
    void hoiThoaiKhacKhongAnhHuong() {
        var a = moi("c5");
        store.save(a, 100L);
        store.save(moi("c6"), 200L);
        assertThat(store.take(a.id())).isPresent();
    }

    @Test
    void coHanSuDung() {
        var a = moi("c3");
        store.save(a, 3L);
        assertThat(redis.getExpire("agent:action:" + a.id())).isBetween(1L, 600L);
    }
}
