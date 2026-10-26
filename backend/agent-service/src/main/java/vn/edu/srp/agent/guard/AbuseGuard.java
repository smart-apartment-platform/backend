package vn.edu.srp.agent.guard;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import vn.edu.srp.agent.config.AgentProperties;
import vn.edu.srp.agent.web.AgentException;

/** Chong lam dung lop 1 (do dai, dem luot) va lop 3 (phan loai chu de bang LLM re). */
@Component
public class AbuseGuard {

    public static final String TU_CHOI = "Mình là trợ lý của chung cư SmartRes nên chỉ hỗ trợ các việc trong tòa nhà như phí, khách, yêu cầu, nội quy… Bạn cần giúp gì về những việc này không?";

    /**
     * Tach rieng de test thay bang ham gia, khong goi LLM that. Ban that nam o config.AiBeans.
     * {@code lastAssistant} = cau tro ly vua noi (co the null): tra loi ngan cho cau hoi lai van trong pham vi.
     */
    @FunctionalInterface
    public interface ClassifierCall { String call(String lastAssistant, String message); }

    private static final Logger log = LoggerFactory.getLogger(AbuseGuard.class);
    private final StringRedisTemplate redis;
    private final AgentProperties props;
    private final ClassifierCall classifier;
    private final ObjectMapper json = new ObjectMapper();

    public AbuseGuard(StringRedisTemplate redis, AgentProperties props, ClassifierCall classifier) {
        this.redis = redis;
        this.props = props;
        this.classifier = classifier;
    }

    public void checkLength(String msg) {
        if (msg == null || msg.isBlank()) throw new AgentException(HttpStatus.BAD_REQUEST, "Tin nhắn trống.");
        if (msg.length() > props.maxMessageChars()) {
            throw new AgentException(HttpStatus.BAD_REQUEST, "Tin nhắn quá dài (tối đa " + props.maxMessageChars() + " ký tự).");
        }
    }

    public void checkRate(UUID userId) {
        long window = System.currentTimeMillis() / 300_000;
        if (dem("agent:rate:" + userId + ":5m:" + window, Duration.ofMinutes(5)) > props.ratePer5Min()) {
            long conLai = 300 - (System.currentTimeMillis() / 1000 % 300);
            throw new AgentException(HttpStatus.TOO_MANY_REQUESTS, "Bạn hỏi nhanh quá, thử lại sau ít phút.",
                    Map.of("Retry-After", String.valueOf(conLai)));
        }
        ZoneId vn = ZoneId.of("Asia/Ho_Chi_Minh");
        String ngay = LocalDate.now(vn).toString();
        if (dem("agent:rate:" + userId + ":day:" + ngay, Duration.ofDays(1)) > props.ratePerDay()) {
            long conLai = Math.max(1, Duration.between(ZonedDateTime.now(vn), LocalDate.now(vn).plusDays(1).atStartOfDay(vn)).toSeconds());
            throw new AgentException(HttpStatus.TOO_MANY_REQUESTS, "Bạn đã dùng hết lượt hỏi hôm nay.",
                    Map.of("Retry-After", String.valueOf(conLai)));
        }
    }

    public Classification classify(String lastAssistant, String msg) {
        try {
            String raw = classifier.call(lastAssistant, msg);
            String jsonPart = raw.substring(raw.indexOf('{'), raw.lastIndexOf('}') + 1);
            JsonNode n = json.readTree(jsonPart);
            boolean in = n.path("trongPhamVi").asBoolean(true);
            String cat = n.path("loai").isNull() || n.path("loai").isMissingNode() ? null : n.path("loai").asText();
            return new Classification(in, in ? null : cat);
        } catch (Exception e) {
            log.warn("Phan loai chu de loi, cho qua: {}", e.toString());
            return new Classification(true, null);
        }
    }

    private long dem(String key, Duration ttl) {
        Long n = redis.opsForValue().increment(key);
        if (n != null && n == 1L) redis.expire(key, ttl);
        return n == null ? 0 : n;
    }
}
