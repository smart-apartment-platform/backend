package vn.edu.srp.agent.action;

import java.time.Duration;
import java.util.Optional;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import vn.edu.srp.agent.config.AgentProperties;

@Component
public class PendingActionStore {

    private static final String KEY = "agent:action:";
    private static final String CONV = "agent:conv-action:";

    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final Duration ttl;

    public PendingActionStore(StringRedisTemplate redis, ObjectMapper json, AgentProperties props) {
        this.redis = redis;
        this.json = json;
        this.ttl = Duration.ofMinutes(props.pendingTtlMinutes());
    }

    /** Luu the moi; the cu cua cung hoi thoai bi huy (nguoi dung nhan sua thi agent soan the moi). */
    public ActionCard save(PendingAction a) {
        try {
            String cu = redis.opsForValue().getAndSet(CONV + a.conversationId(), a.id());
            if (cu != null) redis.delete(KEY + cu);
            redis.expire(CONV + a.conversationId(), ttl);
            redis.opsForValue().set(KEY + a.id(), json.writeValueAsString(a), ttl);
            return new ActionCard(a.id(), a.tieuDe(), a.dongMoTa(), a.createdAt().plus(ttl));
        } catch (Exception e) {
            throw new IllegalStateException("Khong luu duoc thao tac cho", e);
        }
    }

    /** Doc va XOA trong mot buoc — the chi dung duoc mot lan. */
    public Optional<PendingAction> take(String id) {
        String raw = redis.opsForValue().getAndDelete(KEY + id);
        if (raw == null) return Optional.empty();
        try {
            return Optional.of(json.readValue(raw, PendingAction.class));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    public Optional<PendingAction> peek(String id) {
        String raw = redis.opsForValue().get(KEY + id);
        if (raw == null) return Optional.empty();
        try {
            return Optional.of(json.readValue(raw, PendingAction.class));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    public boolean delete(String id) {
        return Boolean.TRUE.equals(redis.delete(KEY + id));
    }
}
