package vn.edu.srp.gateway.filter;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import reactor.core.publisher.Mono;

/**
 * Goi thang access-service (khong qua gateway) GET /internal/patrol/trong-ca/{userId}.
 * Cache 30 giay moi nguoi: moi thao tac ghi cua bao ve khong phai cho them mot luot goi.
 */
@Component
public class TrongCaClient implements HoiTrongCa {

    private static final Duration TTL = Duration.ofSeconds(30);
    private static final Duration TIMEOUT = Duration.ofSeconds(2);

    private record Muc(Instant hetHan, KetQua ketQua) { }

    private final WebClient web;
    private final Map<String, Muc> cache = new ConcurrentHashMap<>();

    public TrongCaClient(WebClient.Builder builder,
                         @Value("${patrol.access-uri:http://localhost:8083}") String accessUri) {
        this.web = builder.baseUrl(accessUri).build();
    }

    @Override
    public Mono<KetQua> hoi(String userId) {
        Muc m = cache.get(userId);
        if (m != null && m.hetHan().isAfter(Instant.now())) {
            return Mono.just(m.ketQua());
        }
        if (m != null) {
            cache.remove(userId, m);
        }
        return web.get().uri("/internal/patrol/trong-ca/{id}", userId)
                .retrieve()
                .bodyToMono(KetQua.class)
                .timeout(TIMEOUT)
                .doOnNext(k -> cache.put(userId, new Muc(Instant.now().plus(TTL), k)));
    }
}
