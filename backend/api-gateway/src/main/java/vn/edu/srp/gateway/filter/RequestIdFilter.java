package vn.edu.srp.gateway.filter;

import java.util.UUID;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import reactor.core.publisher.Mono;

/**
 * Gan mot ma dinh danh duy nhat cho moi request va chuyen no xuong cac dich vu phia sau.
 *
 * <p>Mot request di qua gateway roi toi hai ba dich vu roi lan sang Kafka. Khong co ma
 * xuyen suot thi luc co su co gan nhu khong the ghep log cua cac dich vu lai voi nhau —
 * day la thu bat buoc phai co o kien truc nhieu dich vu.
 *
 * <p>Ton trong ma san co tu ben ngoai (nginx, client) de chuoi khong bi dut; khong co
 * thi tu sinh. Ma cung duoc tra ve trong header phan hoi de nguoi dung bao loi kem theo.
 */
@Component
public class RequestIdFilter implements GlobalFilter, Ordered {

    public static final String HEADER = "X-Request-Id";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String requestId = exchange.getRequest().getHeaders().getFirst(HEADER);
        if (requestId == null || requestId.isBlank()) {
            requestId = UUID.randomUUID().toString();
        }
        String ma = requestId;

        exchange.getResponse().getHeaders().set(HEADER, ma);
        return chain.filter(exchange.mutate()
                .request(r -> r.headers(h -> h.set(HEADER, ma)))
                .build());
    }

    @Override
    public int getOrder() {
        // Chay som nhat co the de moi filter phia sau (ke ca log cua chinh gateway) deu
        // nhin thay ma nay.
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
