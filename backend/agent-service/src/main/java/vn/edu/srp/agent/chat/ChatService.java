package vn.edu.srp.agent.chat;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionResult;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import vn.edu.srp.agent.action.ActionCard;
import vn.edu.srp.agent.config.AgentProperties;
import vn.edu.srp.agent.config.QuotaProperties;
import vn.edu.srp.agent.config.QuotaProperties.Quota;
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
    static final String HET_LUOT_TRA_CUU = "Đã hết lượt tra cứu cho câu hỏi này. Không gọi thêm công cụ; hãy trả lời người dùng "
            + "bằng thông tin đã có từ các kết quả tra cứu ở trên, phần nào chưa có thì nói rõ.";
    private static final Logger log = LoggerFactory.getLogger(ChatService.class);
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    /** Goi LLM la I/O chan lau; dung virtual thread thay vi common ForkJoinPool (it luong). */
    private static final ExecutorService LLM_POOL = Executors.newVirtualThreadPerTaskExecutor();
    /** Phan loai chu de chi duoc dung toi da chung nay trong ngan sach cua luot; qua gio thi cho qua. */
    private static final long CLASSIFY_MAX_MS = 5_000;

    private final ChatModel chatModel;
    private final ToolCallingManager toolCalling;
    private final AgentProperties props;
    private final AiAccessChecker access;
    private final AbuseGuard guard;
    private final ToolCatalog catalog;
    private final ConversationStore conversations;
    private final QuotaProperties quotas;
    private final String model;

    public ChatService(ChatModel chatModel, ToolCallingManager toolCalling, AgentProperties props, AiAccessChecker access,
                       AbuseGuard guard, ToolCatalog catalog, ConversationStore conversations, QuotaProperties quotas,
                       @Value("${spring.ai.openai.chat.options.model:}") String model) {
        this.chatModel = chatModel;
        this.toolCalling = toolCalling;
        this.props = props;
        this.access = access;
        this.guard = guard;
        this.catalog = catalog;
        this.conversations = conversations;
        this.quotas = quotas;
        this.model = model;
    }

    /**
     * Tong token cua moi lan goi LLM trong luot (null neu nha cung cap khong tra usage). Dong bo vi khi het gio
     * luong chinh doc phan da thay trong luc luong LLM co the van cong them.
     */
    private static final class Usage {
        Integer in, out;

        synchronized long total() { return (in == null ? 0 : in) + (out == null ? 0 : out); }

        synchronized void add(ChatResponse r) {
            if (r == null || r.getMetadata() == null || r.getMetadata().getUsage() == null) return;
            var usage = r.getMetadata().getUsage();
            if (usage.getPromptTokens() != null) in = (in == null ? 0 : in) + usage.getPromptTokens();
            if (usage.getCompletionTokens() != null) out = (out == null ? 0 : out) + usage.getCompletionTokens();
        }
    }

    /** Ket qua vong goi LLM: phan hoi cuoi va token cong don. */
    private record LoopResult(ChatResponse last, Usage usage) {}

    public ChatReply chat(RequestUser header, ChatRequest req) {
        // Ngan sach timeoutSeconds tinh tu luc nhan request (gateway cat o 35 s).
        long t0 = System.currentTimeMillis();
        long deadline = t0 + props.timeoutSeconds() * 1000L;
        MeInfo me = access.requireEnabled(header);
        RequestUser u = header.verified(me);   // vai tro/quyen tu /auth/me, khong tu X-Roles
        Quota quota = quotas.effective(me.roles(), me.aiDailyMessageLimit(), me.aiDailyTokenLimit());
        guard.checkLength(req.message());
        guard.checkTokens(u.userId(), quota);   // truoc checkRate: het token thi khong ton them luot
        guard.checkRate(u.userId(), quota);
        ConversationDoc conv = conversations.open(u, me.username(), req.conversationId(), req.message());
        if (!props.llmConfigured()) {
            conversations.appendExchange(conv.id(), req.message(), CHUA_CAU_HINH, List.of(), List.of(), null, null, null, null, 0, true);
            return new ChatReply(conv.id(), CHUA_CAU_HINH, List.of(), List.of(), List.of(), false, guard.usage(u.userId(), quota));
        }
        List<Message> history = conversations.history(conv.id(), props.memoryTurns());
        Classification cls = classify(lastAssistant(history), req.message(), deadline);
        guard.addTokens(u.userId(), cls.tokens());
        if (!cls.inScope()) {
            conversations.appendExchange(conv.id(), req.message(), AbuseGuard.TU_CHOI, List.of(), List.of(),
                    cls.category() == null ? "NGOAI_LE" : cls.category(), null, null, null, 0);
            return new ChatReply(conv.id(), AbuseGuard.TU_CHOI, List.of(), List.of(), List.of(), true, guard.usage(u.userId(), quota));
        }
        TurnContext turn = new TurnContext(u, conv.id(), props.maxToolCalls());
        List<Message> msgs = new ArrayList<>();
        msgs.add(new SystemMessage(SystemPrompt.build(me, u, ZonedDateTime.now(VN))));
        msgs.addAll(history);
        msgs.add(new UserMessage(req.message()));
        String reply;
        Integer tin = null, tout = null;
        Future<LoopResult> call = null;
        Usage usage = new Usage();   // tao ngoai de van dem duoc token da thay khi luot het gio/loi
        try {
            // submit (khong phai CompletableFuture) de cancel(true) ngat duoc luong ao khi het gio.
            call = LLM_POOL.submit(() -> loop(msgs, turn, usage));
            LoopResult r = call.get(Math.max(0, deadline - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
            ChatResponse resp = r.last();
            reply = resp == null || resp.getResult() == null || resp.hasToolCalls() ? null : resp.getResult().getOutput().getText();
            tin = r.usage().in;
            tout = r.usage().out;
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            turn.cancel();
            if (call != null) call.cancel(true);
            log.warn("Luot chat loi: {}", e.toString());
            reply = null;
        }
        guard.addTokens(u.userId(), usage.total());
        // Ban sao: neu luot da timeout, luong LLM con chay co the van ghi them vao turn.
        List<ToolCallLog> logs = List.copyOf(turn.logs());
        List<ActionCard> cards = List.copyOf(turn.cards());
        boolean ban = reply == null || reply.isBlank();
        if (ban && !cards.isEmpty()) {
            // Da soan the roi moi het gio: noi ro the da soan (va giu luot trong bo nho) thay vi cau BAN.
            reply = "Đã soạn thẻ chờ bạn bấm Xác nhận: "
                    + String.join("; ", cards.stream().map(ActionCard::tieuDe).toList()) + ".";
            ban = false;
        }
        if (ban) reply = BAN;
        conversations.appendExchange(conv.id(), req.message(), reply, logs, cards, null, model, tin, tout,
                System.currentTimeMillis() - t0, ban);
        List<String> used = logs.stream().map(ToolCallLog::name).distinct().toList();
        return new ChatReply(conv.id(), reply, cards, List.copyOf(turn.citations()), used, false, guard.usage(u.userId(), quota));
    }

    /**
     * Vong tool do CODE dieu khien (tat vong noi bo cua Spring AI, von khong gioi han so lan goi LLM):
     * toi da maxToolCalls vong chay tool, them mot lan cuoi KHONG tool neu het vong ma LLM van xin tool,
     * nen moi luot goi LLM toi da maxToolCalls + 2 lan. Dung som khi luot da het gio; lan cuoi loi → BAN.
     */
    private LoopResult loop(List<Message> msgs, TurnContext turn, Usage usage) {
        var tools = catalog.callbacksFor(turn.user());
        ToolCallingChatOptions opts = ToolCallingChatOptions.builder()
                .toolCallbacks(tools)
                .toolContext(Map.of(ToolSupport.CONTEXT_KEY, turn))
                .internalToolExecutionEnabled(false)
                .build();
        Prompt prompt = new Prompt(msgs, opts);
        ChatResponse resp = chatModel.call(prompt);
        usage.add(resp);
        for (int vong = 0; resp != null && resp.hasToolCalls(); vong++) {
            if (turn.isCancelled() || vong >= props.maxToolCalls()) {
                log.warn("Dung vong tool sau {} vong (het gio: {})", vong, turn.isCancelled());
                break;
            }
            ToolExecutionResult r = toolCalling.executeToolCalls(prompt, resp);
            if (turn.isCancelled()) break;
            prompt = new Prompt(r.conversationHistory(), opts);
            resp = chatModel.call(prompt);
            usage.add(resp);
        }
        if (resp != null && resp.hasToolCalls() && !turn.isCancelled()) {
            // Het vong ma LLM van xin tool: goi them MOT lan voi tool_choice "none" (van gui dinh nghia tool vi
            // lich su co tin tool — Gemini/xAI tuong thich OpenAI on dinh hon), tra loi bang ket qua da co.
            // Bo tin xin tool chua chay (prompt hien tai ket thuc o ket qua tool vong truoc). Van xin tool → BAN.
            List<Message> cuoi = new ArrayList<>(prompt.getInstructions());
            cuoi.add(new SystemMessage(HET_LUOT_TRA_CUU));
            OpenAiChatOptions khongTool = OpenAiChatOptions.builder().toolCallbacks(tools)
                    .toolContext(Map.of(ToolSupport.CONTEXT_KEY, turn)).internalToolExecutionEnabled(false)
                    .toolChoice("none").build();
            resp = chatModel.call(new Prompt(cuoi, khongTool));
            usage.add(resp);
        }
        return new LoopResult(resp, usage);
    }

    private static String lastAssistant(List<Message> history) {
        return !history.isEmpty() && history.get(history.size() - 1) instanceof AssistantMessage a ? a.getText() : null;
    }

    /** Phan loai co han gio; loi hoac qua gio thi coi la trong pham vi (nhu AbuseGuard.classify khi loi). */
    private Classification classify(String lastAssistant, String msg, long deadline) {
        long wait = Math.min(CLASSIFY_MAX_MS, deadline - System.currentTimeMillis());
        Future<Classification> f = LLM_POOL.submit(() -> guard.classify(lastAssistant, msg));
        try {
            return f.get(Math.max(0, wait), TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            f.cancel(true);
            // Qua gio thi khong biet usage (phan hoi chua ve) → khong cong token phan loai cho luot nay.
            log.warn("Phan loai chu de qua gio/loi, cho qua: {}", e.toString());
            return new Classification(true, null, 0);
        }
    }
}
