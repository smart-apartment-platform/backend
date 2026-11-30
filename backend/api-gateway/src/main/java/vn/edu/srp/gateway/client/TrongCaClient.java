package vn.edu.srp.gateway.client;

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
 * Lan hoi LOI cung duoc nho 5 giay moi nguoi: access-service cham/chet thi khong de moi
 * request ghi cho het timeout, bo loc van tra 503 ngay.
 */
@Component
public class TrongCaClient implements HoiTrongCa {

    private static final Duration TTL = Duration.ofSeconds(30);
    private static final Duration TTL_LOI = Duration.ofSeconds(5);
    private static final Duration TIMEOUT = Duration.ofSeconds(2);

    private record Muc(Instant hetHan, KetQua ketQua) { }

    private final WebClient web;
    private final Map<String, Muc> cache = new ConcurrentHashMap<>();
    private final Map<String, Instant> loi = new ConcurrentHashMap<>();

    public TrongCaClient(WebClient.Builder builder,
                         @Value("${patrol.access-uri:http://localhost:8083}") String accessUri) {
        this.web = builder.baseUrl(accessUri).build();
    }

    @Override
    public Mono<KetQua> hoi(String userId) {
        Instant hetHanLoi = loi.get(userId);
        if (hetHanLoi != null) {
            if (hetHanLoi.isAfter(Instant.now())) {
                return Mono.error(new IllegalStateException("access-service vua loi, thu lai sau"));
            }
            loi.remove(userId, hetHanLoi);
        }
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
                .doOnNext(k -> cache.put(userId, new Muc(Instant.now().plus(TTL), k)))
                .doOnError(e -> loi.put(userId, Instant.now().plus(TTL_LOI)));
    }
}
