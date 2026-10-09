package vn.edu.srp.gateway.filter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

import reactor.core.publisher.Mono;

/**
 * Tran tong cho moi dich vu: vuot han muc thi gateway tu tra 503, request KHONG duoc
 * chuyen toi dich vu phia sau.
 *
 * <p>Dung han muc 1 req/s: token moi chi bu sau 1 giay nen request thu hai gui ngay sau
 * chac chan bi chan, test khong phu thuoc may chay nhanh hay cham.
 */
class ServiceRateLimitGatewayFilterFactoryTest {

    private final ServiceRateLimitGatewayFilterFactory factory = new ServiceRateLimitGatewayFilterFactory();

    private final AtomicInteger forwarded = new AtomicInteger();
    private final GatewayFilterChain chain = exchange -> {
        forwarded.incrementAndGet();
        return Mono.empty();
    };

    private GatewayFilter filterWithLimit(int limit) {
        ServiceRateLimitGatewayFilterFactory.Config config = new ServiceRateLimitGatewayFilterFactory.Config();
        config.setLimit(limit);
        return factory.apply(config);
    }

    private MockServerWebExchange call(GatewayFilter filter) {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/x"));
        filter.filter(exchange, chain).block();
        return exchange;
    }

    @Test
    @DisplayName("trong han muc -> chuyen tiep toi dich vu")
    void withinLimitIsForwarded() {
        MockServerWebExchange exchange = call(filterWithLimit(1));

        assertThat(forwarded).hasValue(1);
        assertThat(exchange.getResponse().getStatusCode()).isNull();
    }

    @Test
    @DisplayName("vuot han muc -> 503 RFC 7807 kem Retry-After, khong cham toi dich vu")
    void overLimitIsRejected() {
        GatewayFilter filter = filterWithLimit(1);
        call(filter);

        MockServerWebExchange rejected = call(filter);

        assertThat(forwarded).hasValue(1);
        assertThat(rejected.getResponse().getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(rejected.getResponse().getHeaders().getFirst("Retry-After")).isEqualTo("1");
        assertThat(rejected.getResponse().getBodyAsString().block())
                .contains("\"status\":503", "dich vu dang qua tai");
    }

    @Test
    @DisplayName("moi dich vu mot tran rieng -> residence qua tai khong chan identity")
    void eachServiceHasItsOwnBucket() {
        // Default filter duoc apply() mot lan cho MOI route, nen moi route mot bo dem.
        GatewayFilter residence = filterWithLimit(1);
        GatewayFilter identity = filterWithLimit(1);
        call(residence);
        call(residence);

        MockServerWebExchange other = call(identity);

        assertThat(other.getResponse().getStatusCode()).isNull();
        assertThat(forwarded).hasValue(2);
    }
}
