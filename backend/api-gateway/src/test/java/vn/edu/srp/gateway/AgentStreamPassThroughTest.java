package vn.edu.srp.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.reactive.function.client.WebClient;

import com.sun.net.httpserver.HttpServer;

/**
 * text/event-stream qua route agent phai toi client TUNG SU KIEN, khong bi dem den het stream.
 * Backend gia gui "start", doi 1,5 s roi moi gui "done"; su kien dau phai toi truoc khi backend xong.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(GatewayErrorTest.FakeDecoderConfig.class)
@TestPropertySource(properties = {
        "SERVICE_IDENTITY_URI=http://localhost:59999",
        "SERVICE_RESIDENCE_URI=http://localhost:59999",
        "SERVICE_BILLING_URI=http://localhost:59999",
        "SERVICE_ACCESS_URI=http://localhost:59999",
        "SERVICE_AI_URI=http://localhost:59999",
        "management.health.redis.enabled=false"
})
class AgentStreamPassThroughTest {

    private static final HttpServer BACKEND = start();

    private static HttpServer start() {
        try {
            HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            s.createContext("/chat/stream", ex -> {
                ex.getResponseHeaders().add("Content-Type", "text/event-stream");
                ex.sendResponseHeaders(200, 0);
                try (OutputStream o = ex.getResponseBody()) {
                    o.write("event: start\ndata: {\"conversationId\":\"c\"}\n\n".getBytes(StandardCharsets.UTF_8));
                    o.flush();
                    Thread.sleep(1500);
                    o.write("event: done\ndata: {}\n\n".getBytes(StandardCharsets.UTF_8));
                    o.flush();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (IOException ignored) {
                    // client dong som
                }
            });
            s.start();
            return s;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void agentUri(DynamicPropertyRegistry r) {
        r.add("SERVICE_AGENT_URI", () -> "http://127.0.0.1:" + BACKEND.getAddress().getPort());
    }

    @AfterAll
    static void stop() {
        BACKEND.stop(0);
    }

    @Value("${local.server.port}")
    int port;

    @Test
    @DisplayName("agent: chat/stream di qua gateway tung su kien, khong dem")
    void streamDenTungSuKien() {
        List<Long> moc = new CopyOnWriteArrayList<>();
        List<String> sk = new CopyOnWriteArrayList<>();
        long t0 = System.nanoTime();
        WebClient.create("http://localhost:" + port).post().uri("/api/v1/agent/chat/stream")
                .header("Authorization", "Bearer hop-le-cudan")
                .contentType(MediaType.APPLICATION_JSON).bodyValue("{}")
                .exchangeToFlux(res -> {
                    assertThat(res.statusCode().value()).isEqualTo(200);
                    assertThat(res.headers().contentType().orElseThrow().isCompatibleWith(MediaType.TEXT_EVENT_STREAM)).isTrue();
                    return res.bodyToFlux(String.class);
                })
                .timeout(Duration.ofSeconds(10))
                .doOnNext(c -> { moc.add((System.nanoTime() - t0) / 1_000_000); sk.add(c); })
                .blockLast();
        String all = String.join("", sk);
        assertThat(all).contains("conversationId");
        assertThat(sk.size()).as("it nhat hai manh toi rieng").isGreaterThanOrEqualTo(2);
        assertThat(moc.get(0)).as("su kien dau toi truoc khi backend gui xong").isLessThan(1200);
        assertThat(moc.get(moc.size() - 1)).isGreaterThanOrEqualTo(1400);
    }
}
