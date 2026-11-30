package vn.edu.srp.agent.repository;

import java.time.Duration;
import java.util.Optional;
import java.util.Set;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import vn.edu.srp.agent.config.AgentProperties;
import vn.edu.srp.agent.dto.ActionCard;
import vn.edu.srp.agent.entity.PendingAction;

@Component
public class PendingActionStore {

    private static final String KEY = "agent:action:";
    /** Sorted set the cua hoi thoai: member = id the, score = thoi diem bat dau luot soan the. */
    private static final String CONV_CARDS = "agent:conv-cards:";

    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final Duration ttl;

    public PendingActionStore(StringRedisTemplate redis, ObjectMapper json, AgentProperties props) {
        this.redis = redis;
        this.json = json;
        this.ttl = Duration.ofMinutes(props.pendingTtlMinutes());
    }

    /**
     * Luu the moi. The cua CUNG luot cung ton tai (vd "dang ky 2 khach" ra 2 the); the cua luot MOI hon thi
     * huy cac the cua luot CU hon trong hoi thoai. Chi xoa the co diem (thoi diem bat dau luot) nho hon han,
     * nen hai luot chay dong thoi khong bao gio xoa the cua chinh no hay cua luot moi hon.
     */
    public ActionCard save(PendingAction a, long turnStartedMillis) {
        try {
            String set = CONV_CARDS + a.conversationId();
            redis.opsForValue().set(KEY + a.id(), json.writeValueAsString(a), ttl);
            redis.opsForZSet().add(set, a.id(), turnStartedMillis);
            redis.expire(set, ttl);
            Set<String> cu = redis.opsForZSet().rangeByScore(set, Double.NEGATIVE_INFINITY, Math.nextDown((double) turnStartedMillis));
            if (cu != null && !cu.isEmpty()) {
                redis.delete(cu.stream().map(id -> KEY + id).toList());
                redis.opsForZSet().remove(set, cu.toArray());
            }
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
