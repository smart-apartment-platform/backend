package vn.edu.srp.agent.stats;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;
import vn.edu.srp.agent.conversation.ConversationDoc;
import vn.edu.srp.agent.conversation.MessageDoc;
import vn.edu.srp.agent.tools.ToolCallLog;

/**
 * Thong ke tro ly AI theo ngay VN. Lay tin ASSISTANT thuong (kind null) trong khoang roi cong gop bang Java:
 * khoang toi da 92 ngay, moi tai khoan bi chan 5 phut/ngay/token nen so tin nho; chi doc cac truong can.
 * avgLatencyMs bo qua luot bi tu choi/do tre 0. Token luot bi tu choi chi gom bo phan loai (luu tong o tokensIn);
 * token luot het gio/loi (BAN) khong luu duoc nen tong tokensIn/Out van co the nho hon tokensToday cua han muc.
 */
@Service
public class StatsService {

    public static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    static final List<String> ROLE_ORDER = List.of("ADMIN", "MANAGER", "SECURITY", "RESIDENT");

    private final MongoTemplate mongo;

    public StatsService(MongoTemplate mongo) { this.mongo = mongo; }

    public Map<String, Object> stats(LocalDate from, LocalDate to) {
        Instant start = from.atStartOfDay(VN).toInstant();
        Instant end = to.plusDays(1).atStartOfDay(VN).toInstant();
        Query q = Query.query(Criteria.where("role").is("ASSISTANT").and("kind").is(null).and("at").gte(start).lt(end))
                .with(Sort.by("at"));
        q.fields().include("conversationId", "at", "refused", "tokensIn", "tokensOut", "latencyMs", "toolCalls",
                "feedback", "feedbackComment");
        List<MessageDoc> msgs = mongo.find(q, MessageDoc.class);

        Set<String> convIds = msgs.stream().map(MessageDoc::conversationId).collect(Collectors.toSet());
        Map<String, ConversationDoc> convs = new HashMap<>();
        if (!convIds.isEmpty()) {
            mongo.find(Query.query(Criteria.where("_id").in(convIds)), ConversationDoc.class).forEach(c -> convs.put(c.id(), c));
        }

        long tokensIn = 0, tokensOut = 0, latSum = 0, latN = 0, up = 0, down = 0;
        Map<String, Long> refusedBy = new LinkedHashMap<>();
        refusedBy.put("NGOAI_LE", 0L);
        refusedBy.put("VUOT_QUYEN", 0L);
        refusedBy.put("SPAM", 0L);
        long refusedTotal = 0;
        Map<LocalDate, long[]> days = new LinkedHashMap<>();   // turns, tokens, refused
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) days.put(d, new long[3]);
        Map<String, long[]> roleTurns = new HashMap<>();
        Map<String, Set<UUID>> roleUsers = new HashMap<>();
        Set<UUID> users = new HashSet<>();
        Map<String, double[]> tools = new LinkedHashMap<>();   // calls, errors, ms
        List<MessageDoc> downs = new ArrayList<>();

        for (MessageDoc m : msgs) {
            int in = m.tokensIn() == null ? 0 : m.tokensIn();
            int out = m.tokensOut() == null ? 0 : m.tokensOut();
            tokensIn += in;
            tokensOut += out;
            if (m.latencyMs() != null && m.latencyMs() > 0 && m.refused() == null) { latSum += m.latencyMs(); latN++; }
            long[] day = days.get(m.at().atZone(VN).toLocalDate());
            if (day != null) { day[0]++; day[1] += in + out; }
            if (m.refused() != null) {
                refusedTotal++;
                refusedBy.merge(m.refused(), 1L, Long::sum);
                if (day != null) day[2]++;
            }
            if ("UP".equals(m.feedback())) up++;
            if ("DOWN".equals(m.feedback())) { down++; downs.add(m); }
            ConversationDoc c = convs.get(m.conversationId());
            if (c != null) {
                users.add(c.userId());
                String role = primaryRole(c.roles());
                roleTurns.computeIfAbsent(role, k -> new long[1])[0]++;
                roleUsers.computeIfAbsent(role, k -> new HashSet<>()).add(c.userId());
            }
            if (m.toolCalls() != null) {
                for (ToolCallLog t : m.toolCalls()) {
                    double[] a = tools.computeIfAbsent(t.name(), k -> new double[3]);
                    a[0]++;
                    if ("LOI".equals(t.status())) a[1]++;
                    a[2] += t.ms();
                }
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("from", from.toString());
        out.put("to", to.toString());
        out.put("turns", msgs.size());
        out.put("users", users.size());
        out.put("conversations", convIds.size());
        out.put("tokensIn", tokensIn);
        out.put("tokensOut", tokensOut);
        out.put("avgLatencyMs", latN == 0 ? 0 : Math.round((double) latSum / latN));
        Map<String, Object> refused = new LinkedHashMap<>();
        refused.put("total", refusedTotal);
        refusedBy.forEach(refused::put);
        out.put("refused", refused);
        out.put("feedback", Map.of("up", up, "down", down));
        out.put("byRole", ROLE_ORDER.stream().filter(roleTurns::containsKey)
                .map(r -> Map.of("role", r, "turns", roleTurns.get(r)[0], "users", roleUsers.get(r).size())).toList());
        out.put("byDay", days.entrySet().stream().map(e -> Map.of("date", e.getKey().toString(), "turns", e.getValue()[0],
                "tokens", e.getValue()[1], "refused", e.getValue()[2])).toList());
        out.put("tools", tools.entrySet().stream().sorted((a, b) -> Double.compare(b.getValue()[0], a.getValue()[0]))
                .map(e -> Map.of("name", e.getKey(), "calls", (long) e.getValue()[0], "errors", (long) e.getValue()[1],
                        "avgMs", Math.round(e.getValue()[2] / e.getValue()[0]))).toList());
        List<MessageDoc> top = downs.stream().sorted(Comparator.comparing(MessageDoc::at).reversed()).limit(10).toList();
        // Noi dung chi doc cho <= 10 tin bi danh gia thap (khong nap content cua moi tin trong khoang).
        Map<String, String> contents = new HashMap<>();
        if (!top.isEmpty()) {
            mongo.find(Query.query(Criteria.where("_id").in(top.stream().map(MessageDoc::id).toList())), MessageDoc.class)
                    .forEach(f -> contents.put(f.id(), f.content()));
        }
        out.put("recentDown", top.stream().map(m -> recent(m, convs.get(m.conversationId()), contents.get(m.id()))).toList());
        return out;
    }

    private Map<String, Object> recent(MessageDoc m, ConversationDoc c, String content) {
        MessageDoc question = mongo.findOne(Query.query(Criteria.where("conversationId").is(m.conversationId())
                .and("role").is("USER").and("at").lte(m.at())).with(Sort.by(Sort.Direction.DESC, "at")), MessageDoc.class);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("conversationId", m.conversationId());
        r.put("messageId", m.id());
        r.put("username", c == null ? null : c.username());
        r.put("at", m.at().toString());
        r.put("question", cat(question == null ? null : question.content()));
        r.put("answer", cat(content));
        r.put("comment", m.feedbackComment());
        return r;
    }

    private static String cat(String s) {
        if (s == null) return null;
        return s.length() > 300 ? s.substring(0, 300) + "…" : s;
    }

    static String primaryRole(List<String> roles) {
        if (roles == null) return "RESIDENT";
        for (String r : ROLE_ORDER) if (roles.contains(r)) return r;
        return "RESIDENT";
    }
}
