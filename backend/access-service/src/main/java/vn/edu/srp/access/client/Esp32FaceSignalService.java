package vn.edu.srp.access.client;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import vn.edu.srp.access.event.AlertChanged;
import vn.edu.srp.access.repository.DoorDeviceRepository;
import vn.edu.srp.access.service.FaceScanService;
import vn.edu.srp.access.entity.Gate;
import vn.edu.srp.access.repository.GateRepository;

/**
 * Gửi tín hiệu cảnh báo tới ESP32 khi hệ thống nhận ra khuôn mặt lạ.
 *
 * <p>Luồng mở cửa hiện tại vẫn giữ nguyên ở FaceScanService. Lớp bổ sung này
 * chỉ nghe sự kiện cảnh báo {@code NGUOI_LA} và gọi endpoint {@code /wrong}
 * để ESP32 bật còi, hiển thị LCD rồi tự trở về trạng thái chờ.
 */
@Service
class Esp32FaceSignalService {

    private static final Logger log = LoggerFactory.getLogger(Esp32FaceSignalService.class);
    /** Canh bao lam coi keu: nguoi la va anh gia (co y gia mao) — ca hai muc CAO. */
    private static final java.util.Set<String> CANH_BAO_KEU_COI = java.util.Set.of("NGUOI_LA", "ANH_GIA");

    /** Coi keu bao lau moi lan bao nguoi la (ma nap cu cung keu 3 giay). */
    static final Duration THOI_GIAN_BAO_DONG = Duration.ofSeconds(3);

    private final RestClient client;
    private final String esp32Url;
    private final GateRepository gates;
    private final DoorDeviceRepository doors;
    private final DoorActuator actuator;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "esp32-face-alarm");
        t.setDaemon(true);
        return t;
    });

    Esp32FaceSignalService(@Value("${door.esp32-url:}") String esp32Url, GateRepository gates,
                           DoorDeviceRepository doors, DoorActuator actuator) {
        this.esp32Url = esp32Url == null ? "" : esp32Url.trim();
        this.gates = gates;
        this.doors = doors;
        this.actuator = actuator;

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        // 3s: ESP32 dang ngu WiFi mat ~1.1s moi bat tay xong — cung ly do voi FaceScanService.
        requestFactory.setConnectTimeout(3000);
        requestFactory.setReadTimeout(3000);
        this.client = RestClient.builder().requestFactory(requestFactory).build();
    }

    @EventListener
    void khiPhatHienNguoiLa(AlertChanged event) {
        if (!AlertChanged.MOI.equals(event.type())
                || event.data() == null
                || !CANH_BAO_KEU_COI.contains(event.data().loai())) {
            return;
        }

        // Cua (firmware MQTT) gan voi cong co nguoi la: coi + LCD qua srp/door/{id}/alarm.
        String cong = event.data().cong();
        if (cong != null) {
            executor.execute(() -> {
                try {
                    gates.findByMa(cong)
                            .map(Gate::getDoorId)
                            .flatMap(doors::findById)
                            .ifPresent(cua -> actuator.alarm(cua, THOI_GIAN_BAO_DONG));
                } catch (RuntimeException e) {
                    // Coi khong keu duoc khong duoc lam hong luong ghi canh bao.
                    log.warn("Khong gui duoc bao dong nguoi la toi cua cong {}: {}", cong, e.getMessage());
                }
            });
        }

        // ESP32 chay ma nap cu (HTTP /wrong), chi khi cau hinh ESP32_DOOR_URL.
        String baseUrl = esp32Url.replaceAll("/+$", "");
        if (baseUrl.isBlank()) {
            return;
        }

        executor.execute(() -> {
            try {
                String response = client.get()
                        .uri(baseUrl + "/wrong")
                        .retrieve()
                        .body(String.class);
                log.info("Da gui canh bao khuon mat la toi ESP32 ({})", response);
            } catch (RestClientException e) {
                // ESP32 mat ket noi khong duoc lam hong luong ghi canh bao cua backend.
                log.warn("Khong the gui canh bao khuon mat la toi ESP32: {}", e.getMessage());
            }
        });
    }

    @PreDestroy
    void dungExecutor() {
        executor.shutdownNow();
    }
}
