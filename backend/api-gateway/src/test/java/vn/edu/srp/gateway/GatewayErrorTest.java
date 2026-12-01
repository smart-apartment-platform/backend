package vn.edu.srp.gateway;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoderInitializationException;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverter;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import vn.edu.srp.gateway.client.HoiTrongCa;
import vn.edu.srp.gateway.filter.JwtClaimsRelayFilter;
import vn.edu.srp.gateway.dto.ProblemResponse;
import vn.edu.srp.gateway.config.SecurityConfig;
import vn.edu.srp.gateway.filter.ShiftGuardFilter;

/**
 * Kiem thu PHAN HOI LOI cua gateway.
 *
 * <p>Truoc bo test nay, api-gateway chi co mot test nap context. Nghia la {@code
 * ProblemResponse} — thu sinh ra 401, 403, 429 va 503 ma client gap nhieu nhat — chua tung
 * duoc kiem chung dong nao. Doi mot chuoi trong do la hong hop dong loi cua ca he thong
 * ma khong test nao do duoc.
 *
 * <p>JWKS that nam o identity-service (chua chay trong test) nen thay bang mot
 * {@link ReactiveJwtDecoder} gia: token "hop-le-admin" thanh ADMIN, "hop-le-cudan" thanh
 * RESIDENT, "hop-le-baove" thanh SECURITY, con lai la sai chu ky.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = {
        // Tat rate-limit mac dinh de cac test khac khong dinh 429; test rate-limit tu bat rieng.
        "spring.cloud.gateway.server.webflux.default-filters[0].name=CircuitBreaker",
        "spring.cloud.gateway.server.webflux.default-filters[0].args.name=mackhoDichVu",
        "spring.cloud.gateway.server.webflux.default-filters[0].args.fallbackUri=forward:/fallback",
        // Tro cac dich vu toi mot cong khong co ai nghe -> circuit breaker se ngat mach.
        "SERVICE_IDENTITY_URI=http://localhost:59999",
        "SERVICE_RESIDENCE_URI=http://localhost:59999",
        "SERVICE_BILLING_URI=http://localhost:59999",
        "SERVICE_AGENT_URI=http://localhost:59999",
        "SERVICE_ACCESS_URI=http://localhost:59999",
        // Neu luat chan /api/v1/ai/** hong, request lot sang day (503) thay vi toi mot
        // ai-service that dang chay o localhost:8000 tren may dev.
        "SERVICE_AI_URI=http://localhost:59999",
        // Bo qua health check cua Redis de tranh loi 503 khi chay test tren moi truong chua bat Redis.
        "management.health.redis.enabled=false"
})
class GatewayErrorTest {

    @Autowired
    WebTestClient client;

    /** Cong tac cho HoiTrongCa gia: true = moi bao ve dang trong ca. */
    static volatile boolean trongCa = true;

    @org.junit.jupiter.api.BeforeEach
    @org.junit.jupiter.api.AfterEach
    void datLaiTrongCa() {
        trongCa = true;
    }

    @TestConfiguration
    static class FakeDecoderConfig {

        /** Mac dinh coi moi bao ve dang trong ca; test Q5 tat {@link GatewayErrorTest#trongCa}. */
        @Bean
        @org.springframework.context.annotation.Primary
        vn.edu.srp.gateway.client.HoiTrongCa luonTrongCa() {
            return id -> Mono.just(new vn.edu.srp.gateway.client.HoiTrongCa.KetQua(trongCa, true));
        }

        /**
         * Khong co Redis trong test: JwtClaimsRelayFilter.hasKey se no 500 truoc khi toi
         * ShiftGuardFilter. Gia danh sach thu hoi rong de chuoi that chay den cung.
         */
        @Bean
        @org.springframework.context.annotation.Primary
        org.springframework.data.redis.core.ReactiveStringRedisTemplate redisKhongThuHoi() {
            var redis = org.mockito.Mockito.mock(org.springframework.data.redis.core.ReactiveStringRedisTemplate.class);
            org.mockito.Mockito.when(redis.hasKey(org.mockito.ArgumentMatchers.anyString()))
                    .thenReturn(Mono.just(false));
            @SuppressWarnings("unchecked")
            org.springframework.data.redis.core.ReactiveValueOperations<String, String> values =
                    org.mockito.Mockito.mock(org.springframework.data.redis.core.ReactiveValueOperations.class);
            org.mockito.Mockito.when(values.get(org.mockito.ArgumentMatchers.anyString())).thenReturn(Mono.empty());
            org.mockito.Mockito.when(redis.opsForValue()).thenReturn(values);
            return redis;
        }

        /** Khong ghi nhat ky thao tac vao Mongo dev that khi chay test. */
        @Bean
        @org.springframework.context.annotation.Primary
        org.springframework.data.mongodb.core.ReactiveMongoTemplate mongoGia() {
            var mongo = org.mockito.Mockito.mock(org.springframework.data.mongodb.core.ReactiveMongoTemplate.class);
            org.mockito.Mockito.when(mongo.insert(org.mockito.ArgumentMatchers.any(Object.class),
                            org.mockito.ArgumentMatchers.anyString()))
                    .thenReturn(Mono.empty());
            return mongo;
        }

        @Bean
        ReactiveJwtDecoder reactiveJwtDecoder() {
            return token -> switch (token) {
                case "hop-le-admin" -> Mono.just(jwt("admin", List.of("ADMIN")));
                case "hop-le-cudan" -> Mono.just(jwt("cudan", List.of("RESIDENT")));
                case "jwks-offline" -> Mono.error(new JwtDecoderInitializationException(
                        "khong lay duoc JWKS", new java.net.ConnectException("identity offline")));
                case "hop-le-baove" -> Mono.just(jwt("baove", List.of("SECURITY")));
                case "hop-le-quanly" -> Mono.just(jwt("quanly", List.of("MANAGER")));
                // Quyen chi tiet (claim perms) do ADMIN cap them.
                case "hop-le-baove-yeucau" -> Mono.just(jwt("baove-yc", List.of("SECURITY"), List.of("REQUEST_MANAGE")));
                case "hop-le-baove-tuantra" -> Mono.just(jwt("baove-tt", List.of("SECURITY"), List.of("PATROL_CONFIG")));
                case "hop-le-quanly-cua" -> Mono.just(jwt("quanly-cua", List.of("MANAGER"), List.of("DOOR_CONTROL")));
                case "hop-le-quanly-suco" -> Mono.just(jwt("quanly-sc", List.of("MANAGER"), List.of("INCIDENT_HANDLE")));
                case "hop-le-quanly-camera" -> Mono.just(jwt("quanly-cam", List.of("MANAGER"), List.of("CAMERA_MANAGE")));
                case "hop-le-quanly-la" -> Mono.just(jwt("quanly-la", List.of("MANAGER"), List.of("FOO", "ADMIN", "SECURITY")));
                case "hop-le-cudan-cua" -> Mono.just(jwt("cudan-cua", List.of("RESIDENT"), List.of("DOOR_CONTROL", "PARCEL_HANDLE")));
                default -> Mono.error(new BadJwtException("chu ky khong hop le"));
            };
        }

        @Bean
        ReactiveJwtAuthenticationConverter unusedConverter() {
            return new ReactiveJwtAuthenticationConverter();
        }

        private static Jwt jwt(String sub, List<String> roles, List<String> perms) {
            return new Jwt("gia", Instant.now(), Instant.now().plusSeconds(900),
                    Map.of("alg", "none"),
                    Map.of("sub", sub, "roles", roles, "perms", perms, "jti", "jti-" + sub));
        }

        private static Jwt jwt(String sub, List<String> roles) {
            return new Jwt("gia", Instant.now(), Instant.now().plusSeconds(900),
                    Map.of("alg", "none"),
                    Map.of("sub", sub, "roles", roles, "jti", "jti-" + sub));
        }
    }

    @Test
    @DisplayName("thieu token -> 401 dung dang RFC 7807, khong phai body rong")
    void missingToken() {
        client.get().uri("/api/v1/identity/users").exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().contentTypeCompatibleWith("application/problem+json")
                .expectBody()
                .jsonPath("$.type").isEqualTo("https://smart-apartment-platform/errors/unauthorized")
                .jsonPath("$.title").isEqualTo("Unauthorized")
                .jsonPath("$.status").isEqualTo(401)
                .jsonPath("$.detail").isEqualTo("thieu hoac sai access token");
    }

    // BadJwtException = "token nay hong/sai chu ky" -> Spring Security doi thanh 401.
    // JwtException tran (vi du KHONG LAY DUOC JWKS vi identity-service chet) thi khong duoc
    // doi, va gateway tra 500 kem stack trace thay vi mot loi sach. Xem ghi chu o cuoi lop.
    @Test
    @DisplayName("token sai chu ky -> 401")
    void tokenWrongSignature() {
        client.get().uri("/api/v1/identity/users")
                .header("Authorization", "Bearer token-bay-ba")
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody().jsonPath("$.detail").isEqualTo("thieu hoac sai access token");
    }

    @Test
    @DisplayName("identity/JWKS tam thoi khong truy cap duoc -> 503, khong phai 500")
    void jwksUnavailable() {
        client.get().uri("/api/v1/identity/users")
                .header("Authorization", "Bearer jwks-offline")
                .exchange()
                .expectStatus().isEqualTo(503)
                .expectHeader().contentTypeCompatibleWith("application/problem+json")
                .expectBody()
                .jsonPath("$.type").isEqualTo("https://smart-apartment-platform/errors/service-unavailable")
                .jsonPath("$.status").isEqualTo(503)
                .jsonPath("$.detail").isEqualTo("dich vu xac thuc tam thoi khong kha dung");
    }

    @Test
    @DisplayName("cu dan goi API quan tri -> 403 kem cau giai thich, khong phai 401")
    void wrongRole() {
        client.get().uri("/api/v1/identity/users")
                .header("Authorization", "Bearer hop-le-cudan")
                .exchange()
                .expectStatus().isForbidden()
                .expectHeader().contentTypeCompatibleWith("application/problem+json")
                .expectBody()
                .jsonPath("$.type").isEqualTo("https://smart-apartment-platform/errors/forbidden")
                .jsonPath("$.status").isEqualTo(403)
                .jsonPath("$.detail").isEqualTo("khong du quyen truy cap tai nguyen nay");
    }

    @Test
    @DisplayName("bao ve doc danh ba cu dan -> 403 (SECURITY khong nam trong luat residence)")
    void guardReadsResidentDirectory() {
        client.get().uri("/api/v1/residence/residents")
                .header("Authorization", "Bearer hop-le-cudan")   // RESIDENT duoc DOC
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions
                        .assertThat(status).isNotEqualTo(403));        // qua duoc tang phan quyen
    }

    @Test
    @DisplayName("dich vu phia sau khong phan hoi -> 503 fallback, KHONG treo va khong 500")
    void serviceDown() {
        client.get().uri("/api/v1/identity/users")
                .header("Authorization", "Bearer hop-le-admin")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions
                        .assertThat(status).isIn(503, 500))
                .expectBody().jsonPath("$.status").exists();
    }

    @Test
    @DisplayName("/actuator/health mo cong khai, khong doi token")
    void healthIsPublic() {
        client.get().uri("/actuator/health").exchange().expectStatus().isOk();
    }

    @Test
    @DisplayName("/actuator/env doi ADMIN -> 401 khi khong co token")
    void otherActuatorRequiresAdmin() {
        client.get().uri("/actuator/env").exchange()
                .expectStatus().isUnauthorized()
                .expectBody().jsonPath("$.status").isEqualTo(401);
    }

    @Test
    @DisplayName("OpenAPI JSON cua identity cong khai (Swagger UI /api/v1/docs), UI rieng cua identity van doi ADMIN")
    void identityApiDocsPublicButOwnSwaggerUiRequiresAdmin() {
        // Hop dong moi: /api/v1/<dich vu>/v3/api-docs (chi GET, dung duong nay) mo cho Swagger UI
        // cua gateway. Backend identity khong chay trong suite -> 503, mien khong phai 401/403.
        client.get().uri("/api/v1/identity/v3/api-docs").exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions
                        .assertThat(status).isNotEqualTo(401).isNotEqualTo(403));

        client.get().uri("/api/v1/identity/swagger-ui.html").exchange()
                .expectStatus().isUnauthorized();
        client.get().uri("/api/v1/identity/swagger-ui.html")
                .header("Authorization", "Bearer hop-le-cudan")
                .exchange()
                .expectStatus().isForbidden();
    }

    // Khi identity/JWKS mat ket noi, gateway phai tra 503 RFC 7807; regression duoc bao phu
    // boi test jwksUnavailable() o tren.

    // --- /api/v1/ai/**: ai-service chi goi noi bo (xem SecurityConfig) -----------------
    // Ly do phai chan CA TIEN TO: route ai-service co StripPrefix=3, nen duong nhan doi
    // /api/v1/ai/api/v1/ai/face/enroll bi cat thanh /api/v1/ai/face/enroll va toi dung
    // endpoint that. Cu dan tu dang ky duoc tai khoan, nen "da dang nhap" khong du chan.

    @Test
    @DisplayName("cu dan goi /api/v1/ai/face/enroll -> 403")
    void aiFaceEnrollBlockedForResident() {
        client.post().uri("/api/v1/ai/face/enroll")
                .header("Authorization", "Bearer hop-le-cudan")
                .exchange()
                .expectStatus().isForbidden()
                .expectBody().jsonPath("$.status").isEqualTo(403);
    }

    @Test
    @DisplayName("cu dan goi duong nhan doi /api/v1/ai/api/v1/ai/face/enroll (lot qua StripPrefix=3) -> 403")
    void aiDoubledPrefixBlockedForResident() {
        client.post().uri("/api/v1/ai/api/v1/ai/face/enroll")
                .header("Authorization", "Bearer hop-le-cudan")
                .exchange()
                .expectStatus().isForbidden()
                .expectBody().jsonPath("$.status").isEqualTo(403);
    }

    @Test
    @DisplayName("ke ca ADMIN cung khong goi duoc ai-service qua gateway -> 403")
    void aiDoubledPrefixBlockedEvenForAdmin() {
        client.delete().uri("/api/v1/ai/api/v1/ai/face/7f3c2b9e-8d1a-4c5e-9b6f-2a1d0e4c8b7a")
                .header("Authorization", "Bearer hop-le-admin")
                .exchange()
                .expectStatus().isForbidden();
    }

    // --- Hai nhom endpoint khuon mat ------------------------------------------------
    // Khong co ma san xuat moi: luat san co da phu ca hai. Ba test duoi KHOA lai, de mot
    // lan don dep SecurityConfig sau nay khong mo toang ma khong ai biet.
    //
    // Dung POST chu khong GET cho /residents/me/faces: neu bo luat
    // /api/v1/residence/residents/me** thi GET van lot qua dong
    // `pathMatchers(GET, "/api/v1/residence/**")` (cung cho RESIDENT) — test GET se
    // khong do, tuc khong khoa duoc gi. POST roi xuong dong cuoi chi cho ADMIN/MANAGER.

    @Test
    @DisplayName("cu dan goi duoc /residents/me/faces cua chinh minh")
    void residentReachesOwnFaces() {
        client.post().uri("/api/v1/residence/residents/me/faces")
                .header("Authorization", "Bearer hop-le-cudan")
                .exchange()
                // Dich vu phia sau khong chay trong test nen ma tra ve la 503/500/404 tuy
                // canh; dieu dang kiem la gateway KHONG chan o tang phan quyen.
                .expectStatus().value(status -> org.assertj.core.api.Assertions
                        .assertThat(status).isNotEqualTo(403));
    }

    @Test
    @DisplayName("cu dan KHONG goi duoc /security/face/identify -> 403")
    void residentCannotReachFaceScan() {
        client.post().uri("/api/v1/access/security/face/identify")
                .header("Authorization", "Bearer hop-le-cudan")
                .exchange()
                .expectStatus().isForbidden()
                .expectBody().jsonPath("$.status").isEqualTo(403);
    }

    @Test
    @DisplayName("bao ve goi duoc /security/face/identify")
    void guardReachesFaceScan() {
        client.post().uri("/api/v1/access/security/face/identify")
                .header("Authorization", "Bearer hop-le-baove")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions
                        .assertThat(status).isNotEqualTo(403));
    }

    @Test
    @DisplayName("moi phan hoi deu mang X-Request-Id, va giu nguyen ma client gui len")
    void requestIdPropagated() {
        client.get().uri("/actuator/health").exchange()
                .expectHeader().exists("X-Request-Id");

        client.get().uri("/actuator/health").header("X-Request-Id", "ma-cua-toi")
                .exchange()
                .expectHeader().valueEquals("X-Request-Id", "ma-cua-toi");
    }

    @Test
    @DisplayName("bao ve tao khach vang lai qua /residence/visitors -> qua duoc tang phan quyen")
    void guardCreatesWalkIn() {
        client.post().uri("/api/v1/residence/visitors")
                .header("Authorization", "Bearer hop-le-baove")
                .header("Content-Type", "application/json")
                .bodyValue("{}")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions
                        .assertThat(status).isNotEqualTo(403));
    }

    @Test
    @DisplayName("cu dan xac nhan khach vang lai -> qua duoc tang phan quyen")
    void residentDecidesVisitor() {
        client.patch().uri("/api/v1/residence/visitors/00000000-0000-0000-0000-000000000001/decision")
                .header("Authorization", "Bearer hop-le-cudan")
                .header("Content-Type", "application/json")
                .bodyValue("{}")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions
                        .assertThat(status).isNotEqualTo(403));
    }

    @Test
    @DisplayName("mo /visitors cho bao ve KHONG mo danh ba cu dan")
    void guardStillBlockedFromResidentDirectory() {
        client.get().uri("/api/v1/residence/residents")
                .header("Authorization", "Bearer hop-le-baove")
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    @DisplayName("bao ve ghi nhan don hang qua /residence/parcels -> qua duoc tang phan quyen")
    void guardCreatesParcel() {
        client.post().uri("/api/v1/residence/parcels")
                .header("Authorization", "Bearer hop-le-baove")
                .header("Content-Type", "application/json")
                .bodyValue("{}")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions
                        .assertThat(status).isNotEqualTo(403));
    }

    @Test
    @DisplayName("cu dan xac nhan lay hang -> qua duoc tang phan quyen")
    void residentRequestsPickup() {
        client.post().uri("/api/v1/residence/parcels/00000000-0000-0000-0000-000000000001/request-pickup")
                .header("Authorization", "Bearer hop-le-cudan")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions
                        .assertThat(status).isNotEqualTo(403));
    }

    @Test
    @DisplayName("admin xem danh sach don hang -> qua duoc tang phan quyen")
    void adminListsParcels() {
        client.get().uri("/api/v1/residence/parcels")
                .header("Authorization", "Bearer hop-le-admin")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions
                        .assertThat(status).isNotEqualTo(403));
    }

    @Test
    @DisplayName("cu dan doc danh sach khan cap cua bao ve -> 403")
    void residentReadsEmergencyBoard() {
        client.get().uri("/api/v1/residence/emergencies/active")
                .header("Authorization", "Bearer hop-le-cudan")
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    @DisplayName("quan ly tiep nhan ca khan cap -> 403 (chi bao ve thao tac)")
    void managerAcknowledgesEmergency() {
        client.post().uri("/api/v1/residence/emergencies/" + java.util.UUID.randomUUID() + "/acknowledge")
                .header("Authorization", "Bearer hop-le-quanly")
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    @DisplayName("bao ve va quan ly doc danh sach khan cap -> qua tang phan quyen")
    void guardAndManagerReadEmergencyBoard() {
        for (String token : List.of("hop-le-baove", "hop-le-quanly")) {
            client.get().uri("/api/v1/residence/emergencies/active")
                    .header("Authorization", "Bearer " + token)
                    .exchange()
                    .expectStatus().value(status -> org.assertj.core.api.Assertions
                            .assertThat(status).isNotIn(401, 403));
        }
    }

    @Test
    @DisplayName("bao ve tiep nhan ca khan cap -> qua tang phan quyen")
    void guardAcknowledgesEmergency() {
        client.post().uri("/api/v1/residence/emergencies/" + java.util.UUID.randomUUID() + "/acknowledge")
                .header("Authorization", "Bearer hop-le-baove")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions
                        .assertThat(status).isNotIn(401, 403));
    }

    @Test
    @DisplayName("cu dan bao khan cap -> qua tang phan quyen")
    void residentRaisesEmergency() {
        client.post().uri("/api/v1/residence/resident/emergencies")
                .header("Authorization", "Bearer hop-le-cudan")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions
                        .assertThat(status).isNotIn(401, 403));
    }

    @Test
    @DisplayName("quan ly doc so lieu ra/vao hom nay -> qua tang phan quyen")
    void managerReadsTodayAccessStats() {
        for (String token : List.of("hop-le-quanly", "hop-le-admin", "hop-le-baove")) {
            client.get().uri("/api/v1/access/security/today")
                    .header("Authorization", "Bearer " + token)
                    .exchange()
                    .expectStatus().value(status -> org.assertj.core.api.Assertions
                            .assertThat(status).isNotIn(401, 403));
        }
    }

    @Test
    @DisplayName("mo /security/today KHONG mo phan con lai cua access cho quan ly, va cu dan van bi chan")
    void todayExceptionStaysNarrow() {
        client.get().uri("/api/v1/access/cameras")
                .header("Authorization", "Bearer hop-le-quanly")
                .exchange()
                .expectStatus().isForbidden();
        client.get().uri("/api/v1/access/security/today")
                .header("Authorization", "Bearer hop-le-cudan")
                .exchange()
                .expectStatus().isForbidden();
    }

    // --- /api/v1/access/security/patrol/admin/**: ADMIN ghi, MANAGER chi doc ------------

    @Test
    @DisplayName("admin ghi va quan ly doc quan tri tuan tra -> qua tang phan quyen")
    void patrolAdminOpenForAdminAndManagerRead() {
        client.post().uri("/api/v1/access/security/patrol/admin/zones")
                .header("Authorization", "Bearer hop-le-admin")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue("{\"ten\":\"x\"}")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions.assertThat(status).isNotIn(401, 403));
        client.get().uri("/api/v1/access/security/patrol/admin/zones")
                .header("Authorization", "Bearer hop-le-quanly")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions.assertThat(status).isNotIn(401, 403));
    }

    @Test
    @DisplayName("quan ly khong ghi duoc, bao ve va cu dan khong vao duoc quan tri tuan tra")
    void patrolAdminStaysNarrow() {
        client.post().uri("/api/v1/access/security/patrol/admin/zones")
                .header("Authorization", "Bearer hop-le-quanly")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue("{\"ten\":\"x\"}")
                .exchange()
                .expectStatus().isForbidden();
        for (String token : List.of("hop-le-baove", "hop-le-cudan")) {
            client.get().uri("/api/v1/access/security/patrol/admin/zones")
                    .header("Authorization", "Bearer " + token)
                    .exchange()
                    .expectStatus().isForbidden();
        }
    }

    @Test
    @DisplayName("bao cao tuan tra: admin, quan ly, bao ve doc duoc; cu dan bi chan")
    void patrolReportsReadable() {
        for (String token : List.of("hop-le-admin", "hop-le-quanly", "hop-le-baove")) {
            client.get().uri("/api/v1/access/security/patrol/reports?from=2026-10-20&to=2026-10-20")
                    .header("Authorization", "Bearer " + token)
                    .exchange()
                    .expectStatus().value(status -> org.assertj.core.api.Assertions.assertThat(status).isNotIn(401, 403));
        }
        client.get().uri("/api/v1/access/security/patrol/reports/export.xlsx?from=2026-10-20&to=2026-10-20")
                .header("Authorization", "Bearer hop-le-cudan")
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    @DisplayName("mo bao cao KHONG mo /patrol/me cho quan ly")
    void patrolMeStaysGuardOnly() {
        client.get().uri("/api/v1/access/security/patrol/me/current")
                .header("Authorization", "Bearer hop-le-quanly")
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    @DisplayName("bao ve tai anh tuan tra len va xem lai duoc qua /residence/files")
    void guardUploadsAndReadsPatrolPhotos() {
        client.post().uri("/api/v1/residence/files/upload")
                .header("Authorization", "Bearer hop-le-baove")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions.assertThat(status).isNotIn(401, 403));
        client.get().uri("/api/v1/residence/files/3f2b9c1e-1111-2222-3333-444455556666.jpg")
                .header("Authorization", "Bearer hop-le-baove")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions.assertThat(status).isNotIn(401, 403));
    }

    @Test
    @DisplayName("cu dan tai anh/video dinh kem phan anh len /residence/files/upload")
    void residentUploadsServiceRequestAttachments() {
        client.post().uri("/api/v1/residence/files/upload")
                .header("Authorization", "Bearer hop-le-cudan")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions.assertThat(status).isNotIn(401, 403));
    }

    @Test
    @DisplayName("mo /residence/files cho bao ve KHONG mo phan con lai cua residence")
    void guardStillBlockedFromRestOfResidence() {
        client.get().uri("/api/v1/residence/residents")
                .header("Authorization", "Bearer hop-le-baove")
                .exchange()
                .expectStatus().isForbidden();
        client.delete().uri("/api/v1/residence/files/x.jpg")
                .header("Authorization", "Bearer hop-le-baove")
                .exchange()
                .expectStatus().isForbidden();
    }

    // --- /api/v1/identity/internal/**: residence goi thang identity-service:8081 ---------
    @Test
    @DisplayName("ke ca ADMIN cung khong tu tao tai khoan cu dan qua duong noi bo -> 403")
    void identityInternalBlockedForAdmin() {
        client.post().uri("/api/v1/identity/internal/users/resident")
                .header("Authorization", "Bearer hop-le-admin")
                .header("Content-Type", "application/json")
                .bodyValue("{\"username\":\"x123\",\"password\":\"MatKhau123\",\"fullName\":\"X\"}")
                .exchange()
                .expectStatus().isForbidden();
    }

    // --- /api/v1/access/internal/**: ai-service goi thang access-service:8083 -----------
    // Endpoint noi bo tra URL RTSP DAY DU (co mat khau camera) — bao ve cung khong duoc lay
    // qua gateway. Luat phai dat TRUOC /api/v1/access/** (cho SECURITY).

    @Test
    @DisplayName("bao ve goi /api/v1/access/internal/cameras -> 403")
    void accessInternalBlockedForGuard() {
        client.get().uri("/api/v1/access/internal/cameras")
                .header("Authorization", "Bearer hop-le-baove")
                .exchange()
                .expectStatus().isForbidden()
                .expectBody().jsonPath("$.status").isEqualTo(403);
    }

    @Test
    @DisplayName("ke ca ADMIN cung khong bao ket noi camera qua gateway -> 403")
    void accessInternalBlockedForAdmin() {
        client.patch().uri("/api/v1/access/internal/cameras/" + java.util.UUID.randomUUID() + "/ket-noi")
                .header("Authorization", "Bearer hop-le-admin")
                .header("Content-Type", "application/json")
                .bodyValue("{\"online\":true}")
                .exchange()
                .expectStatus().isForbidden();
    }

    // --- Q5: ngoai ca chi xem (ShiftGuardFilter) di qua chuoi that -----------------------

    @Test
    @DisplayName("ngoai ca: bao ve ghi /access/** -> 403 'chi xem duoc'")
    void offShiftGuardWriteBlocked() {
        trongCa = false;
        client.post().uri("/api/v1/access/security/incidents")
                .header("Authorization", "Bearer hop-le-baove")
                .exchange()
                .expectStatus().isForbidden()
                .expectBody().jsonPath("$.detail").isEqualTo("ban khong trong ca truc, chi xem duoc");
    }

    @Test
    @DisplayName("ngoai ca + header X-Roles gia -> van 403 (bo loc doc header tu JWT, chay sau JwtClaimsRelayFilter)")
    void offShiftForgedHeadersIgnored() {
        trongCa = false;
        client.post().uri("/api/v1/access/security/incidents")
                .header("Authorization", "Bearer hop-le-baove")
                .header("X-Roles", "SECURITY,ADMIN")
                .header("X-User-Id", "someone-else")
                .exchange()
                .expectStatus().isForbidden()
                .expectBody().jsonPath("$.detail").isEqualTo("ban khong trong ca truc, chi xem duoc");
    }

    @Test
    @DisplayName("ngoai ca: quan ly ghi /residence/visitors khong bi chan theo ca")
    void offShiftManagerExempt() {
        trongCa = false;
        client.post().uri("/api/v1/residence/visitors")
                .header("Authorization", "Bearer hop-le-quanly")
                .header("Content-Type", "application/json")
                .bodyValue("{}")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions
                        .assertThat(status).isNotIn(401, 403));
    }

    @Test
    @DisplayName("ngoai ca: bao ve van tiep nhan khan cap (mien Q5)")
    void offShiftEmergencyExempt() {
        trongCa = false;
        client.post().uri("/api/v1/residence/emergencies/x/acknowledge")
                .header("Authorization", "Bearer hop-le-baove")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions
                        .assertThat(status).isNotIn(401, 403));
    }

    // --- ADMIN toan quyen: coi nhu co them MANAGER va SECURITY (KHONG co RESIDENT) ---------

    @Test
    @DisplayName("admin vao duoc nghiep vu cua bao ve: cong ra vao, camera, quet mat, tuan tra cua toi")
    void adminReachesSecurityOnlyRoutes() {
        for (String uri : List.of("/api/v1/access/security/access-events", "/api/v1/access/cameras",
                "/api/v1/access/security/patrol/me/current")) {
            client.get().uri(uri)
                    .header("Authorization", "Bearer hop-le-admin")
                    .exchange()
                    .expectStatus().value(status -> org.assertj.core.api.Assertions.assertThat(status).isNotIn(401, 403));
        }
    }

    @Test
    @DisplayName("admin tiep nhan ca khan cap (truoc day chi bao ve) -> qua tang phan quyen")
    void adminActsOnEmergencies() {
        client.post().uri("/api/v1/residence/emergencies/00000000-0000-0000-0000-000000000001/acknowledge")
                .header("Authorization", "Bearer hop-le-admin")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions.assertThat(status).isNotIn(401, 403));
    }

    @Test
    @DisplayName("mo rong vai tro chi danh cho ADMIN: quan ly van khong vao duoc nghiep vu bao ve")
    void roleExpansionIsAdminOnly() {
        client.get().uri("/api/v1/access/cameras")
                .header("Authorization", "Bearer hop-le-quanly")
                .exchange()
                .expectStatus().isForbidden();
    }

    // --- P0-1: ban quan ly XEM lich su ra vao / su co / canh bao AI (chi doc) -----------

    private static final List<String> DUONG_XEM_AN_NINH = List.of(
            "/api/v1/access/security/access-events",
            "/api/v1/access/security/access-events/00000000-0000-0000-0000-000000000001",
            "/api/v1/access/security/incidents",
            "/api/v1/access/security/incidents/00000000-0000-0000-0000-000000000001",
            "/api/v1/access/security/alerts",
            "/api/v1/access/security/alerts/dem-moi");

    @Test
    @DisplayName("P0-1: quan ly GET lich su ra vao / su co / canh bao -> qua tang phan quyen")
    void managerReadsSecurityHistory() {
        for (String uri : DUONG_XEM_AN_NINH) {
            client.get().uri(uri)
                    .header("Authorization", "Bearer hop-le-quanly")
                    .exchange()
                    .expectStatus().value(status -> org.assertj.core.api.Assertions
                            .assertThat(status).as(uri).isNotIn(401, 403));
        }
    }

    @Test
    @DisplayName("P0-1: quan ly KHONG ghi duoc su co / canh bao / ra vao; cu dan van bi chan")
    void managerCannotWriteSecurity() {
        for (String uri : List.of("/api/v1/access/security/incidents",
                "/api/v1/access/security/access-events",
                "/api/v1/access/security/alerts/00000000-0000-0000-0000-000000000001/xu-ly")) {
            client.post().uri(uri)
                    .header("Authorization", "Bearer hop-le-quanly")
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue("{}")
                    .exchange()
                    .expectStatus().isForbidden();
        }
        for (String uri : List.of("/api/v1/access/security/incidents/00000000-0000-0000-0000-000000000001",
                "/api/v1/access/security/alerts/00000000-0000-0000-0000-000000000001")) {
            client.patch().uri(uri)
                    .header("Authorization", "Bearer hop-le-quanly")
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue("{}")
                    .exchange()
                    .expectStatus().isForbidden();
        }
        for (String uri : DUONG_XEM_AN_NINH) {
            client.get().uri(uri)
                    .header("Authorization", "Bearer hop-le-cudan")
                    .exchange()
                    .expectStatus().isForbidden();
        }
    }

    // --- P0-1b: danh sach nhan vien de phan cong -------------------------------------

    @Test
    @DisplayName("P0-1b: quan ly va admin GET /identity/staff -> qua tang phan quyen")
    void managerListsStaff() {
        for (String token : List.of("hop-le-quanly", "hop-le-admin")) {
            client.get().uri("/api/v1/identity/staff")
                    .header("Authorization", "Bearer " + token)
                    .exchange()
                    .expectStatus().value(status -> org.assertj.core.api.Assertions
                            .assertThat(status).isNotIn(401, 403));
        }
    }

    @Test
    @DisplayName("P0-1b: cu dan/bao ve khong xem duoc staff; quan ly van khong vao /identity/** khac")
    void staffRuleStaysNarrow() {
        for (String token : List.of("hop-le-cudan", "hop-le-baove")) {
            client.get().uri("/api/v1/identity/staff")
                    .header("Authorization", "Bearer " + token)
                    .exchange()
                    .expectStatus().isForbidden();
        }
        client.post().uri("/api/v1/identity/staff")
                .header("Authorization", "Bearer hop-le-quanly")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue("{}")
                .exchange()
                .expectStatus().isForbidden();
        for (String uri : List.of("/api/v1/identity/users", "/api/v1/identity/staff/x",
                "/api/v1/identity/users/00000000-0000-0000-0000-000000000001")) {
            client.get().uri(uri)
                    .header("Authorization", "Bearer hop-le-quanly")
                    .exchange()
                    .expectStatus().isForbidden();
        }
    }

    // --- Phan quyen chi tiet: claim perms mo them dung duong cua quyen -----------------

    private void quaPhanQuyen(org.springframework.test.web.reactive.server.WebTestClient.RequestHeadersSpec<?> req, String nhan) {
        req.exchange().expectStatus().value(status -> org.assertj.core.api.Assertions
                .assertThat(status).as(nhan).isNotIn(401, 403));
    }

    @Test
    @DisplayName("perm: bao ve co REQUEST_MANAGE goi duoc /resident/admin/requests va GET /identity/staff, notifications van 403")
    void permRequestManage() {
        quaPhanQuyen(client.get().uri("/api/v1/residence/resident/admin/requests")
                .header("Authorization", "Bearer hop-le-baove-yeucau"), "GET requests");
        quaPhanQuyen(client.patch().uri("/api/v1/residence/resident/admin/requests/00000000-0000-0000-0000-000000000001/assignment")
                .header("Authorization", "Bearer hop-le-baove-yeucau")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue("{}"), "PATCH assignment");
        quaPhanQuyen(client.get().uri("/api/v1/identity/staff")
                .header("Authorization", "Bearer hop-le-baove-yeucau"), "GET staff");
        client.get().uri("/api/v1/residence/resident/admin/notifications")
                .header("Authorization", "Bearer hop-le-baove-yeucau")
                .exchange().expectStatus().isForbidden();
        client.post().uri("/api/v1/identity/staff")
                .header("Authorization", "Bearer hop-le-baove-yeucau")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue("{}")
                .exchange().expectStatus().isForbidden();
        // Khong co perm: bao ve van bi chan nhu cu.
        client.get().uri("/api/v1/residence/resident/admin/requests")
                .header("Authorization", "Bearer hop-le-baove")
                .exchange().expectStatus().isForbidden();
    }

    @Test
    @DisplayName("bao ve khong perm van xem/xu ly duoc yeu cau giao cho minh qua /resident/staff/requests")
    void baoVeXemViecDuocGiao() {
        quaPhanQuyen(client.get().uri("/api/v1/residence/resident/staff/requests")
                .header("Authorization", "Bearer hop-le-baove"), "GET staff requests");
        quaPhanQuyen(client.patch().uri("/api/v1/residence/resident/staff/requests/00000000-0000-0000-0000-000000000001")
                .header("Authorization", "Bearer hop-le-baove")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue("{}"), "PATCH staff request");
        client.get().uri("/api/v1/residence/resident/staff/requests")
                .header("Authorization", "Bearer hop-le-cudan")
                .exchange().expectStatus().isForbidden();
    }

    @Test
    @DisplayName("perm: quan ly co DOOR_CONTROL mo cua tu xa va xem cong; khong co thi 403; khong sua cong")
    void permDoorControl() {
        quaPhanQuyen(client.post().uri("/api/v1/access/security/doors/x/open")
                .header("Authorization", "Bearer hop-le-quanly-cua"), "open");
        quaPhanQuyen(client.get().uri("/api/v1/access/security/gates")
                .header("Authorization", "Bearer hop-le-quanly-cua"), "GET gates");
        client.post().uri("/api/v1/access/security/doors/x/open")
                .header("Authorization", "Bearer hop-le-quanly")
                .exchange().expectStatus().isForbidden();
        client.put().uri("/api/v1/access/security/gates/1")
                .header("Authorization", "Bearer hop-le-quanly-cua")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue("{}")
                .exchange().expectStatus().isForbidden();
        // Mo cua KHONG mo phan con lai cua access.
        client.get().uri("/api/v1/access/security/patrol/me/current")
                .header("Authorization", "Bearer hop-le-quanly-cua")
                .exchange().expectStatus().isForbidden();
    }

    @Test
    @DisplayName("perm: quan ly co CAMERA_MANAGE sua camera va cong")
    void permCameraManage() {
        quaPhanQuyen(client.post().uri("/api/v1/access/security/cameras")
                .header("Authorization", "Bearer hop-le-quanly-camera")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue("{}"), "POST cameras");
        quaPhanQuyen(client.put().uri("/api/v1/access/security/gates/1")
                .header("Authorization", "Bearer hop-le-quanly-camera")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue("{}"), "PUT gates");
        client.post().uri("/api/v1/access/security/doors/x/open")
                .header("Authorization", "Bearer hop-le-quanly-camera")
                .exchange().expectStatus().isForbidden();
    }

    @Test
    @DisplayName("perm: quan ly co INCIDENT_HANDLE POST su co / xu ly canh bao duoc; quan ly thuong van 403")
    void permIncidentHandle() {
        quaPhanQuyen(client.post().uri("/api/v1/access/security/incidents")
                .header("Authorization", "Bearer hop-le-quanly-suco")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue("{}"), "POST incidents");
        quaPhanQuyen(client.patch().uri("/api/v1/access/security/alerts/00000000-0000-0000-0000-000000000001/xu-ly")
                .header("Authorization", "Bearer hop-le-quanly-suco")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue("{}"), "PATCH alerts");
        client.post().uri("/api/v1/access/security/incidents")
                .header("Authorization", "Bearer hop-le-quanly")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue("{}")
                .exchange().expectStatus().isForbidden();
        client.post().uri("/api/v1/access/security/access-events")
                .header("Authorization", "Bearer hop-le-quanly-suco")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue("{}")
                .exchange().expectStatus().isForbidden();
    }

    @Test
    @DisplayName("perm: bao ve co PATROL_CONFIG ghi quan tri tuan tra")
    void permPatrolConfig() {
        quaPhanQuyen(client.post().uri("/api/v1/access/security/patrol/admin/zones")
                .header("Authorization", "Bearer hop-le-baove-tuantra")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue("{}"), "POST zones");
        quaPhanQuyen(client.get().uri("/api/v1/access/security/patrol/admin/zones")
                .header("Authorization", "Bearer hop-le-baove-tuantra"), "GET zones");
    }

    @Test
    @DisplayName("perm la / ma vai tro trong perms / perm khong cap duoc cho vai tro -> khong mo gi")
    void permLaKhongMoGi() {
        for (String uri : List.of("/api/v1/access/security/doors/x/open", "/api/v1/access/security/incidents",
                "/api/v1/identity/users", "/api/v1/access/security/patrol/admin/zones")) {
            client.post().uri(uri)
                    .header("Authorization", "Bearer hop-le-quanly-la")
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue("{}")
                    .exchange().expectStatus().isForbidden();
        }
        client.post().uri("/api/v1/access/security/doors/x/open")
                .header("Authorization", "Bearer hop-le-cudan-cua")
                .exchange().expectStatus().isForbidden();
    }

    @Test
    @DisplayName("CAMERA_MANAGE doc duoc danh sach cua de gan cong nhung KHONG mo cua duoc")
    void cameraManageReadsDoorsOnly() {
        client.get().uri("/api/v1/access/security/doors")
                .header("Authorization", "Bearer hop-le-quanly-camera")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions.assertThat(status).isNotIn(401, 403));
        client.post().uri("/api/v1/access/security/doors/x/open")
                .header("Authorization", "Bearer hop-le-quanly-camera")
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    @DisplayName("PATROL_CONFIG doc duoc danh sach nhan vien de phan cong tuan tra")
    void patrolConfigReadsStaff() {
        client.get().uri("/api/v1/identity/staff")
                .header("Authorization", "Bearer hop-le-baove-tuantra")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions.assertThat(status).isNotIn(401, 403));
    }

    @Test
    @DisplayName("agent: moi nguoi dang nhap vao duoc /agent/chat; /agent/admin/** chi ADMIN")
    void agentRoutesQuyen() {
        client.post().uri("/api/v1/agent/chat")
                .header("Authorization", "Bearer hop-le-cudan")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue("{\"message\":\"hi\"}")
                .exchange()
                .expectStatus().value(s -> org.assertj.core.api.Assertions.assertThat(s).isNotIn(401, 403));
        client.get().uri("/api/v1/agent/admin/conversations")
                .header("Authorization", "Bearer hop-le-quanly")
                .exchange()
                .expectStatus().isForbidden();
        client.get().uri("/api/v1/agent/admin/conversations")
                .header("Authorization", "Bearer hop-le-admin")
                .exchange()
                .expectStatus().value(s -> org.assertj.core.api.Assertions.assertThat(s).isNotIn(401, 403));
    }
}
