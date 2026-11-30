package vn.edu.srp.agent.service;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import vn.edu.srp.agent.config.QuotaProperties;
import vn.edu.srp.agent.config.QuotaProperties.Limits;
import vn.edu.srp.agent.exception.AgentException;

/**
 * Han muc mac dinh theo nhom vai tro: dong trong bang quota_default thang srp.agent.quota.* (yml). Bo nho dem
 * toi da 30 s, xoa ngay khi PUT. Tu gan vao {@link QuotaProperties} nen chat va /admin/usage dung chung.
 */
@Service
public class QuotaDefaultsService {

    private static final Logger log = LoggerFactory.getLogger(QuotaDefaultsService.class);

    public static final String RESIDENT = "RESIDENT";
    public static final String STAFF = "STAFF";
    static final long TTL_MS = 30_000;
    public static final int MAX = 1_000_000_000;

    public record Entry(int per5Min, int dailyMessages, int dailyTokens, String source, String updatedBy,
                        OffsetDateTime updatedAt) {}

    private record Snapshot(Map<String, Entry> byGroup, long loadedAt) {}

    private final JdbcTemplate jdbc;
    private final QuotaProperties props;
    private volatile Snapshot cache;

    public QuotaDefaultsService(JdbcTemplate jdbc, QuotaProperties props) {
        this.jdbc = jdbc;
        this.props = props;
        props.setDefaultsResolver(staff -> {
            Entry e = all().get(staff ? STAFF : RESIDENT);
            return new Limits(e.per5Min(), e.dailyMessages(), e.dailyTokens());
        });
    }

    public Map<String, Entry> all() {
        Snapshot s = cache;
        if (s == null || System.currentTimeMillis() - s.loadedAt() > TTL_MS) {
            s = new Snapshot(load(), System.currentTimeMillis());
            cache = s;
        }
        return s.byGroup();
    }

    private Map<String, Entry> load() {
        Map<String, Entry> m = new LinkedHashMap<>();
        m.put(RESIDENT, fromConfig(props.configured(false)));
        m.put(STAFF, fromConfig(props.configured(true)));
        try {
            jdbc.query("SELECT role_group, per5_min, daily_messages, daily_tokens, updated_by, updated_at FROM quota_default", rs -> {
                m.put(rs.getString("role_group"), new Entry(rs.getInt("per5_min"), rs.getInt("daily_messages"),
                        rs.getInt("daily_tokens"), "DB", rs.getString("updated_by"),
                        rs.getObject("updated_at", OffsetDateTime.class)));
            });
        } catch (DataAccessException e) {
            // Postgres loi khong duoc chan chat: dung gia tri yml, van dem vao cache (log mot lan moi cua so TTL).
            log.warn("Khong doc duoc quota_default, dung mac dinh yml {} s: {}", TTL_MS / 1000, e.toString());
            m.put(RESIDENT, fromConfig(props.configured(false)));
            m.put(STAFF, fromConfig(props.configured(true)));
        }
        return m;
    }

    private static Entry fromConfig(Limits l) {
        return new Entry(l.per5Min(), l.perDay(), l.tokensPerDay(), "CONFIG", null, null);
    }

    /** {@code changes}: nhom → {per5Min, dailyMessages, dailyTokens} da kiem hop le. */
    public Map<String, Entry> save(Map<String, Limits> changes, String admin) {
        if (changes.isEmpty()) throw new AgentException(HttpStatus.BAD_REQUEST, "Cần ít nhất một nhóm hạn mức.");
        for (var e : changes.entrySet()) {
            Limits l = e.getValue();
            jdbc.update("""
                    INSERT INTO quota_default (role_group, per5_min, daily_messages, daily_tokens, updated_by, updated_at)
                    VALUES (?, ?, ?, ?, ?, now())
                    ON CONFLICT (role_group) DO UPDATE SET per5_min = EXCLUDED.per5_min,
                      daily_messages = EXCLUDED.daily_messages, daily_tokens = EXCLUDED.daily_tokens,
                      updated_by = EXCLUDED.updated_by, updated_at = EXCLUDED.updated_at""",
                    e.getKey(), l.per5Min(), l.perDay(), l.tokensPerDay(), admin);
        }
        cache = null;
        return all();
    }
}
