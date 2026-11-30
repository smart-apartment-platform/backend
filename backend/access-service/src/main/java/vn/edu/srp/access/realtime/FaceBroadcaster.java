package vn.edu.srp.access.realtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import vn.edu.srp.access.event.FaceDecided;
import vn.edu.srp.access.event.FacePending;

import java.util.Map;
import vn.edu.srp.access.config.RealtimeRedisConfig;

/**
 * Luot cho bao ve chot tu camera RTSP len WebSocket (face.pending, face.decided — contract C5),
 * cung duong Redis ws:broadcast voi DoorBroadcaster. Redis chet chi mat realtime (man hinh
 * van tai GET /security/face/pending): log WARN, khong nem.
 */
@Component
public class FaceBroadcaster {

    private static final Logger log = LoggerFactory.getLogger(FaceBroadcaster.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper json;

    FaceBroadcaster(StringRedisTemplate redis, ObjectMapper json) {
        this.redis = redis;
        this.json = json;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void phat(FacePending e) {
        gui(FacePending.TYPE, e.data(), e.data().pendingId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void phat(FaceDecided e) {
        gui(FaceDecided.TYPE, e, e.pendingId());
    }

    private void gui(String type, Object data, String pendingId) {
        try {
            redis.convertAndSend(RealtimeRedisConfig.KENH,
                    json.writeValueAsString(Map.of("type", type, "data", data)));
        } catch (Exception ex) {
            log.warn("Khong day duoc {} cua luot {} len Redis: {}", type, pendingId, ex.toString());
        }
    }
}
