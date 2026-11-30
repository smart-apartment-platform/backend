package vn.edu.srp.access.realtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import vn.edu.srp.access.event.DoorChanged;

import java.util.Map;
import vn.edu.srp.access.config.RealtimeRedisConfig;

/**
 * Trang thai cua len WebSocket (type door.state), cung duong Redis ws:broadcast voi canh bao.
 * Trang thai cua the hien tu thiet bi gui ve, khong phai tu response HTTP mo cua — xem spec
 * 2026-10-18 muc 9. Redis chet chi mat realtime: log WARN, khong nem.
 */
@Component
public class DoorBroadcaster {

    private static final Logger log = LoggerFactory.getLogger(DoorBroadcaster.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper json;

    DoorBroadcaster(StringRedisTemplate redis, ObjectMapper json) {
        this.redis = redis;
        this.json = json;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void phat(DoorChanged e) {
        try {
            redis.convertAndSend(RealtimeRedisConfig.KENH,
                    json.writeValueAsString(Map.of("type", DoorChanged.TYPE, "data", e.data())));
        } catch (Exception ex) {
            log.warn("Khong day duoc trang thai cua {} len Redis: {}", e.data().deviceId(), ex.toString());
        }
    }
}
