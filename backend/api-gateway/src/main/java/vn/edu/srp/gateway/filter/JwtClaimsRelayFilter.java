package vn.edu.srp.gateway.filter;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import reactor.core.publisher.Mono;
import vn.edu.srp.gateway.dto.ProblemResponse;
import vn.edu.srp.gateway.config.PermissionCatalog;
import vn.edu.srp.gateway.config.VaiTro;
import vn.edu.srp.gateway.config.SecurityConfig;

/**
 * Chuyen claims xuong dich vu phia sau va chan token da bi thu hoi (muc 9.1).
 *
 * <p>Chay sau chuoi filter cua Spring Security nen o day JWT da duoc verify chu ky.
 */
@Component
public class JwtClaimsRelayFilter implements GlobalFilter, Ordered {

    private static final String USER_ID_HEADER = "X-User-Id";
    private static final String ROLES_HEADER = "X-Roles";
    /** Quyen chi tiet con hieu luc, cach nhau dau phay (xem PermissionCatalog). */
    private static final String PERMS_HEADER = "X-Perms";
    /** Khoa thu hoi token khi dang xuat (muc 6.5). */
    private static final String BLACKLIST_PREFIX = "jwt:blacklist:";

    private final ReactiveStringRedisTemplate redis;

    public JwtClaimsRelayFilter(ReactiveStringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        // CHONG GIA MAO — diem bao mat quan trong nhat cua filter nay:
        // luon XOA X-User-Id/X-Roles/X-Perms do client gui len, ke ca tren request KHONG co token.
        // Dich vu phia sau tin tuyet doi hai header nay, nen neu khong xoa thi bat ky ai cung
        // tu xung ADMIN chi bang cach tu them header khi goi qua Gateway.
        ServerWebExchange sanitized = exchange.mutate()
                .request(r -> r.headers(this::removeClientClaims))
                .build();

        return exchange.getPrincipal()
                .ofType(JwtAuthenticationToken.class)
                .map(auth -> Optional.of(auth.getToken()))
                // Boc Optional vi Mono<Void> hoan tat ma khong phat gia tri; dung switchIfEmpty
                // o day se lam chain.filter() chay hai lan.
                .defaultIfEmpty(Optional.empty())
                .flatMap(token -> token
                        .map(jwt -> forwardIfNotRevoked(jwt, sanitized, chain))
                        .orElseGet(() -> chain.filter(sanitized)));
    }

    private void removeClientClaims(HttpHeaders headers) {
        headers.remove(USER_ID_HEADER);
        headers.remove(ROLES_HEADER);
        headers.remove(PERMS_HEADER);
    }

    /** Chu ky dung van chua du: token dang xuat roi thi jti nam trong blacklist Redis -> 401. */
    private Mono<Void> forwardIfNotRevoked(Jwt jwt, ServerWebExchange exchange, GatewayFilterChain chain) {
        return redis.hasKey(BLACKLIST_PREFIX + jwt.getId())
                .flatMap(revoked -> Boolean.TRUE.equals(revoked)
                        ? unauthorized(exchange)
                        : chain.filter(withClaimHeaders(jwt, exchange)));
    }

    private ServerWebExchange withClaimHeaders(Jwt jwt, ServerWebExchange exchange) {
        // Cung cach mo rong voi SecurityConfig: service phia sau thay ADMIN kem MANAGER,SECURITY.
        List<String> goc = jwt.getClaimAsStringList("roles");
        Set<String> roles = new LinkedHashSet<>(VaiTro.moRong(goc));
        // Quyen chi tiet: CHI request khop duong cua quyen moi duoc them vai tro "dong vai" —
        // khop cung kieu (PathPattern tren pathWithinApplication) voi luat cua SecurityConfig.
        List<PermissionCatalog.Quyen> perms = PermissionCatalog.hieuLuc(goc, jwt.getClaimAsStringList("perms"));
        var req = exchange.getRequest();
        roles.addAll(PermissionCatalog.dongVai(perms, req.getMethod(), req.getPath().pathWithinApplication().value()));
        return exchange.mutate()
                .request(r -> r.headers(headers -> {
                    headers.set(USER_ID_HEADER, jwt.getSubject());
                    headers.set(ROLES_HEADER, String.join(",", roles));
                    if (!perms.isEmpty()) {
                        headers.set(PERMS_HEADER, String.join(",",
                                perms.stream().map(PermissionCatalog.Quyen::code).toList()));
                    }
                }))
                .build();
    }

    /** Body theo RFC 7807 de client phan biet duoc "token bi thu hoi" voi "token het han". */
    private Mono<Void> unauthorized(ServerWebExchange exchange) {
        return ProblemResponse.write(exchange.getResponse(), HttpStatus.UNAUTHORIZED,
                "token da bi thu hoi, dang nhap lai");
    }

    @Override
    public int getOrder() {
        // Chay truoc cac filter dinh tuyen de request roi Gateway da mang dung header.
        // +1 de RateLimitProblemFilter kip boc response truoc (thu tu xac dinh, khong phu
        // thuoc may rui). RequestIdFilter khong nam trong chuoi nay — no la WebFilter nen
        // da chay truoc toan bo.
        return Ordered.HIGHEST_PRECEDENCE + 1;
    }
}
