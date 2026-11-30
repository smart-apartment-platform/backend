package vn.edu.srp.gateway.service;

import java.net.InetSocketAddress;
import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.ReactiveMongoTemplate;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import reactor.core.publisher.Mono;
import vn.edu.srp.gateway.config.PermissionCatalog;
import vn.edu.srp.gateway.entity.AuditEntry;
import vn.edu.srp.gateway.filter.AuditLogFilter;
import vn.edu.srp.gateway.config.SecurityConfig;

/**
 * Dung va ghi mot ban ghi nhat ky thao tac vao Mongo — fire-and-forget, loi chi log. Dung chung boi
 * {@link AuditLogFilter} (request qua duoc phan quyen) va bo xu ly 403 cua SecurityConfig (request
 * bi chan o tang phan quyen, khong toi duoc filter).
 */
@Component
public class AuditWriter {

    /** identity-service gan ten dang nhap vao response /auth/login (ca khi that bai) — gateway doc roi go. */
    public static final String AUDIT_USERNAME_HEADER = "X-Audit-Username";
    /** Attribute giu ten lay tu header, vi header da bi go truoc khi response gui di. */
    public static final String ATTR_USERNAME = AuditWriter.class.getName() + ".username";

    private static final Logger log = LoggerFactory.getLogger(AuditWriter.class);
    private static final int UA_MAX = 300;

    private final ReactiveMongoTemplate mongo;

    public AuditWriter(ReactiveMongoTemplate mongo) {
        this.mongo = mongo;
    }

    /** Ghi request bi chan 403 o tang phan quyen: nguoi dung lay tu principal (token hop le, thieu quyen). */
    public Mono<Void> ghiBiChan(ServerWebExchange exchange, int status) {
        ServerHttpRequest req = exchange.getRequest();
        String path = req.getPath().pathWithinApplication().value();
        if (req.getMethod() == null || !path.startsWith(AuditRules.PREFIX + "/")) return Mono.empty();
        Instant at = Instant.now();
        long batDau = System.nanoTime();
        return exchange.getPrincipal()
                .ofType(JwtAuthenticationToken.class)
                .map(JwtAuthenticationToken::getToken)
                .doOnNext(jwt -> ghi(exchange, jwt, path, at, batDau, status))
                .switchIfEmpty(Mono.fromRunnable(() -> ghi(exchange, null, path, at, batDau, status)))
                .then()
                .onErrorResume(e -> Mono.empty());
    }

    public void ghi(ServerWebExchange exchange, Jwt jwt, String path, Instant at, long batDau, int status) {
        try {
            ServerHttpRequest req = exchange.getRequest();
            List<String> roles = jwt != null ? jwt.getClaimAsStringList("roles") : null;
            List<String> perms = jwt == null ? List.of()
                    : PermissionCatalog.hieuLuc(roles, jwt.getClaimAsStringList("perms")).stream()
                            .map(PermissionCatalog.Quyen::code).toList();
            String username = jwt != null ? jwt.getClaimAsString("username") : exchange.getAttribute(ATTR_USERNAME);
            AuditEntry entry = new AuditEntry(null, at,
                    jwt != null ? jwt.getSubject() : null,
                    username,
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
}
