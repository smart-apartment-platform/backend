package vn.edu.srp.agent.repository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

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
import vn.edu.srp.agent.dto.ActionCard;
import vn.edu.srp.agent.service.ActionResultSink;
import vn.edu.srp.agent.dto.ToolCallLog;
import vn.edu.srp.agent.exception.AgentException;
import vn.edu.srp.agent.dto.RequestUser;
import vn.edu.srp.agent.entity.ConversationDoc;
import vn.edu.srp.agent.entity.MessageDoc;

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

    /**
     * Bo nho cho LLM: {@code turns} luot gan nhat, dem theo tin USER. Bo luot bi tu choi (ngoai le, vuot quyen)
     * va luot co cau he thong; ket qua xac nhan/huy the khong tinh luot, duoc gop vao tin tro ly lien truoc.
     * Luon mo dau bang tin USER.
     */
    public List<Message> history(String conversationId, int turns) {
        var q = Query.query(Criteria.where("conversationId").is(conversationId).and("role").in("USER", "ASSISTANT")
                        .and("refused").is(null).and("kind").ne(MessageDoc.SYSTEM))
                .with(Sort.by(Sort.Direction.DESC, "at"));
        List<MessageDoc> docs = new ArrayList<>();
        // Doc lui dan (con tro) toi khi du so luot: so tin ket qua the khong biet truoc nen khong dat limit.
        try (Stream<MessageDoc> st = mongo.stream(q, MessageDoc.class)) {
            var it = st.iterator();
            int users = 0;
            while (users < turns && it.hasNext()) {
                MessageDoc d = it.next();
                docs.add(d);
                if ("USER".equals(d.role())) users++;
            }
        }
        docs.sort(Comparator.comparing(MessageDoc::at));
        while (!docs.isEmpty() && !"USER".equals(docs.get(0).role())) docs.remove(0);
        List<Message> out = new ArrayList<>();
        for (MessageDoc d : docs) {
            if ("USER".equals(d.role())) {
                out.add(new UserMessage(d.content()));
            } else if (!out.isEmpty() && out.get(out.size() - 1) instanceof AssistantMessage truoc) {
                out.set(out.size() - 1, new AssistantMessage(truoc.getText() + "\n" + d.content()));
            } else {
                out.add(new AssistantMessage(d.content()));
            }
        }
        return out;
    }

    public String appendExchange(String conversationId, String userText, String reply, List<ToolCallLog> tools,
                               List<ActionCard> cards, String refusedCategory, String model,
                               Integer tokensIn, Integer tokensOut, long latencyMs) {
        return appendExchange(conversationId, userText, reply, tools, cards, refusedCategory, model, tokensIn, tokensOut, latencyMs, false);
    }

    /**
     * {@code systemReply} = cau tra loi la cau he thong (BAN, chua cau hinh): luu de xem, khong dua vao bo nho.
     * Tra ve id tin ASSISTANT vua luu.
     */
    public String appendExchange(String conversationId, String userText, String reply, List<ToolCallLog> tools,
                               List<ActionCard> cards, String refusedCategory, String model,
                               Integer tokensIn, Integer tokensOut, long latencyMs, boolean systemReply) {
        Instant now = Instant.now();
        String kind = systemReply ? MessageDoc.SYSTEM : null;
        mongo.insert(new MessageDoc(null, conversationId, now, "USER", userText, null, null, refusedCategory, null, null, null, null, kind));
        MessageDoc assistant = mongo.insert(new MessageDoc(null, conversationId, now.plusMillis(1), "ASSISTANT", reply, tools, cards,
                refusedCategory, model, tokensIn, tokensOut, latencyMs, kind));
        Update up = new Update().set("updatedAt", now).inc("messageCount", 2);
        if (refusedCategory != null) up.inc("refusedCount", 1);
        mongo.updateFirst(Query.query(Criteria.where("_id").is(conversationId)), up, ConversationDoc.class);
        return assistant.id();
    }

    @Override
    public void append(String conversationId, UUID userId, String text) { appendActionResult(conversationId, userId, text); }

    public void appendActionResult(String conversationId, UUID userId, String text) {
        mongo.insert(new MessageDoc(null, conversationId, Instant.now(), "ASSISTANT", text, null, null, null, null, null, null, null,
                MessageDoc.ACTION));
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

    public static final String UP = "UP";
    public static final String DOWN = "DOWN";
    public static final int MAX_COMMENT = 500;

    /**
     * Danh gia mot cau tra loi. 404 neu tin khong ton tai hoac hoi thoai khong thuoc {@code owner}; 400 neu
     * khong phai tin tro ly thuong (USER, ACTION, SYSTEM). {@code rating} null = bo danh gia (xoa ca ly do).
     */
    public void setFeedback(String messageId, UUID owner, String rating, String comment) {
        MessageDoc m = mongo.findById(messageId, MessageDoc.class);
        ConversationDoc c = m == null ? null : mongo.findById(m.conversationId(), ConversationDoc.class);
        if (m == null || c == null || !c.userId().equals(owner)) {
            throw new AgentException(HttpStatus.NOT_FOUND, "Không tìm thấy câu trả lời.");
        }
        if (!"ASSISTANT".equals(m.role()) || m.kind() != null) {
            throw new AgentException(HttpStatus.BAD_REQUEST, "Chỉ đánh giá được câu trả lời của trợ lý.");
        }
        if (rating != null && !UP.equals(rating) && !DOWN.equals(rating)) {
            throw new AgentException(HttpStatus.BAD_REQUEST, "Đánh giá phải là UP hoặc DOWN.");
        }
        String note = rating == null || comment == null || comment.isBlank() ? null : comment.strip();
        if (note != null && note.length() > MAX_COMMENT) {
            throw new AgentException(HttpStatus.BAD_REQUEST, "Lý do tối đa " + MAX_COMMENT + " ký tự.");
        }
        mongo.updateFirst(Query.query(Criteria.where("_id").is(messageId)),
                new Update().set("feedback", rating).set("feedbackComment", note)
                        .set("feedbackAt", rating == null ? null : Instant.now()), MessageDoc.class);
    }

    public Map<String, Object> adminList(UUID userId, String role, Boolean refused, Instant from, Instant to, int page, int size) {
        return adminList(userId, role, refused, from, to, page, size, null);
    }

    /** {@code feedback} = "DOWN" → chi hoi thoai co it nhat mot cau bi 👎. */
    public Map<String, Object> adminList(UUID userId, String role, Boolean refused, Instant from, Instant to, int page, int size,
                                         String feedback) {
        Criteria c = new Criteria();
        List<Criteria> and = new ArrayList<>();
        if (userId != null) and.add(Criteria.where("userId").is(userId));
        if (role != null && !role.isBlank()) and.add(Criteria.where("roles").is(role));
        if (Boolean.TRUE.equals(refused)) and.add(Criteria.where("refusedCount").gt(0));
        if (Boolean.FALSE.equals(refused)) and.add(Criteria.where("refusedCount").is(0));
        if (feedback != null && !feedback.isBlank()) {
            if (!DOWN.equals(feedback) && !UP.equals(feedback)) throw new AgentException(HttpStatus.BAD_REQUEST, "feedback phải là UP hoặc DOWN.");
            List<String> ids = mongo.findDistinct(Query.query(Criteria.where("feedback").is(feedback)), "conversationId",
                    MessageDoc.class, String.class);
            and.add(Criteria.where("_id").in(ids));
        }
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
