package vn.edu.srp.gateway;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(GatewayErrorTest.FakeDecoderConfig.class)
@TestPropertySource(properties = {
        "spring.cloud.gateway.server.webflux.default-filters[0].name=AddRequestHeader",
        "spring.cloud.gateway.server.webflux.default-filters[0].args.name=X-QA-Test",
        "spring.cloud.gateway.server.webflux.default-filters[0].args.value=registration-budget",
        "resilience4j.timelimiter.configs.default.timeoutDuration=200ms",
        "management.health.redis.enabled=false"
})
class ResidenceRegistrationTimeoutTest {
    private static final HttpServer BACKEND = start();
    @Autowired WebTestClient client;

    private static HttpServer start() {
        try {
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                try {
                    exchange.getRequestBody().readAllBytes();
                    Thread.sleep("POST".equals(exchange.getRequestMethod()) ? 11_000 : 700);
                    byte[] body = exchange.getRequestURI().getPath().getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                catch (IOException ignored) { /* The normal route is deliberately cancelled. */ }
                finally { exchange.close(); }
            });
            server.start(); return server;
        } catch (IOException e) { throw new IllegalStateException(e); }
    }

    @DynamicPropertySource
    static void uri(DynamicPropertyRegistry r) {
        r.add("SERVICE_RESIDENCE_URI", () -> "http://127.0.0.1:" + BACKEND.getAddress().getPort());
    }
    @AfterAll static void close() { BACKEND.stop(0); }

    @Test
    void registrationPostCanOutliveTheNormalTenSecondNetworkTimeout() {
        client.mutate().responseTimeout(Duration.ofSeconds(30)).build().post()
                .uri("/api/v1/residence/residents/me/faces/check")
                .header("Authorization", "Bearer hop-le-cudan").bodyValue("QA delayed backend")
                .exchange().expectStatus().isOk().expectBody(String.class)
                .isEqualTo("/residents/me/faces/check");
    }

    @Test
    void normalGetDoesNotUseTheLongRegistrationBudget() {
        client.mutate().responseTimeout(Duration.ofSeconds(5)).build().get()
                .uri("/api/v1/residence/residents/me/faces")
                .header("Authorization", "Bearer hop-le-cudan")
                .exchange().expectStatus().isEqualTo(503);
    }
}
