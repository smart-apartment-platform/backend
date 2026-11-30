package vn.edu.srp.gateway.filter;

import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.factory.AbstractGatewayFilterFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import vn.edu.srp.gateway.dto.ProblemResponse;

/**
 * Tran tong cho MOI dich vu: tong so request toi mot dich vu (cong ca moi nguoi dung)
 * khong vuot {@code limit} req/s. Vuot thi gateway tu tra 503, request khong toi dich vu.
 *
 * <p>Khac {@code RequestRateLimiter}: cai do chan TUNG client (user/IP), con day bao ve
 * DICH VU — nhieu client deu trong han muc rieng nhung cong lai van du lam sap dich vu.
 * Dat SAU RequestRateLimiter trong default-filters de client spam bi chan o han muc rieng
 * truoc, khong an mat phan tran chung cua nguoi khac.
 *
 * <p>Bo dem nam trong bo nho, khong qua Redis: day la lop chong qua tai nen khong duoc phu
 * thuoc vao Redis (RedisRateLimiter cho qua het khi Redis loi). Danh doi: chay N instance
 * gateway thi tran thuc te la N x limit.
 *
 * <p>Default filter duoc {@link #apply} mot lan cho moi route, nen moi dich vu mot bo dem.
 */
@Component
public class ServiceRateLimitGatewayFilterFactory
        extends AbstractGatewayFilterFactory<ServiceRateLimitGatewayFilterFactory.Config> {

    public ServiceRateLimitGatewayFilterFactory() {
        super(Config.class);
    }

    @Override
    public GatewayFilter apply(Config config) {
        TokenBucket bucket = new TokenBucket(config.getLimit());
        return (exchange, chain) -> {
            if (bucket.tryAcquire()) {
                return chain.filter(exchange);
            }
            exchange.getResponse().getHeaders().set("Retry-After", "1");
            return ProblemResponse.write(exchange.getResponse(), HttpStatus.SERVICE_UNAVAILABLE,
                    "dich vu dang qua tai, thu lai sau it giay");
        };
    }

    public static class Config {
        private int limit = 100;

        public int getLimit() {
            return limit;
        }

        public void setLimit(int limit) {
            this.limit = limit;
        }
    }

    /** Token bucket: chua toi da {@code limit} token, bu {@code limit} token moi giay. */
    static final class TokenBucket {
        private final double capacity;
        private final double tokensPerNano;
        private double tokens;
        private long lastRefill = System.nanoTime();

        TokenBucket(int limit) {
            this.capacity = limit;
            this.tokensPerNano = limit / 1_000_000_000.0;
            this.tokens = limit;
        }

        synchronized boolean tryAcquire() {
            long now = System.nanoTime();
            tokens = Math.min(capacity, tokens + (now - lastRefill) * tokensPerNano);
            lastRefill = now;
            if (tokens < 1) {
                return false;
            }
            tokens -= 1;
            return true;
        }
    }
}
