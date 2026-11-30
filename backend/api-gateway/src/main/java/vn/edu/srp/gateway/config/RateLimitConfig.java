package vn.edu.srp.gateway.config;

import java.net.InetSocketAddress;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.support.ipresolver.RemoteAddressResolver;
import org.springframework.cloud.gateway.support.ipresolver.XForwardedRemoteAddressResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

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
     * Gateway dung sau nginx nen dia chi ket noi luon la IP cua nginx — dem theo no thi moi
     * khach chua dang nhap dung chung MOT bucket, mot nguoi spam la khoa /auth/login cua tat ca.
     *
     * <p>Lay phan tu CUOI cua X-Forwarded-For: do nginx ({@code $proxy_add_x_forwarded_for})
     * noi IP that vao cuoi, con cac phan tu truoc do client tu gui duoc nen khong tin.
     * Khong co header (goi thang gateway luc dev) thi dung dia chi ket noi.
     * Gia dinh: chi nginx goi duoc gateway — docker-compose khong publish cong 8080.
     */
    private static final RemoteAddressResolver CLIENT_IP = XForwardedRemoteAddressResolver.maxTrustedIndex(1);

    /**
     * Da xac thuc thi dem theo id nguoi dung (sub) — mot nguoi dung khong the vuot han muc
     * bang cach doi IP. Chua xac thuc thi dem theo IP: day chinh la nhanh chan do mat khau
     * o /auth/login, vi luc do chua co token nen khong co gi khac de dem.
     *
     * <p>Khong bao gio tra Mono.empty(): rong nghia la Gateway bo qua rate-limit cho request do.
     */
    @Bean
    @Primary   // RequestRateLimiter can MOT KeyResolver mac dinh; authIpKeyResolver chi dung khi route goi ten.
    KeyResolver userOrIpKeyResolver() {
        return exchange -> exchange.getPrincipal()
                .ofType(JwtAuthenticationToken.class)
                .map(auth -> "user:" + auth.getToken().getSubject())
                // Tien to user:/ip: de hai khong gian khoa khong dam nhau.
                .defaultIfEmpty("ip:" + clientIp(exchange));
    }

    /**
     * Han muc RIENG, chat hon cho dang nhap/dang ky/quen mat khau (route identity-auth-cong-khai):
     * luon dem theo IP, ke ca khi request kem token. Tien to rieng de khong dung chung bucket voi
     * RequestRateLimiter mac dinh cung chay tren route do (cung routeId + cung khoa = tru token hai lan).
     */
    @Bean
    KeyResolver authIpKeyResolver() {
        return exchange -> Mono.just("auth-ip:" + clientIp(exchange));
    }

    /** Du phong "unknown" khi khong doc duoc dia chi — thua con hon bo qua rate-limit. */
    private static String clientIp(ServerWebExchange exchange) {
        InetSocketAddress remote = CLIENT_IP.resolve(exchange);
        if (remote == null || remote.getAddress() == null) {
            return "unknown";
        }
        return remote.getAddress().getHostAddress();
    }
}
