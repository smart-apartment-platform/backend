package vn.edu.srp.gateway.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;

/** FallbackController doc lap: khong Spring context, chi buoc controller vao WebTestClient. */
class FallbackControllerTest {

    private final WebTestClient client = WebTestClient.bindToController(new FallbackController()).build();

    @Test
    @DisplayName("GET /fallback -> 503 ProblemDetail application/problem+json")
    void getTra503ProblemDetail() {
        client.get().uri("/fallback").exchange()
                .expectStatus().isEqualTo(503)
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.type").isEqualTo("https://smart-apartment-platform/errors/service-unavailable")
                .jsonPath("$.title").isEqualTo("Service Unavailable")
                .jsonPath("$.status").isEqualTo(503)
                .jsonPath("$.detail").isEqualTo("dich vu tam thoi khong phan hoi, vui long thu lai sau");
    }

    @Test
    @DisplayName("/fallback nhan moi method (POST, DELETE) -> van 503 cung body")
    void moiMethodDeuTra503() {
        client.post().uri("/fallback").exchange()
                .expectStatus().isEqualTo(503)
                .expectBody().jsonPath("$.status").isEqualTo(503);
        client.delete().uri("/fallback").exchange()
                .expectStatus().isEqualTo(503)
                .expectBody().jsonPath("$.title").isEqualTo("Service Unavailable");
    }
}
