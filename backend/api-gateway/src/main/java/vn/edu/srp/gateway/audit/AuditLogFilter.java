package vn.edu.srp.gateway.audit;

import java.net.InetSocketAddress;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.data.mongodb.core.ReactiveMongoTemplate;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;

import reactor.core.publisher.Mono;
import reactor.core.publisher.SignalType;
import vn.edu.srp.gateway.config.PermissionCatalog;

/**
 * Ghi nhat ky thao tac vao Mongo SAU khi co response, bat dong bo (#6 goi P1).
 *
 * <p>La WebFilter dat SAU chuoi Spring Security (order 0 &gt; -100) de doc duoc principal JWT
 * da kiem chu ky. Request bi Spring Security chan 401/403 khong toi day nen khong duoc ghi;
 * 401 do token bi thu hoi (JwtClaimsRelayFilter) va 403 ngoai ca (ShiftGuardFilter) van duoc ghi.
 *
 * <p>Ban ghi la fire-and-forget: loi Mongo chi log, khong lam cham hay hong request.
 */
@Component
public class AuditLogFilter implements WebFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(AuditLogFilter.class);
    private static final int UA_MAX = 300;

    private final ReactiveMongoTemplate mongo;

    public AuditLogFilter(ReactiveMongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        return exchange.getPrincipal()
                .ofType(JwtAuthenticationToken.class)
                .map(auth -> Optional.of(auth.getToken()))
                .defaultIfEmpty(Optional.empty())
                .flatMap(jwt -> {
                    ServerHttpRequest req = exchange.getRequest();
                    String path = req.getPath().pathWithinApplication().value();
                    if (req.getMethod() == null || !AuditRules.canGhi(req.getMethod(), path, jwt.isPresent())) {
                        return chain.filter(exchange);
                    }
                    long batDau = System.nanoTime();
                    Instant at = Instant.now();
                    return chain.filter(exchange)
                            .doFinally(sig -> ghi(exchange, jwt.orElse(null), path, at, batDau, sig));
                });
    }

    private void ghi(ServerWebExchange exchange, Jwt jwt, String path, Instant at, long batDau, SignalType sig) {
        try {
            ServerHttpRequest req = exchange.getRequest();
            HttpStatusCode code = exchange.getResponse().getStatusCode();
            int status = code != null ? code.value() : (sig == SignalType.ON_ERROR ? 500 : 200);
            List<String> roles = jwt != null ? jwt.getClaimAsStringList("roles") : null;
            List<String> perms = jwt == null ? List.of()
                    : PermissionCatalog.hieuLuc(roles, jwt.getClaimAsStringList("perms")).stream()
                            .map(PermissionCatalog.Quyen::code).toList();
            AuditEntry entry = new AuditEntry(null, at,
                    jwt != null ? jwt.getSubject() : null,
                    jwt != null ? jwt.getClaimAsString("username") : null,
                    roles != null ? roles : List.of(),
                    perms,
                    req.getMethod().name(),
                    path,
                    status,
                    (System.nanoTime() - batDau) / 1_000_000,
                    ip(req),
                    userAgent(req),
                    AuditRules.nhan(req.getMethod(), path));
            mongo.insert(entry, AuditEntry.COLLECTION)
                    .subscribe(ok -> { }, err -> log.warn("Khong ghi duoc nhat ky thao tac {} {}: {}",
                            entry.method(), path, err.toString()));
        } catch (RuntimeException e) {
            log.warn("Loi dung ban ghi nhat ky thao tac {}: {}", path, e.toString());
        }
    }

    /** Sau nginx/Vite proxy: lay IP dau cua X-Forwarded-For, roi X-Real-IP, roi dia chi ket noi. */
    private static String ip(ServerHttpRequest req) {
        String xff = req.getHeaders().getFirst("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        String real = req.getHeaders().getFirst("X-Real-IP");
        if (real != null && !real.isBlank()) {
            return real.trim();
        }
        InetSocketAddress remote = req.getRemoteAddress();
        return remote != null && remote.getAddress() != null ? remote.getAddress().getHostAddress() : null;
    }

    private static String userAgent(ServerHttpRequest req) {
        String ua = req.getHeaders().getFirst("User-Agent");
        return ua != null && ua.length() > UA_MAX ? ua.substring(0, UA_MAX) : ua;
    }

    @Override
    public int getOrder() {
        // Sau WebFilterChainProxy cua Spring Security (-100): principal da co.
        return 0;
    }
}
