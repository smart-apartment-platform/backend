package vn.edu.srp.agent.action;

import java.time.Duration;
import java.util.Optional;
import java.util.Set;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import vn.edu.srp.agent.config.AgentProperties;

@Component
public class PendingActionStore {

    private static final String KEY = "agent:action:";
    /** Luot dang giu the cua hoi thoai, va tap id the cua luot do. */
    private static final String CONV_TURN = "agent:conv-turn:";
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
     * Luu the moi. The cua CUNG luot cung ton tai (vd "dang ky 2 khach" ra 2 the); the moi o luot sau
     * thi huy moi the cua luot truoc trong hoi thoai (nguoi dung nhan sua thi agent soan lai).
     */
    public ActionCard save(PendingAction a, String turnId) {
        try {
            String conv = a.conversationId();
            String luotCu = redis.opsForValue().getAndSet(CONV_TURN + conv, turnId);
            if (luotCu != null && !luotCu.equals(turnId)) {
                Set<String> cu = redis.opsForSet().members(CONV_CARDS + conv);
                if (cu != null && !cu.isEmpty()) redis.delete(cu.stream().map(id -> KEY + id).toList());
                redis.delete(CONV_CARDS + conv);
            }
            redis.opsForValue().set(KEY + a.id(), json.writeValueAsString(a), ttl);
            redis.opsForSet().add(CONV_CARDS + conv, a.id());
            redis.expire(CONV_TURN + conv, ttl);
            redis.expire(CONV_CARDS + conv, ttl);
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
