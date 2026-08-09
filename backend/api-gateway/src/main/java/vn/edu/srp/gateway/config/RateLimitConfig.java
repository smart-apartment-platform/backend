package vn.edu.srp.gateway.config;

import java.net.InetSocketAddress;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.server.ServerWebExchange;

/**
 * Rate-limit tai Gateway bang Redis (muc 3.1, 6.5).
 *
 * <p>Dung filter RequestRateLimiter + RedisRateLimiter san co cua Spring Cloud Gateway
 * (token bucket chay bang script Lua tren Redis) thay vi tu viet. He qua: khoa trong Redis
 * do thu vien tu quan, ten dang {@code request_rate_limiter.{key}.tokens} va
 * {@code request_rate_limiter.{key}.timestamp} — khac ten {@code ratelimit:{userId}} mo ta o muc 6.5.
 * Danh doi nay chap nhan duoc vi doi lai co san thuat toan token bucket nguyen tu tren Redis.
 */
@Configuration
public class RateLimitConfig {

    /**
     * Da xac thuc thi dem theo id nguoi dung (sub) — mot nguoi dung khong the vuot han muc
     * bang cach doi IP. Chua xac thuc thi dem theo IP: day chinh la nhanh chan do mat khau
     * o /auth/login, vi luc do chua co token nen khong co gi khac de dem.
     *
     * <p>Khong bao gio tra Mono.empty(): rong nghia la Gateway bo qua rate-limit cho request do.
     */
    @Bean
    KeyResolver userOrIpKeyResolver() {
        return exchange -> exchange.getPrincipal()
                .ofType(JwtAuthenticationToken.class)
                .map(auth -> "user:" + auth.getToken().getSubject())
                // Tien to user:/ip: de hai khong gian khoa khong dam nhau.
                .defaultIfEmpty("ip:" + clientIp(exchange));
    }

    /** Du phong "unknown" khi khong doc duoc dia chi — thua con hon bo qua rate-limit. */
    private static String clientIp(ServerWebExchange exchange) {
        InetSocketAddress remote = exchange.getRequest().getRemoteAddress();
        if (remote == null || remote.getAddress() == null) {
            return "unknown";
        }
        return remote.getAddress().getHostAddress();
    }
}
