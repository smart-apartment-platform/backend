package vn.edu.srp.gateway.filter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import reactor.core.publisher.Mono;

class JwtClaimsRelayFilterTest {

    private final AtomicReference<HttpHeaders> forwarded = new AtomicReference<>();
    private final GatewayFilterChain chain = ex -> {
        forwarded.set(ex.getRequest().getHeaders());
        return Mono.empty();
    };

    private HttpHeaders chay(MockServerHttpRequest req, List<String> roles, List<String> perms) {
        return chay(req, roles, perms, Instant.now(), null);
    }

    /** {@code thuHoiTu}: gia tri jwt:revoked-before:u1 trong Redis (epoch giay), null = chua thu hoi. */
    @SuppressWarnings("unchecked")
    private HttpHeaders chay(MockServerHttpRequest req, List<String> roles, List<String> perms,
                             Instant iat, Long thuHoiTu) {
        forwarded.set(null);
        ReactiveStringRedisTemplate redis = mock(ReactiveStringRedisTemplate.class);
        when(redis.hasKey(anyString())).thenReturn(Mono.just(false));
        ReactiveValueOperations<String, String> values = mock(ReactiveValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.get("jwt:revoked-before:u1"))
                .thenReturn(thuHoiTu == null ? Mono.empty() : Mono.just(thuHoiTu.toString()));
        Map<String, Object> claims = perms == null
                ? Map.of("sub", "u1", "roles", roles, "jti", "j1")
                : Map.of("sub", "u1", "roles", roles, "perms", perms, "jti", "j1");
        Jwt jwt = new Jwt("t", iat, iat.plusSeconds(900), Map.of("alg", "none"), claims);
        var ex = MockServerWebExchange.from(req).mutate()
                .principal(Mono.just(new JwtAuthenticationToken(jwt)))
                .build();
        new JwtClaimsRelayFilter(redis).filter(ex, chain).block();
        lastStatus = ex.getResponse().getStatusCode();
        return forwarded.get();
    }

    private org.springframework.http.HttpStatusCode lastStatus;

    @Test
    @DisplayName("tai khoan bi khoa sau khi cap token -> 401, khong cho token cu dung tiep 15 phut")
    void tokenCapTruocKhiKhoa_bi401() {
        Instant iat = Instant.parse("2026-12-01T03:20:00Z");
        var h = chay(MockServerHttpRequest.get("/api/v1/access/patrol/x").build(),
                List.of("SECURITY"), null, iat, iat.getEpochSecond() + 60);
        assertThat(h).isNull();
        assertThat(lastStatus).isEqualTo(org.springframework.http.HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("token cap SAU moc thu hoi (dang nhap lai sau khi mo khoa) -> van qua")
    void tokenCapSauMocThuHoi_qua() {
        Instant iat = Instant.parse("2026-12-01T03:20:00Z");
        var h = chay(MockServerHttpRequest.get("/api/v1/access/patrol/x").build(),
                List.of("SECURITY"), null, iat, iat.getEpochSecond() - 60);
        assertThat(h).isNotNull();
        assertThat(h.getFirst("X-User-Id")).isEqualTo("u1");
    }

    @Test
    @DisplayName("bao ve co REQUEST_MANAGE: X-Roles them MANAGER o /resident/admin/requests, X-Perms dung")
    void themActsAsDungDuong() {
        var h = chay(MockServerHttpRequest.patch("/api/v1/residence/resident/admin/requests/1").build(),
                List.of("SECURITY"), List.of("REQUEST_MANAGE"));
        assertThat(h.getFirst("X-Roles")).isEqualTo("SECURITY,MANAGER");
        assertThat(h.getFirst("X-Perms")).isEqualTo("REQUEST_MANAGE");
    }

    @Test
    @DisplayName("cung token nhung duong khac -> KHONG them actsAs")
    void khongThemOduongKhac() {
        var h = chay(MockServerHttpRequest.post("/api/v1/residence/resident/admin/notifications").build(),
                List.of("SECURITY"), List.of("REQUEST_MANAGE"));
        assertThat(h.getFirst("X-Roles")).isEqualTo("SECURITY");
    }

    @Test
    @DisplayName("khong trung lap vai tro; perms la khong them gi")
    void khongTrungVaPermsLa() {
        var h = chay(MockServerHttpRequest.get("/api/v1/residence/resident/admin/requests").build(),
                List.of("SECURITY", "MANAGER"), List.of("REQUEST_MANAGE"));
        assertThat(h.getFirst("X-Roles")).isEqualTo("SECURITY,MANAGER");

        h = chay(MockServerHttpRequest.post("/api/v1/access/security/doors/x/open").build(),
                List.of("MANAGER"), List.of("FOO", "ADMIN"));
        assertThat(h.getFirst("X-Roles")).isEqualTo("MANAGER");
        assertThat(h.get("X-Perms")).isNull();
    }

    @Test
    @DisplayName("client tu gui X-Perms/X-Roles bi xoa, ke ca khi token khong co perms")
    void xoaHeaderGiaMao() {
        var h = chay(MockServerHttpRequest.post("/api/v1/access/security/doors/x/open")
                        .header("X-Perms", "DOOR_CONTROL").header("X-Roles", "SECURITY").build(),
                List.of("MANAGER"), null);
        assertThat(h.get("X-Perms")).isNull();
        assertThat(h.getFirst("X-Roles")).isEqualTo("MANAGER");
    }

    @Test
    @DisplayName("request khong token: X-Perms client gui bi xoa")
    void khongTokenXoaXPerms() {
        ReactiveStringRedisTemplate redis = mock(ReactiveStringRedisTemplate.class);
        var ex = MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/identity/auth/login")
                .header("X-Perms", "DOOR_CONTROL").build());
        new JwtClaimsRelayFilter(redis).filter(ex, chain).block();
        assertThat(forwarded.get().get("X-Perms")).isNull();
    }
}
