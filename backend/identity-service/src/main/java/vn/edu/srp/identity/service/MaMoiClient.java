package vn.edu.srp.identity.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.LocalDate;
import vn.edu.srp.identity.exception.ApiException;

/**
 * Hoi residence-service ma moi + ngay sinh co dung khong TRUOC khi luu tai khoan. Truoc day
 * tai khoan luu xong moi doi chieu (qua Kafka), sai thi chi ghi DLQ: nguoi dang ky tuong
 * thanh cong nhung vao chi thay man hinh trong, va khong dang ky lai duoc cung username.
 */
@Component
public class MaMoiClient {

    record KiemTraResponse(boolean hopLe, String lyDo) { }

    private final RestClient residence;

    MaMoiClient(@Value("${services.residence-uri:http://localhost:8082}") String residenceUri,
                @Value("${services.residence-timeout-ms:3000}") int timeoutMs) {
        // Co timeout: residence treo khong duoc giu request dang ky vo thoi han.
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(timeoutMs);
        rf.setReadTimeout(timeoutMs);
        this.residence = RestClient.builder().baseUrl(residenceUri).requestFactory(rf).build();
    }

    /** Nem 400 kem ly do neu ma khong hop le; 503 neu khong hoi duoc residence. */
    public void kiemTra(String code, LocalDate ngaySinh) {
        KiemTraResponse kq;
        try {
            kq = residence.post().uri("/resident/internal/invites/kiem-tra")
                    .body(java.util.Map.of("code", code, "ngaySinh", ngaySinh.toString()))
                    .retrieve().body(KiemTraResponse.class);
        } catch (RestClientException e) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "chua kiem tra duoc ma moi, vui long thu lai sau");
        }
        if (kq == null) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "chua kiem tra duoc ma moi, vui long thu lai sau");
        }
        if (!kq.hopLe()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, kq.lyDo());
        }
    }
}
