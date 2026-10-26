package vn.edu.srp.agent.conversation;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import vn.edu.srp.agent.action.ActionCard;
import vn.edu.srp.agent.action.ActionResultSink;
import vn.edu.srp.agent.tools.ToolCallLog;
import vn.edu.srp.agent.web.AgentException;
import vn.edu.srp.agent.web.RequestUser;

@Component
public class ConversationStore implements ActionResultSink {

    private final MongoTemplate mongo;

    public ConversationStore(MongoTemplate mongo) { this.mongo = mongo; }

    public ConversationDoc open(RequestUser u, String username, String conversationId, String firstMessage) {
        if (conversationId != null && !conversationId.isBlank()) {
            ConversationDoc c = mongo.findById(conversationId, ConversationDoc.class);
            if (c == null || !c.userId().equals(u.userId())) throw new AgentException(HttpStatus.NOT_FOUND, "Không tìm thấy cuộc trò chuyện.");
            return c;
        }
        String title = firstMessage.strip();
        if (title.length() > 60) title = title.substring(0, 60) + "…";
        Instant now = Instant.now();
        return mongo.insert(new ConversationDoc(UUID.randomUUID().toString(), u.userId(), username,
                List.copyOf(u.roles()), title, now, now, 0, 0));
    }

    public List<Message> history(String conversationId, int turns) {
        var q = Query.query(Criteria.where("conversationId").is(conversationId).and("role").in("USER", "ASSISTANT"))
                .with(Sort.by(Sort.Direction.DESC, "at")).limit(turns * 2);
        List<MessageDoc> docs = new ArrayList<>(mongo.find(q, MessageDoc.class));
        docs.sort(Comparator.comparing(MessageDoc::at));
        List<Message> out = new ArrayList<>();
        for (MessageDoc d : docs) out.add("USER".equals(d.role()) ? new UserMessage(d.content()) : new AssistantMessage(d.content()));
        return out;
    }

    public void appendExchange(String conversationId, String userText, String reply, List<ToolCallLog> tools,
                               List<ActionCard> cards, String refusedCategory, String model,
                               Integer tokensIn, Integer tokensOut, long latencyMs) {
        Instant now = Instant.now();
        mongo.insert(new MessageDoc(null, conversationId, now, "USER", userText, null, null, refusedCategory, null, null, null, null));
        mongo.insert(new MessageDoc(null, conversationId, now.plusMillis(1), "ASSISTANT", reply, tools, cards,
                refusedCategory, model, tokensIn, tokensOut, latencyMs));
        Update up = new Update().set("updatedAt", now).inc("messageCount", 2);
        if (refusedCategory != null) up.inc("refusedCount", 1);
        mongo.updateFirst(Query.query(Criteria.where("_id").is(conversationId)), up, ConversationDoc.class);
    }

    @Override
    public void append(String conversationId, UUID userId, String text) { appendActionResult(conversationId, userId, text); }

    public void appendActionResult(String conversationId, UUID userId, String text) {
        mongo.insert(new MessageDoc(null, conversationId, Instant.now(), "ASSISTANT", text, null, null, null, null, null, null, null));
        mongo.updateFirst(Query.query(Criteria.where("_id").is(conversationId).and("userId").is(userId)),
                new Update().set("updatedAt", Instant.now()).inc("messageCount", 1), ConversationDoc.class);
    }

    public List<ConversationDoc> mine(UUID userId) {
        return mongo.find(Query.query(Criteria.where("userId").is(userId))
                .with(Sort.by(Sort.Direction.DESC, "updatedAt")).limit(50), ConversationDoc.class);
    }

    /** {@code ownerOrNull} = null nghia la admin xem moi hoi thoai. */
    public Map<String, Object> detail(String id, UUID ownerOrNull) {
        ConversationDoc c = mongo.findById(id, ConversationDoc.class);
        if (c == null || (ownerOrNull != null && !c.userId().equals(ownerOrNull))) {
            throw new AgentException(HttpStatus.NOT_FOUND, "Không tìm thấy cuộc trò chuyện.");
        }
        var msgs = mongo.find(Query.query(Criteria.where("conversationId").is(id)).with(Sort.by("at")), MessageDoc.class);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("conversation", c);
        m.put("messages", msgs);
        return m;
    }

    public Map<String, Object> adminList(UUID userId, String role, Boolean refused, Instant from, Instant to, int page, int size) {
        Criteria c = new Criteria();
        List<Criteria> and = new ArrayList<>();
        if (userId != null) and.add(Criteria.where("userId").is(userId));
        if (role != null && !role.isBlank()) and.add(Criteria.where("roles").is(role));
        if (Boolean.TRUE.equals(refused)) and.add(Criteria.where("refusedCount").gt(0));
        if (from != null) and.add(Criteria.where("updatedAt").gte(from));
        if (to != null) and.add(Criteria.where("updatedAt").lte(to));
        if (!and.isEmpty()) c = new Criteria().andOperator(and.toArray(Criteria[]::new));
        int sz = Math.min(Math.max(size, 1), 200);
        page = Math.max(page, 0);
        Query q = Query.query(c);
        long total = mongo.count(q, ConversationDoc.class);
        var items = mongo.find(q.with(Sort.by(Sort.Direction.DESC, "updatedAt")).skip((long) page * sz).limit(sz), ConversationDoc.class);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("items", items);
        m.put("total", total);
        m.put("page", page);
        m.put("size", sz);
        return m;
    }
}
