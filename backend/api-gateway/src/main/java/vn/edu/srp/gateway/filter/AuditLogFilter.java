package vn.edu.srp.gateway.filter;

import java.time.Instant;
import java.util.Optional;

import org.springframework.core.Ordered;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;

import reactor.core.publisher.Mono;
import reactor.core.publisher.SignalType;
import vn.edu.srp.gateway.service.AuditRules;
import vn.edu.srp.gateway.service.AuditWriter;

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

    private final AuditWriter writer;

    public AuditLogFilter(AuditWriter writer) {
        this.writer = writer;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        // Header ten dang nhap cua identity chi danh cho nhat ky: luon go truoc khi response gui di,
        // ke ca request khong duoc ghi.
        exchange.getResponse().beforeCommit(() -> {
            String ten = exchange.getResponse().getHeaders().getFirst(AuditWriter.AUDIT_USERNAME_HEADER);
            if (ten != null) {
                exchange.getAttributes().put(AuditWriter.ATTR_USERNAME, ten);
                exchange.getResponse().getHeaders().remove(AuditWriter.AUDIT_USERNAME_HEADER);
            }
            return Mono.empty();
        });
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
                            .doFinally(sig -> {
                                HttpStatusCode code = exchange.getResponse().getStatusCode();
                                int status = code != null ? code.value() : (sig == SignalType.ON_ERROR ? 500 : 200);
                                writer.ghi(exchange, jwt.orElse(null), path, at, batDau, status);
                            });
                });
    }

    @Override
    public int getOrder() {
        // Sau WebFilterChainProxy cua Spring Security (-100): principal da co.
        return 0;
    }
}
