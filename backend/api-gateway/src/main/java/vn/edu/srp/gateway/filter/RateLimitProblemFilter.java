package vn.edu.srp.gateway.filter;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.http.server.reactive.ServerHttpResponseDecorator;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import reactor.core.publisher.Mono;
import vn.edu.srp.gateway.ProblemResponse;

/**
 * Bo sung body va header {@code Retry-After} cho phan hoi 429.
 *
 * <p>Vi sao phai co filter nay: {@code RequestRateLimiter} cua Spring Cloud Gateway khi
 * tu choi chi dat status roi goi {@code setComplete()} — client nhan ve 429 voi body RONG,
 * khong biet bi chan vi ly do gi va bao lau nua thi thu lai duoc.
 *
 * <p>Cach lam: boc {@link ServerHttpResponse} bang decorator TRUOC khi rate limiter chay,
 * roi chan dung loi goi {@code setComplete()} do. Filter dat o do uu tien cao nhat nen
 * decorator co mat truoc moi filter cua route.
 */
@Component
public class RateLimitProblemFilter implements GlobalFilter, Ordered {

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpResponse decorated = new ServerHttpResponseDecorator(exchange.getResponse()) {
            @Override
            public Mono<Void> setComplete() {
                if (isTooManyRequests(getDelegate().getStatusCode()) && !getDelegate().isCommitted()) {
                    // Bao khach quay lai sau 1 giay. Token bucket bu lien tuc nen 1 giay
                    // luon du de co it nhat mot token moi (replenishRate >= 1/s).
                    getDelegate().getHeaders().set("Retry-After", "1");
                    return ProblemResponse.write(getDelegate(), HttpStatus.TOO_MANY_REQUESTS,
                            "vuot han muc truy cap, thu lai sau it giay");
                }
                return super.setComplete();
            }
        };

        return chain.filter(exchange.mutate().response(decorated).build());
    }

    private static boolean isTooManyRequests(HttpStatusCode status) {
        return status != null && status.value() == HttpStatus.TOO_MANY_REQUESTS.value();
    }

    @Override
    public int getOrder() {
        // +1: RequestIdFilter phai chay truoc de moi log ke ca log cua 429 deu co ma request.
        return Ordered.HIGHEST_PRECEDENCE + 1;
    }
}
