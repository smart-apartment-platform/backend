package vn.edu.srp.gateway.filter;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.util.UriUtils;

import reactor.core.publisher.Mono;
import vn.edu.srp.gateway.dto.ProblemResponse;
import vn.edu.srp.gateway.client.HoiTrongCa;

/**
 * Q5 — bao ve ngoai ca chi xem. Chan request GHI cua nguoi CHI co vai tro SECURITY toi access va
 * cac phan residence cua bao ve (khach, giao hang, upload anh) khi khong co ca dang truc.
 * Khan cap duoc mien (viec cuu nguoi). Chay SAU JwtClaimsRelayFilter de doc X-User-Id/X-Roles
 * da duoc dat lai tu JWT (client khong gia mao duoc).
 */
@Component
public class ShiftGuardFilter implements GlobalFilter, Ordered {

    private static final Set<HttpMethod> DOC = Set.of(HttpMethod.GET, HttpMethod.HEAD, HttpMethod.OPTIONS);
    private static final List<String> PHAM_VI = List.of(
            "/api/v1/access/", "/api/v1/residence/visitors", "/api/v1/residence/parcels");
    private static final String UPLOAD = "/api/v1/residence/files/upload";

    private final HoiTrongCa hoiTrongCa;

    public ShiftGuardFilter(HoiTrongCa hoiTrongCa) {
        this.hoiTrongCa = hoiTrongCa;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        var req = exchange.getRequest();
        String path = chuanHoa(req.getPath().value());
        String userId = req.getHeaders().getFirst("X-User-Id");
        if (DOC.contains(req.getMethod()) || !thuocPhamVi(path) || userId == null
                || !chiLaBaoVe(req.getHeaders().getFirst("X-Roles"))) {
            return chain.filter(exchange);
        }
        // Boc Optional de loi khi HOI (khong phai loi cua request phia sau) moi thanh 503.
        return hoiTrongCa.hoi(userId)
                .map(Optional::of)
                .onErrorResume(e -> Mono.just(Optional.empty()))
                .defaultIfEmpty(Optional.empty())
                .flatMap(kq -> {
                    if (kq.isEmpty()) {
                        return ProblemResponse.write(exchange.getResponse(), HttpStatus.SERVICE_UNAVAILABLE,
                                "khong kiem tra duoc ca truc, thu lai sau");
                    }
                    HoiTrongCa.KetQua k = kq.get();
                    if (k.batBuoc() && !k.dangTrongCa()) {
                        return ProblemResponse.write(exchange.getResponse(), HttpStatus.FORBIDDEN,
                                "ban khong trong ca truc, chi xem duoc");
                    }
                    return chain.filter(exchange);
                });
    }

    /**
     * Dua duong dan tho ve dang route/downstream thay: giai ma %xx, bo ;matrix, gop //, giai . va ..,
     * bo dau / cuoi. Tra null neu giai ma loi (nguoi goi coi nhu thuoc pham vi: fail closed).
     */
    static String chuanHoa(String rawPath) {
        String decoded;
        try {
            decoded = UriUtils.decode(rawPath, StandardCharsets.UTF_8);
        } catch (RuntimeException e) {
            return null;
        }
        Deque<String> stack = new ArrayDeque<>();
        for (String seg : decoded.split("/")) {
            int semi = seg.indexOf(';');
            if (semi >= 0) seg = seg.substring(0, semi);
            if (seg.isEmpty() || seg.equals(".")) continue;
            if (seg.equals("..")) {
                stack.pollLast();
            } else {
                stack.addLast(seg);
            }
        }
        return "/" + String.join("/", stack);
    }

    private static boolean thuocPhamVi(String path) {
        if (path == null) return true;
        return path.equals(UPLOAD) || PHAM_VI.stream().anyMatch(path::startsWith);
    }

    /** Nguoi kiem nhiem ADMIN/MANAGER khong bi khoa. */
    private static boolean chiLaBaoVe(String roles) {
        if (roles == null) return false;
        Set<String> r = Arrays.stream(roles.split(",")).map(String::trim).collect(Collectors.toSet());
        return r.contains("SECURITY") && !r.contains("ADMIN") && !r.contains("MANAGER");
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 2;
    }
}
