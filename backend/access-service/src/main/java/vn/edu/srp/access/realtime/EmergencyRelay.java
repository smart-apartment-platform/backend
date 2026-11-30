package vn.edu.srp.access.realtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import vn.edu.srp.common.event.Topics;
import vn.edu.srp.access.config.RealtimeRedisConfig;

/**
 * SOS cua cu dan (residence-service, topic emergency.events) len WebSocket cua bao ve/QL, cung
 * duong Redis ws:broadcast voi canh bao. Khung {type, data}: type la eventType nguyen ban
 * (emergency.raised / acknowledged / resolved / cancelled), data la summary kem {@code id}.
 * Redis chet hay message hong chi mat realtime (ca SOS van trong DB) — log WARN, khong nem.
 */
@Component
class EmergencyRelay {

    private static final Logger log = LoggerFactory.getLogger(EmergencyRelay.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper json;

    EmergencyRelay(StringRedisTemplate redis, ObjectMapper json) {
        this.redis = redis;
        this.json = json;
    }

    @KafkaListener(topics = Topics.EMERGENCY_EVENTS, groupId = "access-service")
    void onMessage(String message) {
        try {
            JsonNode root = json.readTree(message);
            String type = root.path("eventType").asText("");
            if (!type.startsWith("emergency.")) return;
            ObjectNode data = root.path("data").isObject()
                    ? ((ObjectNode) root.path("data")).deepCopy() : json.createObjectNode();
            data.put("id", root.path("aggregateId").asText(null));
            ObjectNode tin = json.createObjectNode();
            tin.put("type", type);
            tin.set("data", data);
            redis.convertAndSend(RealtimeRedisConfig.KENH, json.writeValueAsString(tin));
        } catch (Exception e) {
            log.warn("Khong day duoc SOS len WebSocket: {}", e.toString());
        }
    }
}
