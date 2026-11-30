package vn.edu.srp.gateway.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetSocketAddress;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

/**
 * Khoa rate-limit cho khach chua dang nhap phai la IP THAT cua client, khong phai IP
 * cua nginx — neu khong moi khach vang lai dung chung mot bucket.
 */
class RateLimitConfigTest {

    /** IP container nginx trong mang srp-net. */
    private static final InetSocketAddress NGINX = new InetSocketAddress("172.18.0.10", 40000);

    private final KeyResolver resolver = new RateLimitConfig().userOrIpKeyResolver();

    private String keyOf(MockServerHttpRequest.BaseBuilder<?> request) {
        return resolver.resolve(MockServerWebExchange.from(request)).block();
    }

    @Test
    @DisplayName("sau nginx -> dem theo IP client trong X-Forwarded-For, khong theo IP nginx")
    void usesClientIpBehindNginx() {
        String key = keyOf(MockServerHttpRequest.get("/api/v1/identity/auth/login")
                .remoteAddress(NGINX)
                .header("X-Forwarded-For", "203.0.113.7"));

        assertThat(key).isEqualTo("ip:203.0.113.7");
    }

    @Test
    @DisplayName("client tu chen X-Forwarded-For gia -> van lay IP do nginx noi them o cuoi")
    void ignoresSpoofedForwardedFor() {
        // Client gui "X-Forwarded-For: 1.1.1.1", nginx ($proxy_add_x_forwarded_for) noi IP that vao cuoi.
        String key = keyOf(MockServerHttpRequest.get("/api/v1/identity/auth/login")
                .remoteAddress(NGINX)
                .header("X-Forwarded-For", "1.1.1.1, 203.0.113.7"));

        assertThat(key).isEqualTo("ip:203.0.113.7");
    }

    @Test
    @DisplayName("hai client khac IP sau nginx -> hai khoa khac nhau")
    void differentClientsGetDifferentKeys() {
        String a = keyOf(MockServerHttpRequest.get("/").remoteAddress(NGINX)
                .header("X-Forwarded-For", "203.0.113.7"));
        String b = keyOf(MockServerHttpRequest.get("/").remoteAddress(NGINX)
                .header("X-Forwarded-For", "198.51.100.9"));

        assertThat(a).isNotEqualTo(b);
    }

    @Test
    @DisplayName("han muc dang nhap -> luon theo IP that, khoa tach khoi han muc chung")
    void authKeyIsClientIpWithOwnPrefix() {
        String key = new RateLimitConfig().authIpKeyResolver().resolve(MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/v1/identity/auth/login").remoteAddress(NGINX)
                        .header("X-Forwarded-For", "1.1.1.1, 203.0.113.7"))).block();

        assertThat(key).isEqualTo("auth-ip:203.0.113.7");
    }

    @Test
    @DisplayName("goi thang gateway, khong qua nginx -> dem theo dia chi ket noi")
    void fallsBackToRemoteAddress() {
        String key = keyOf(MockServerHttpRequest.get("/")
                .remoteAddress(new InetSocketAddress("127.0.0.1", 50000)));

        assertThat(key).isEqualTo("ip:127.0.0.1");
    }
}
