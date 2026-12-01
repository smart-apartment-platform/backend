package vn.edu.srp.residence.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import vn.edu.srp.residence.exception.ApiException;

/**
 * Goi identity-service (truc tiep, khong qua gateway) tao tai khoan RESIDENT cho mot ho so cu
 * dan ban quan ly da lap. Loi 400/409 cua identity (trung username, mat khau yeu...) tra nguyen
 * cho ban quan ly; khong goi duoc identity -> 503.
 */
@Component
public class IdentityClient {

    public record TaiKhoan(UUID userId, String username) { }

    private final RestClient identity;

    IdentityClient(@Value("${services.identity-uri:http://localhost:8081}") String identityUri,
                   @Value("${services.identity-timeout-ms:3000}") int timeoutMs) {
        // Co timeout: identity treo khong duoc giu transaction (dang khoa hang ho so) vo thoi han.
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(timeoutMs);
        rf.setReadTimeout(timeoutMs);
        this.identity = RestClient.builder().baseUrl(identityUri).requestFactory(rf).build();
    }

    public TaiKhoan taoTaiKhoanCuDan(String username, String password, String fullName, String email) {
        Map<String, Object> body = new HashMap<>();
        body.put("username", username);
        body.put("password", password);
        body.put("fullName", fullName);
        body.put("email", email);
        TaiKhoan kq;
        try {
            kq = identity.post().uri("/internal/users/resident").body(body).retrieve().body(TaiKhoan.class);
        } catch (RestClientResponseException e) {
            HttpStatus st = HttpStatus.resolve(e.getStatusCode().value());
            if (st == HttpStatus.BAD_REQUEST || st == HttpStatus.CONFLICT) {
                throw new ApiException(st, chiTiet(e));
            }
            throw khongTaoDuoc();
        } catch (RestClientException e) {
            throw khongTaoDuoc();
        }
        if (kq == null || kq.userId() == null) throw khongTaoDuoc();
        return kq;
    }

    /** ProblemDetail cua identity: lay detail; loi rang buoc theo truong thi noi luon truong nao sai. */
    @SuppressWarnings("unchecked")
    private static String chiTiet(RestClientResponseException e) {
        try {
            Map<String, Object> pd = e.getResponseBodyAs(Map.class);
            if (pd != null && pd.get("errors") instanceof Map<?, ?> loi && !loi.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                loi.forEach((k, v) -> sb.append(sb.isEmpty() ? "" : "; ").append(k).append(": ").append(v));
                return sb.toString();
            }
            if (pd != null && pd.get("detail") instanceof String d && !d.isBlank()) return d;
        } catch (RuntimeException ignored) {
            // body khong phai JSON -> dung cau chung
        }
        return "thong tin tai khoan khong hop le";
    }

    private static ApiException khongTaoDuoc() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "chua tao duoc tai khoan, vui long thu lai sau");
    }
}
