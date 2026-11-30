package vn.edu.srp.gateway.dto;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;

import reactor.core.publisher.Mono;

/**
 * Sinh body loi theo RFC 7807 cho cac phan hoi do chinh Gateway tao ra (401, 429).
 *
 * <p>Truoc day Gateway tra 401/429 voi body RONG: client chi thay con so, khong biet
 * token het han hay da bi thu hoi, cung khong biet bao lau nua thu lai duoc. Dinh dang
 * o day giu giong {@code ProblemDetail} ma cac dich vu phia sau tra ve, de frontend va
 * ai-service chi phai xu ly mot dang loi duy nhat cho ca he thong.
 *
 * <p>Khong dung Jackson: chuoi JSON ngan nay ghep tay de duong di loi cua tang bao ve
 * khong phu thuoc them thanh phan nao co the hong.
 */
public final class ProblemResponse {

    /** URI dinh danh loai loi. Khong can tro toi trang that; chi can on dinh va duy nhat. */
    private static final String TYPE_BASE = "https://smart-apartment-platform/errors/";

    private ProblemResponse() {
    }

    public static Mono<Void> write(ServerHttpResponse response, HttpStatus status, String detail) {
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);

        String slug = status.name().toLowerCase(Locale.ROOT).replace('_', '-');
        String body = """
                {"type":"%s%s","title":"%s","status":%d,"detail":"%s"}"""
                .formatted(TYPE_BASE, slug, status.getReasonPhrase(), status.value(), detail);

        DataBuffer buffer = response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(buffer));
    }
}
