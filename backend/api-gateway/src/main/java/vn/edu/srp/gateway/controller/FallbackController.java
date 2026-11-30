package vn.edu.srp.gateway.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;

import reactor.core.publisher.Mono;
import vn.edu.srp.gateway.dto.ProblemResponse;

/**
 * Diem tra ve khi circuit breaker ngat mach hoac dich vu phia sau qua thoi gian cho.
 *
 * <p>Tra 503 theo RFC 7807 nhu moi loi khac de client chi phai xu ly mot dinh dang. 503
 * (chu khong phai 500) noi dung ban chat: dich vu tam thoi khong san sang, thu lai sau.
 */
@RestController
public class FallbackController {

    @RequestMapping("/fallback")
    Mono<Void> fallback(ServerWebExchange exchange) {
        ServerHttpResponse response = exchange.getResponse();
        return ProblemResponse.write(response, HttpStatus.SERVICE_UNAVAILABLE,
                "dich vu tam thoi khong phan hoi, vui long thu lai sau");
    }
}
