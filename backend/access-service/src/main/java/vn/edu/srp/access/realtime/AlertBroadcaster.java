package vn.edu.srp.access.realtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import vn.edu.srp.access.event.AlertChanged;

import java.util.Map;
import vn.edu.srp.access.config.RealtimeRedisConfig;

/**
 * Sau khi canh bao COMMIT thi publish len Redis. AFTER_COMMIT: khong bao gio day mot canh bao
 * ma transaction cua no roi rollback. Redis chet chi mat realtime (canh bao van trong DB,
 * FE tai lai khi noi lai) — log WARN, khong nem.
 */
@Component
public class AlertBroadcaster {

    private static final Logger log = LoggerFactory.getLogger(AlertBroadcaster.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper json;

    AlertBroadcaster(StringRedisTemplate redis, ObjectMapper json) {
        this.redis = redis;
        this.json = json;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void phat(AlertChanged e) {
        try {
            redis.convertAndSend(RealtimeRedisConfig.KENH,
                    json.writeValueAsString(Map.of("type", e.type(), "data", e.data())));
        } catch (Exception ex) {
            log.warn("Khong day duoc canh bao {} len Redis: {}", e.data().id(), ex.toString());
        }
    }
}
