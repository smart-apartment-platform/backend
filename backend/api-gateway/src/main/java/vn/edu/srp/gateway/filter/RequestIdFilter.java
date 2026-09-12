package vn.edu.srp.gateway.filter;

import java.util.UUID;

import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;

import reactor.core.publisher.Mono;

/**
 * Gan mot ma dinh danh duy nhat cho moi request va chuyen no xuong cac dich vu phia sau.
 *
 * <p>Mot request di qua gateway roi toi hai ba dich vu roi lan sang Kafka. Khong co ma
 * xuyen suot thi luc co su co gan nhu khong the ghep log cua cac dich vu lai voi nhau.
 *
 * <p>La {@link WebFilter} chu KHONG phai {@code GlobalFilter}: GlobalFilter chi chay cho
 * request duoc DINH TUYEN, nen /actuator/** va /fallback cua chinh gateway se khong co ma —
 * ma day lai dung la nhung duong dan can lan vet khi he thong co van de. WebFilter chay
 * truoc toan bo, phu het moi request.
 *
 * <p>Ton trong ma san co tu ben ngoai (nginx, client) de chuoi khong bi dut; khong co thi
 * tu sinh. Ma cung duoc tra ve trong header phan hoi de nguoi dung bao loi kem theo.
 */
@Component
public class RequestIdFilter implements WebFilter, Ordered {

    public static final String HEADER = "X-Request-Id";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String requestId = exchange.getRequest().getHeaders().getFirst(HEADER);
        if (requestId == null || requestId.isBlank()) {
            requestId = UUID.randomUUID().toString();
        }
        String finalRequestId = requestId;

        exchange.getResponse().getHeaders().set(HEADER, finalRequestId);
        return chain.filter(exchange.mutate()
                .request(r -> r.headers(h -> h.set(HEADER, finalRequestId)))
                .build());
    }

    @Override
    public int getOrder() {
        // Truoc ca chuoi filter cua Spring Security, de log cua chinh cac loi 401/403 cung
        // mang ma nay.
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
