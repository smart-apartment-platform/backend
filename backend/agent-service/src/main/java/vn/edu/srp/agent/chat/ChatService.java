package vn.edu.srp.agent.chat;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import vn.edu.srp.agent.config.AgentProperties;
import vn.edu.srp.agent.conversation.ConversationDoc;
import vn.edu.srp.agent.conversation.ConversationStore;
import vn.edu.srp.agent.gateway.AiAccessChecker;
import vn.edu.srp.agent.gateway.MeInfo;
import vn.edu.srp.agent.guard.AbuseGuard;
import vn.edu.srp.agent.guard.Classification;
import vn.edu.srp.agent.tools.ToolCallLog;
import vn.edu.srp.agent.tools.ToolCatalog;
import vn.edu.srp.agent.tools.ToolSupport;
import vn.edu.srp.agent.tools.TurnContext;
import vn.edu.srp.agent.web.RequestUser;

@Service
public class ChatService {

    static final String CHUA_CAU_HINH = "Trợ lý AI chưa được cấu hình. Vui lòng liên hệ quản trị viên.";
    static final String BAN = "Trợ lý tạm thời không phản hồi, bạn thử lại sau.";
    private static final Logger log = LoggerFactory.getLogger(ChatService.class);
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    /** Goi LLM la I/O chan lau; dung virtual thread thay vi common ForkJoinPool (it luong). */
    private static final ExecutorService LLM_POOL = Executors.newVirtualThreadPerTaskExecutor();
    /** Phan loai chu de chi duoc dung toi da chung nay trong ngan sach cua luot; qua gio thi cho qua. */
    private static final long CLASSIFY_MAX_MS = 5_000;

    private final ChatClient chat;
    private final AgentProperties props;
    private final AiAccessChecker access;
    private final AbuseGuard guard;
    private final ToolCatalog catalog;
    private final ConversationStore conversations;
    private final String model;

    public ChatService(ChatModel chatModel, AgentProperties props, AiAccessChecker access, AbuseGuard guard,
                       ToolCatalog catalog, ConversationStore conversations,
                       @Value("${spring.ai.openai.chat.options.model:}") String model) {
        this.chat = ChatClient.builder(chatModel).build();
        this.props = props;
        this.access = access;
        this.guard = guard;
        this.catalog = catalog;
        this.conversations = conversations;
        this.model = model;
    }

    public ChatReply chat(RequestUser u, ChatRequest req) {
        // Ngan sach timeoutSeconds tinh tu luc nhan request (gateway cat o 35 s).
        long t0 = System.currentTimeMillis();
        long deadline = t0 + props.timeoutSeconds() * 1000L;
        MeInfo me = access.requireEnabled(u);
        guard.checkLength(req.message());
        guard.checkRate(u.userId());
        ConversationDoc conv = conversations.open(u, me.username(), req.conversationId(), req.message());
        if (!props.llmConfigured()) {
            conversations.appendExchange(conv.id(), req.message(), CHUA_CAU_HINH, List.of(), List.of(), null, null, null, null, 0);
            return new ChatReply(conv.id(), CHUA_CAU_HINH, List.of(), List.of(), List.of(), false);
        }
        Classification cls = classify(req.message(), deadline);
        if (!cls.inScope()) {
            conversations.appendExchange(conv.id(), req.message(), AbuseGuard.TU_CHOI, List.of(), List.of(),
                    cls.category() == null ? "NGOAI_LE" : cls.category(), null, null, null, 0);
            return new ChatReply(conv.id(), AbuseGuard.TU_CHOI, List.of(), List.of(), List.of(), true);
        }
        TurnContext turn = new TurnContext(u, conv.id(), props.maxToolCalls());
        String reply;
        Integer tin = null, tout = null;
        CompletableFuture<ChatResponse> call = null;
        try {
            var history = conversations.history(conv.id(), props.memoryTurns());
            call = CompletableFuture.supplyAsync(() -> chat.prompt()
                    .system(SystemPrompt.build(me, u, ZonedDateTime.now(VN)))
                    .messages(history)
                    .user(req.message())
                    .toolCallbacks(catalog.callbacksFor(u))
                    .toolContext(Map.of(ToolSupport.CONTEXT_KEY, turn))
                    .call().chatResponse(), LLM_POOL);
            ChatResponse resp = call.get(Math.max(0, deadline - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
            reply = resp == null || resp.getResult() == null ? BAN : resp.getResult().getOutput().getText();
            if (resp != null && resp.getMetadata() != null && resp.getMetadata().getUsage() != null) {
                tin = resp.getMetadata().getUsage().getPromptTokens();
                tout = resp.getMetadata().getUsage().getCompletionTokens();
            }
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            turn.cancel();
            if (call != null) call.cancel(true);
            log.warn("Luot chat loi: {}", e.toString());
            reply = BAN;
        }
        if (reply == null || reply.isBlank()) reply = BAN;
        // Ban sao: neu luot da timeout, luong LLM con chay co the van ghi them vao turn.
        List<ToolCallLog> logs = List.copyOf(turn.logs());
        conversations.appendExchange(conv.id(), req.message(), reply, logs, List.copyOf(turn.cards()), null, model, tin, tout,
                System.currentTimeMillis() - t0);
        List<String> used = logs.stream().map(ToolCallLog::name).distinct().toList();
        return new ChatReply(conv.id(), reply, List.copyOf(turn.cards()), List.copyOf(turn.citations()), used, false);
    }

    /** Phan loai co han gio; loi hoac qua gio thi coi la trong pham vi (nhu AbuseGuard.classify khi loi). */
    private Classification classify(String msg, long deadline) {
        long wait = Math.min(CLASSIFY_MAX_MS, deadline - System.currentTimeMillis());
        CompletableFuture<Classification> f = CompletableFuture.supplyAsync(() -> guard.classify(msg), LLM_POOL);
        try {
            return f.get(Math.max(0, wait), TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            f.cancel(true);
            log.warn("Phan loai chu de qua gio/loi, cho qua: {}", e.toString());
            return new Classification(true, null);
        }
    }
}
