package vn.edu.srp.access.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import vn.edu.srp.access.util.RtspUrls;
import vn.edu.srp.access.entity.SecurityCamera;
import vn.edu.srp.access.repository.SecurityCameraRepository;

/**
 * Dang ky camera an ninh co URL RTSP vao go2rtc de giao dien xem truc tiep
 * (/go2rtc/api/stream.mp4?src=<cameraId>). Camera quet mat o cong do ai-service dang ky (C7);
 * camera an ninh khong qua nhan dien nen access-service tu dang ky.
 *
 * Dong bo dinh ky thay vi goi ngay khi luu: go2rtc khoi dong lai la mat luong, vong sau dang ky lai.
 */
@Component
class CameraAnNinhGo2rtc {
    private static final Logger log = LoggerFactory.getLogger(CameraAnNinhGo2rtc.class);

    private final SecurityCameraRepository cameras;
    private final RestClient client;
    /** cameraId -> URL da dang ky thanh cong. */
    private final Map<String, String> daDangKy = new HashMap<>();
    private boolean dangLoi;

    CameraAnNinhGo2rtc(SecurityCameraRepository cameras, @Value("${go2rtc.url:http://localhost:1984}") String go2rtcUrl) {
        this.cameras = cameras;
        this.client = RestClient.builder().baseUrl(go2rtcUrl).build();
    }

    @Scheduled(initialDelay = 3000, fixedDelay = 5000)
    void dongBo() {
        Map<String, String> moi = new HashMap<>();
        for (SecurityCamera c : cameras.findAll()) {
            if (c.getRtspUrl() != null) moi.put(c.getId().toString(), RtspUrls.maHoaTaiKhoan(c.getRtspUrl()));
        }
        try {
            for (String id : daDangKy.keySet().stream().filter(id -> !moi.containsKey(id)).toList()) {
                client.delete().uri(u -> u.path("/api/streams").queryParam("src", id).build()).retrieve().toBodilessEntity();
                daDangKy.remove(id);
            }
            for (Map.Entry<String, String> e : moi.entrySet()) {
                if (Objects.equals(daDangKy.get(e.getKey()), e.getValue())) continue;
                // {src} de RestClient tu ma hoa ky tu trong URL (%, &, ?) khi ghep vao query.
                client.put().uri(u -> u.path("/api/streams").queryParam("name", e.getKey())
                        .queryParam("src", "{src}").build(e.getValue())).retrieve().toBodilessEntity();
                daDangKy.put(e.getKey(), e.getValue());
            }
            if (dangLoi) log.info("Da ket noi lai go2rtc, dang ky {} camera an ninh", daDangKy.size());
            dangLoi = false;
        } catch (RestClientException e) {
            // Moi 5 giay thu lai; chi ghi log lan dau de khong ngap log khi chua bat go2rtc.
            if (!dangLoi) log.warn("Khong dang ky duoc camera an ninh vao go2rtc: {}", e.getMessage());
            dangLoi = true;
        }
    }
}
