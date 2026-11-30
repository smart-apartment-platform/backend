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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tai lieu API mo cho khach chua dang nhap: Swagger UI cua gateway (/api/v1/docs/**) va
 * OpenAPI JSON cua dich vu (/api/v1/<dich vu>/v3/api-docs). Moi duong khac van doi token.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(GatewayErrorTest.FakeDecoderConfig.class)
@TestPropertySource(properties = {
        // Bo RequestRateLimiter (can Redis) giong ResidenceRegistrationTimeoutTest.
        "spring.cloud.gateway.server.webflux.default-filters[0].name=AddRequestHeader",
        "spring.cloud.gateway.server.webflux.default-filters[0].args.name=X-QA-Test",
        "spring.cloud.gateway.server.webflux.default-filters[0].args.value=api-docs",
        "management.health.redis.enabled=false"
})
class ApiDocsPublicTest {
    /** Dich vu residence gia: tra lai duong dan nhan duoc trong mot JSON. */
    private static final HttpServer BACKEND = start();
    @Autowired WebTestClient client;

    private static HttpServer start() {
        try {
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                byte[] body = ("{\"openapi\":\"3.1.0\",\"path\":\"" + exchange.getRequestURI().getPath() + "\"}")
                        .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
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
    void docsShortcutRedirectsToSwaggerUiWithoutToken() {
        client.get().uri("/api/v1/docs").exchange()
                .expectStatus().is3xxRedirection()
                .expectHeader().location("/api/v1/docs/swagger-ui/index.html");
    }

    @Test
    void swaggerUiAssetsLiveUnderDocsPathWithoutToken() {
        client.get().uri("/api/v1/docs/swagger-ui/index.html").exchange()
                .expectStatus().isOk()
                .expectBody(String.class).value(html -> assertThat(html).contains("swagger-ui"));
        // Initializer duoc springdoc tiem configUrl -> phai tro vao /api/v1/docs, khong phai /v3.
        client.get().uri("/api/v1/docs/swagger-ui/swagger-initializer.js").exchange()
                .expectStatus().isOk()
                .expectBody(String.class).value(js -> assertThat(js).contains("/api/v1/docs/api-docs/swagger-config"));
    }

    @Test
    void swaggerConfigListsTheFiveServices() {
        client.get().uri("/api/v1/docs/api-docs/swagger-config").exchange()
                .expectStatus().isOk()
                .expectBody(String.class).value(json -> assertThat(json).contains(
                        "/api/v1/identity/v3/api-docs", "/api/v1/residence/v3/api-docs",
                        "/api/v1/access/v3/api-docs", "/api/v1/billing/v3/api-docs",
                        "/api/v1/agent/v3/api-docs"));
    }

    @Test
    void serviceApiDocsPassThroughWithoutToken() {
        client.get().uri("/api/v1/residence/v3/api-docs").exchange()
                .expectStatus().isOk()
                .expectBody(String.class).value(json -> assertThat(json).contains("\"path\":\"/v3/api-docs\""));
    }

    @Test
    void otherPathsStillRequireToken() {
        client.get().uri("/api/v1/residence/residents").exchange().expectStatus().isUnauthorized();
        client.post().uri("/api/v1/residence/v3/api-docs").exchange().expectStatus().isUnauthorized();
        client.get().uri("/api/v1/residence/v3/api-docs/x").exchange().expectStatus().isUnauthorized();
    }
}
