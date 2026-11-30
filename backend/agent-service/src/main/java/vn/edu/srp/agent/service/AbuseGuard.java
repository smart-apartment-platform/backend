package vn.edu.srp.agent.service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import vn.edu.srp.agent.config.AgentProperties;
import vn.edu.srp.agent.config.QuotaProperties.Quota;
import vn.edu.srp.agent.exception.AgentException;
import vn.edu.srp.agent.config.AiBeans;
import vn.edu.srp.agent.dto.Classification;
import vn.edu.srp.agent.config.QuotaProperties;
import vn.edu.srp.agent.dto.QuotaUsage;

/** Chong lam dung lop 1 (do dai, dem luot) va lop 3 (phan loai chu de bang LLM re). */
@Component
public class AbuseGuard {

    public static final String TU_CHOI = "Mình là trợ lý của chung cư SmartRes nên chỉ hỗ trợ các việc trong tòa nhà như phí, khách, yêu cầu, nội quy… Bạn cần giúp gì về những việc này không?";

    /**
     * Tach rieng de test thay bang ham gia, khong goi LLM that. Ban that nam o config.AiBeans.
     * {@code lastAssistant} = cau tro ly vua noi (co the null): tra loi ngan cho cau hoi lai van trong pham vi.
     */
    @FunctionalInterface
    public interface ClassifierCall { ChatResponse call(String lastAssistant, String message); }

    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    static final String HET_TOKEN = "Bạn đã dùng hết hạn mức trợ lý AI hôm nay.";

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

    public void checkRate(UUID userId, Quota q) {
        String key5 = "agent:rate:" + userId + ":5m:" + (System.currentTimeMillis() / 300_000);
        if (dem(key5, Duration.ofMinutes(5)) > q.per5Min()) {
            redis.opsForValue().decrement(key5); // luot bi chan khong duoc tinh vao han muc
            long conLai = 300 - (System.currentTimeMillis() / 1000 % 300);
            throw new AgentException(HttpStatus.TOO_MANY_REQUESTS, "Bạn hỏi nhanh quá, thử lại sau ít phút.",
                    Map.of("Retry-After", String.valueOf(conLai)));
        }
        if (dem(dayKey(userId), Duration.ofDays(1)) > q.perDay()) {
            redis.opsForValue().decrement(dayKey(userId));
            redis.opsForValue().decrement(key5);
            throw new AgentException(HttpStatus.TOO_MANY_REQUESTS, "Bạn đã dùng hết lượt hỏi hôm nay.",
                    Map.of("Retry-After", String.valueOf(giayToiNuaDem())));
        }
    }

    /** Kiem TRUOC luot (khong tang dem): token da dung hom nay ≥ han muc → 429 toi 00:00 gio Viet Nam. */
    public void checkTokens(UUID userId, Quota q) {
        if (so(tokenKey(userId)) >= q.tokensPerDay()) {
            throw new AgentException(HttpStatus.TOO_MANY_REQUESTS, HET_TOKEN,
                    Map.of("Retry-After", String.valueOf(giayToiNuaDem())));
        }
    }

    /** Cong token SAU luot; khoa theo ngay Viet Nam, TTL 2 ngay. */
    public void addTokens(UUID userId, long tokens) {
        if (tokens <= 0) return;
        String key = tokenKey(userId);
        redis.opsForValue().increment(key, tokens);
        redis.expire(key, Duration.ofDays(2));
    }

    public QuotaUsage usage(UUID userId, Quota q) {
        return new QuotaUsage(so(dayKey(userId)), q.perDay(), so(tokenKey(userId)), q.tokensPerDay());
    }

    public static String today() { return LocalDate.now(VN).toString(); }

    private static String dayKey(UUID userId) { return "agent:rate:" + userId + ":day:" + today(); }

    private static String tokenKey(UUID userId) { return "agent:tokens:" + userId + ":" + today(); }

    private static long giayToiNuaDem() {
        return Math.max(1, Duration.between(ZonedDateTime.now(VN), LocalDate.now(VN).plusDays(1).atStartOfDay(VN)).toSeconds());
    }

    private long so(String key) {
        String v = redis.opsForValue().get(key);
        try {
            return v == null ? 0 : Long.parseLong(v);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** prompt + completion cua mot phan hoi LLM; 0 neu nha cung cap khong tra usage. */
    public static long tokens(ChatResponse r) {
        if (r == null || r.getMetadata() == null || r.getMetadata().getUsage() == null) return 0;
        var u = r.getMetadata().getUsage();
        return (u.getPromptTokens() == null ? 0 : u.getPromptTokens()) + (u.getCompletionTokens() == null ? 0 : u.getCompletionTokens());
    }

    public Classification classify(String lastAssistant, String msg) {
        long tokens = 0;
        try {
            ChatResponse resp = classifier.call(lastAssistant, msg);
            tokens = tokens(resp);
            String raw = resp.getResult().getOutput().getText();
            String jsonPart = raw.substring(raw.indexOf('{'), raw.lastIndexOf('}') + 1);
            JsonNode n = json.readTree(jsonPart);
            boolean in = n.path("trongPhamVi").asBoolean(true);
            String cat = n.path("loai").isNull() || n.path("loai").isMissingNode() ? null : n.path("loai").asText();
            List<String> nhom = new ArrayList<>();
            n.path("nhom").forEach(x -> { if (x.isTextual()) nhom.add(x.asText()); });
            return new Classification(in, in ? null : cat, tokens, List.copyOf(nhom));
        } catch (Exception e) {
            log.warn("Phan loai chu de loi, cho qua: {}", e.toString());
            return new Classification(true, null, tokens);
        }
    }

    private long dem(String key, Duration ttl) {
        Long n = redis.opsForValue().increment(key);
        if (n != null && n == 1L) redis.expire(key, ttl);
        return n == null ? 0 : n;
    }
}
