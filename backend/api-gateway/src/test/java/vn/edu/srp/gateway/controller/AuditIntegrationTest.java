package vn.edu.srp.gateway.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.data.mongodb.core.ReactiveMongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import vn.edu.srp.gateway.client.HoiTrongCa;
import vn.edu.srp.gateway.entity.AuditEntry;

/**
 * Nhat ky thao tac (#6 goi P1): request nao duoc ghi, ghi gi, va API tra cuu chi ADMIN.
 * Mongo duoc gia bang mock ReactiveMongoTemplate — test khong dung Mongo that.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = {
        "spring.cloud.gateway.server.webflux.default-filters[0].name=CircuitBreaker",
        "spring.cloud.gateway.server.webflux.default-filters[0].args.name=mackhoDichVu",
        "spring.cloud.gateway.server.webflux.default-filters[0].args.fallbackUri=forward:/fallback",
        "SERVICE_IDENTITY_URI=http://localhost:59999",
        "SERVICE_RESIDENCE_URI=http://localhost:59999",
        "SERVICE_BILLING_URI=http://localhost:59999",
        "SERVICE_ACCESS_URI=http://localhost:59999",
        "SERVICE_AI_URI=http://localhost:59999",
        "management.health.redis.enabled=false"
})
class AuditIntegrationTest {

    private static final String UUID = "3f2b8c1e-9a4d-4e5f-8b6a-1c2d3e4f5a6b";

    @Autowired
    WebTestClient client;

    @Autowired
    ReactiveMongoTemplate mongo;

    @TestConfiguration
    static class Gia {

        @Bean
        @Primary
        ReactiveMongoTemplate mongoGia() {
            ReactiveMongoTemplate m = Mockito.mock(ReactiveMongoTemplate.class);
            when(m.insert(any(AuditEntry.class), anyString())).thenAnswer(i -> Mono.just(i.getArgument(0)));
            return m;
        }

        @Bean
        @Primary
        HoiTrongCa luonTrongCa() {
            return id -> Mono.just(new HoiTrongCa.KetQua(true, true));
        }

        @Bean
        @Primary
        ReactiveStringRedisTemplate redisKhongThuHoi() {
            var redis = Mockito.mock(ReactiveStringRedisTemplate.class);
            when(redis.hasKey(anyString())).thenReturn(Mono.just(false));
            return redis;
        }

        @Bean
        ReactiveJwtDecoder reactiveJwtDecoder() {
            return token -> switch (token) {
                case "admin" -> Mono.just(jwt("u-admin", "admin", List.of("ADMIN"), List.of()));
                case "quanly" -> Mono.just(jwt("u-quanly", "quanly", List.of("MANAGER"), List.of("DOOR_CONTROL")));
                default -> Mono.error(new BadJwtException("sai"));
            };
        }

        private static Jwt jwt(String sub, String username, List<String> roles, List<String> perms) {
            return new Jwt("gia", Instant.now(), Instant.now().plusSeconds(900), Map.of("alg", "none"),
                    Map.of("sub", sub, "username", username, "roles", roles, "perms", perms, "jti", "jti-" + sub));
        }
    }

    @BeforeEach
    void xoaGoi() {
        clearInvocations(mongo);
    }

    private AuditEntry banGhiDuocGhi() {
        ArgumentCaptor<AuditEntry> cap = ArgumentCaptor.forClass(AuditEntry.class);
        verify(mongo, timeout(3000)).insert(cap.capture(), eq("audit_log"));
        return cap.getValue();
    }

    @Test
    @DisplayName("POST co token -> ghi day du truong, nhan tieng Viet, khong luu query")
    void ghiThaoTac() {
        client.post().uri("/api/v1/residence/residents/" + UUID + "?access_token=bimat")
                .header("Authorization", "Bearer quanly")
                .header("User-Agent", "JUnit")
                .header("X-Forwarded-For", "10.0.0.7, 172.18.0.1")
                .exchange();
        // POST /residents/{id} khong co trong bang -> nhan mac dinh
        AuditEntry e = banGhiDuocGhi();
        assertThat(e.userId()).isEqualTo("u-quanly");
        assertThat(e.username()).isEqualTo("quanly");
        assertThat(e.roles()).containsExactly("MANAGER");
        assertThat(e.perms()).containsExactly("DOOR_CONTROL");
        assertThat(e.method()).isEqualTo("POST");
        assertThat(e.path()).isEqualTo("/api/v1/residence/residents/" + UUID).doesNotContain("bimat");
        assertThat(e.action()).isEqualTo("POST /api/v1/residence/residents/{id}");
        assertThat(e.status()).isGreaterThanOrEqualTo(400);
        assertThat(e.ip()).isEqualTo("10.0.0.7");
        assertThat(e.userAgent()).isEqualTo("JUnit");
        assertThat(e.at()).isNotNull();
        assertThat(e.durationMs()).isGreaterThanOrEqualTo(0);
    }

    @Test
    @DisplayName("DELETE cu dan -> nhan 'Xóa cư dân'")
    void nhanXoaCuDan() {
        client.delete().uri("/api/v1/residence/residents/" + UUID)
                .header("Authorization", "Bearer admin").exchange();
        assertThat(banGhiDuocGhi().action()).isEqualTo("Xóa cư dân");
    }

    @Test
    @DisplayName("dang nhap khong token -> van ghi, username null (khong doc body)")
    void ghiDangNhap() {
        client.post().uri("/api/v1/identity/auth/login")
                .bodyValue(Map.of("username", "admin", "password", "admin123"))
                .exchange();
        AuditEntry e = banGhiDuocGhi();
        assertThat(e.action()).isEqualTo("Đăng nhập");
        assertThat(e.userId()).isNull();
        assertThat(e.username()).isNull();
        assertThat(e.toString()).doesNotContain("admin123");
    }

    @Test
    @DisplayName("forgot/reset-password cong khai (khong 401) va duoc ghi")
    void quenMatKhauCongKhai() {
        client.post().uri("/api/v1/identity/auth/forgot-password").bodyValue(Map.of("login", "admin"))
                .exchange().expectStatus().value(st -> assertThat(st).isNotIn(401, 403));
        assertThat(banGhiDuocGhi().action()).isEqualTo("Quên mật khẩu");
        clearInvocations(mongo);
        client.post().uri("/api/v1/identity/auth/reset-password")
                .bodyValue(Map.of("token", "t", "newPassword", "matkhau123"))
                .exchange().expectStatus().value(st -> assertThat(st).isNotIn(401, 403));
        assertThat(banGhiDuocGhi().action()).isEqualTo("Đặt lại mật khẩu");
    }

    @Test
    @DisplayName("GET thuong va /auth/refresh -> khong ghi")
    void khongGhi() {
        client.get().uri("/api/v1/residence/residents").header("Authorization", "Bearer admin").exchange();
        client.post().uri("/api/v1/identity/auth/refresh").bodyValue(Map.of("refreshToken", "x")).exchange();
        verify(mongo, after(1500).never()).insert(any(AuditEntry.class), anyString());
    }

    @Test
    @DisplayName("Mongo loi -> request van tra binh thuong")
    void mongoLoi() {
        when(mongo.insert(any(AuditEntry.class), anyString())).thenReturn(Mono.error(new RuntimeException("mongo chet")));
        try {
            client.get().uri("/actuator/health").exchange().expectStatus().isOk();
            client.delete().uri("/api/v1/residence/residents/" + UUID)
                    .header("Authorization", "Bearer admin").exchange()
                    .expectStatus().value(s -> assertThat(s).isIn(503, 500));
        } finally {
            when(mongo.insert(any(AuditEntry.class), anyString())).thenAnswer(i -> Mono.just(i.getArgument(0)));
        }
    }

    // --- API tra cuu --------------------------------------------------------------------

    @Test
    @DisplayName("MANAGER goi /audit -> 403; khong token -> 401")
    void chiAdmin() {
        client.get().uri("/api/v1/audit").header("Authorization", "Bearer quanly").exchange()
                .expectStatus().isForbidden();
        client.get().uri("/api/v1/audit/actions").header("Authorization", "Bearer quanly").exchange()
                .expectStatus().isForbidden();
        client.get().uri("/api/v1/audit").exchange().expectStatus().isUnauthorized();
    }

    @Test
    @DisplayName("ADMIN tra cuu: phan trang, loc, moi nhat truoc")
    void traCuu() {
        AuditEntry mau = new AuditEntry(null, Instant.parse("2026-10-26T01:00:00Z"), "u1", "quanly",
                List.of("MANAGER"), List.of(), "POST", "/api/v1/residence/residents", 201, 12, "10.0.0.1", "UA",
                "Tạo cư dân");
        when(mongo.count(any(Query.class), eq(AuditEntry.class), eq("audit_log"))).thenReturn(Mono.just(73L));
        when(mongo.find(any(Query.class), eq(AuditEntry.class), eq("audit_log"))).thenReturn(Flux.just(mau));

        client.get().uri(u -> u.path("/api/v1/audit")
                        .queryParam("from", "2026-10-01T00:00:00+07:00")
                        .queryParam("to", "2026-10-31T00:00:00Z")
                        .queryParam("userId", "u1")
                        .queryParam("username", "quan")
                        .queryParam("action", "Tạo cư dân")
                        .queryParam("status", "success")
                        .queryParam("q", "residents")
                        .queryParam("page", 2).queryParam("size", 20).build())
                .header("Authorization", "Bearer admin").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.total").isEqualTo(73)
                .jsonPath("$.page").isEqualTo(2)
                .jsonPath("$.size").isEqualTo(20)
                .jsonPath("$.items[0].action").isEqualTo("Tạo cư dân")
                .jsonPath("$.items[0].username").isEqualTo("quanly")
                .jsonPath("$.items[0].at").isEqualTo("2026-10-26T01:00:00Z");

        ArgumentCaptor<Query> cap = ArgumentCaptor.forClass(Query.class);
        verify(mongo).find(cap.capture(), eq(AuditEntry.class), eq("audit_log"));
        Query q = cap.getValue();
        assertThat(q.getSkip()).isEqualTo(40);
        assertThat(q.getLimit()).isEqualTo(20);
        assertThat(q.getSortObject()).isEqualTo(new Document("at", -1));
        Document dk = q.getQueryObject();
        String s = dk.toJson();
        assertThat(s).contains("\"userId\": \"u1\"", "\"action\": \"Tạo cư dân\"", "$lt\": 400", "$gte", "$lte", "$or");
    }

    @Test
    @DisplayName("status=error -> status >= 400; tham so sai -> 400")
    void traCuuLoi() {
        when(mongo.count(any(Query.class), eq(AuditEntry.class), eq("audit_log"))).thenReturn(Mono.just(0L));
        when(mongo.find(any(Query.class), eq(AuditEntry.class), eq("audit_log"))).thenReturn(Flux.empty());
        client.get().uri("/api/v1/audit?status=error").header("Authorization", "Bearer admin").exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.items").isEmpty().jsonPath("$.size").isEqualTo(50);
        ArgumentCaptor<Query> cap = ArgumentCaptor.forClass(Query.class);
        verify(mongo).find(cap.capture(), eq(AuditEntry.class), eq("audit_log"));
        assertThat(cap.getValue().getQueryObject().toJson()).contains("$gte\": 400");

        client.get().uri("/api/v1/audit?from=hom-qua").header("Authorization", "Bearer admin").exchange()
                .expectStatus().isBadRequest();
        client.get().uri("/api/v1/audit?status=la").header("Authorization", "Bearer admin").exchange()
                .expectStatus().isBadRequest();
    }

    @Test
    @DisplayName("/audit/actions -> danh sach nhan")
    void danhSachNhan() {
        client.get().uri("/api/v1/audit/actions").header("Authorization", "Bearer admin").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$").isArray()
                .jsonPath("$[?(@ == 'Mở cửa')]").exists();
        verify(mongo, never()).insert(any(AuditEntry.class), anyString());
    }

    @Test
    @DisplayName("bi chan quyen 403 o tang phan quyen -> van ghi nhat ky kem nguoi dung")
    void ghiKhiBiChanQuyen() {
        client.get().uri("/api/v1/audit")
                .header("Authorization", "Bearer quanly")
                .exchange()
                .expectStatus().isForbidden();
        AuditEntry e = banGhiDuocGhi();
        assertThat(e.username()).isEqualTo("quanly");
        assertThat(e.userId()).isEqualTo("u-quanly");
        assertThat(e.method()).isEqualTo("GET");
        assertThat(e.path()).isEqualTo("/api/v1/audit");
        assertThat(e.status()).isEqualTo(403);
    }
}
