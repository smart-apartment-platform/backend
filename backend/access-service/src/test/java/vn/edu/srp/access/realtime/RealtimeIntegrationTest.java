package vn.edu.srp.access.realtime;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import vn.edu.srp.access.entity.AccessEvent;
import vn.edu.srp.access.service.AlertService;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import vn.edu.srp.access.entity.Gate;

/**
 * Duong di that: tuEvent -> commit -> Redis ws:broadcast -> RealtimeHub -> client WebSocket.
 * Can Postgres (DB nhap TEST_DB_URL), Redis va Kafka cua docker-compose.infra.yml; thieu
 * Redis thi bo qua thay vi do.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RealtimeIntegrationTest {

    private static final String REDIS_HOST = System.getenv().getOrDefault("TEST_REDIS_HOST", "localhost");
    private static final int REDIS_PORT = Integer.parseInt(System.getenv().getOrDefault("TEST_REDIS_PORT", "56379"));

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv().getOrDefault("TEST_DB_URL", "jdbc:postgresql://localhost:55432/srp"));
        r.add("spring.datasource.username", () -> System.getenv().getOrDefault("TEST_DB_USER", "access_user"));
        r.add("spring.datasource.password", () -> System.getenv().getOrDefault("TEST_DB_PASSWORD", "access_dev"));
        r.add("spring.datasource.hikari.maximum-pool-size", () -> "5");
        r.add("spring.data.redis.host", () -> REDIS_HOST);
        r.add("spring.data.redis.port", () -> REDIS_PORT);
        r.add("spring.kafka.listener.auto-startup", () -> "false");
    }

    @BeforeAll
    static void canRedis() {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(REDIS_HOST, REDIS_PORT), 500);
        } catch (Exception e) {
            assumeTrue(false, "Khong co Redis o " + REDIS_HOST + ":" + REDIS_PORT);
        }
    }

    @LocalServerPort int port;
    @Autowired AlertService alerts;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate jdbc;

    @Test
    void canhBaoMoiDenDuocClientWebSocket() throws Exception {
        BlockingQueue<String> nhan = new LinkedBlockingQueue<>();
        WebSocketSession s = new StandardWebSocketClient().execute(new TextWebSocketHandler() {
            @Override
            protected void handleTextMessage(WebSocketSession session, TextMessage message) {
                nhan.add(message.getPayload());
            }
        }, "ws://localhost:" + port + "/ws/realtime").get(5, TimeUnit.SECONDS);
        try {
            // Gate rieng moi lan chay de khong gop vao canh bao cu trong DB nhap.
            String gate = "IT_" + System.nanoTime();
            var r = tx.execute(st -> alerts.tuEvent(AccessEvent.faceScan(null, null, null, "IN", "DENIED",
                    "khong nhan ra", 0.1f, gate, null))).orElseThrow();

            String tin = nhan.poll(5, TimeUnit.SECONDS);
            assertThat(tin).isNotNull().contains("\"type\":\"canh-bao.moi\"")
                    .contains("\"loai\":\"NGUOI_LA\"").contains(r.id().toString());

            jdbc.update("delete from access.security_alert where id = ?", r.id());
        } finally {
            s.close();
        }
    }
}
