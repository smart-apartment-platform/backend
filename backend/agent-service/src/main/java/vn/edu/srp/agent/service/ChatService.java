package vn.edu.srp.agent.service;

import java.text.Normalizer;
import java.text.NumberFormat;
import java.time.ZoneId;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionResult;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import vn.edu.srp.agent.dto.ActionCard;
import vn.edu.srp.agent.config.AgentProperties;
import vn.edu.srp.agent.config.LlmFallback;
import vn.edu.srp.agent.config.QuotaProperties;
import vn.edu.srp.agent.config.QuotaProperties.Quota;
import vn.edu.srp.agent.entity.ConversationDoc;
import vn.edu.srp.agent.repository.ConversationStore;
import vn.edu.srp.agent.client.AiAccessChecker;
import vn.edu.srp.agent.exception.GatewayCallException;
import vn.edu.srp.agent.client.GatewayClient;
import vn.edu.srp.agent.dto.MeInfo;
import vn.edu.srp.agent.dto.Classification;
import vn.edu.srp.agent.dto.Citation;
import vn.edu.srp.agent.dto.ToolCallLog;
import vn.edu.srp.agent.tools.ToolCatalog;
import vn.edu.srp.agent.tools.ToolGroups;
import vn.edu.srp.agent.tools.ToolSupport;
import vn.edu.srp.agent.tools.TurnContext;
import vn.edu.srp.agent.dto.RequestUser;
import vn.edu.srp.agent.dto.ChatReply;
import vn.edu.srp.agent.dto.ChatRequest;

@Service
public class ChatService {

    static final String CHUA_CAU_HINH = "Trợ lý AI chưa được cấu hình. Vui lòng liên hệ quản trị viên.";
    static final String BAN = "Trợ lý tạm thời không phản hồi, bạn thử lại sau.";
    static final String HET_LUOT_TRA_CUU = "Đã hết lượt tra cứu cho câu hỏi này. Không gọi thêm công cụ; hãy trả lời người dùng "
            + "bằng thông tin đã có từ các kết quả tra cứu ở trên, phần nào chưa có thì nói rõ.";
    private static final Logger log = LoggerFactory.getLogger(ChatService.class);
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Pattern BILLING_PERIOD = Pattern.compile("(?<!\\d)(20\\d{2})[-/](0[1-9]|1[0-2])(?!\\d)");
    private static final Pattern BILLING_PERIOD_MONTH_FIRST =
            Pattern.compile("(?<!\\d)(0?[1-9]|1[0-2])(?:\\s*/\\s*|\\s+nam\\s+)(20\\d{2})(?!\\d)");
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
    private final KnowledgeService knowledge;
    private final GatewayClient gateway;
    private final PresetQuestionService presetQuestions;
    private final String model;
    private final LlmFallback fallback;

    public ChatService(ChatModel chatModel, ToolCallingManager toolCalling, AgentProperties props, AiAccessChecker access,
                       AbuseGuard guard, ToolCatalog catalog, ConversationStore conversations, QuotaProperties quotas,
                       KnowledgeService knowledge, GatewayClient gateway, PresetQuestionService presetQuestions,
                       @Value("${spring.ai.openai.chat.options.model:}") String model, LlmFallback fallback) {
        this.chatModel = chatModel;
        this.toolCalling = toolCalling;
        this.props = props;
        this.access = access;
        this.guard = guard;
        this.catalog = catalog;
        this.conversations = conversations;
        this.quotas = quotas;
        this.knowledge = knowledge;
        this.gateway = gateway;
        this.presetQuestions = presetQuestions;
        this.model = model;
        this.fallback = fallback;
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
    /** {@code model} = model tra loi lan cuoi (co the la model du phong). */
    private record LoopResult(ChatResponse last, Usage usage, String model) {}

    /** Ket qua kiem tra truoc luot (xac thuc, khoa AI, do dai, han muc, hoi thoai): loi o day la HTTP loi thuong. */
    public record Prepared(long t0, long deadline, MeInfo me, RequestUser user, Quota quota, ConversationDoc conv,
                           String message) {}

    public ChatReply chat(RequestUser header, ChatRequest req) {
        return run(prepare(header, req), TurnListener.NONE, false);
    }

    /** Chay luot tren luong ao, gui su kien cho listener (ket thuc bang onDone hoac onError). */
    public void stream(Prepared p, TurnListener l) {
        LLM_POOL.submit(() -> {
            try {
                run(p, l, true);
            } catch (Exception e) {
                log.warn("Luot chat stream loi: {}", e.toString());
                l.onError(503, BAN);
            }
        });
    }

    public Prepared prepare(RequestUser header, ChatRequest req) {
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
        return new Prepared(t0, deadline, me, u, quota, conv, req.message());
    }

    /** {@code streaming}: goi LLM dang stream de day delta; /chat giu call() nhu cu. */
    private ChatReply run(Prepared p, TurnListener l, boolean streaming) {
        long t0 = p.t0(), deadline = p.deadline();
        MeInfo me = p.me();
        RequestUser u = p.user();
        Quota quota = p.quota();
        ConversationDoc conv = p.conv();
        String message = p.message();
        l.onStart(conv.id());
        ChatReply preset = localPresetFallback(conv.id(), message, u, quota);
        if (preset != null) return done(l, preset);
        if (!props.llmConfigured()) {
            return done(l, localFallback(conv.id(), message, u, quota));
        }
        List<Message> history = conversations.history(conv.id(), props.memoryTurns());
        Classification cls = classify(lastAssistant(history), message, deadline);
        guard.addTokens(u.userId(), cls.tokens());
        if (!cls.inScope()) {
            String id = conversations.appendExchange(conv.id(), message, AbuseGuard.TU_CHOI, List.of(), List.of(),
                    cls.category() == null ? "NGOAI_LE" : cls.category(), null, (int) cls.tokens(), 0, 0);
            return done(l, new ChatReply(conv.id(), id, AbuseGuard.TU_CHOI, List.of(), List.of(), List.of(), true, guard.usage(u.userId(), quota), null));
        }
        TurnContext turn = new TurnContext(u, conv.id(), props.maxToolCalls());
        List<Message> msgs = new ArrayList<>();
        msgs.add(new SystemMessage(SystemPrompt.build(me, u, ZonedDateTime.now(VN))));
        msgs.addAll(history);
        msgs.add(new UserMessage(message));
        String reply;
        Integer tin = null, tout = null;
        String modelDung = model;
        Future<LoopResult> call = null;
        Usage usage = new Usage();   // tao ngoai de van dem duoc token da thay khi luot het gio/loi
        try {
            // submit (khong phai CompletableFuture) de cancel(true) ngat duoc luong ao khi het gio.
            Set<ToolGroups.Nhom> nhom = ToolGroups.parse(cls.nhom());
            call = LLM_POOL.submit(() -> loop(msgs, turn, usage, streaming ? l : null, nhom));
            LoopResult r = call.get(Math.max(0, deadline - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
            ChatResponse resp = r.last();
            reply = resp == null || resp.getResult() == null || resp.hasToolCalls() ? null : resp.getResult().getOutput().getText();
            if (r.model() != null) modelDung = r.model();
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
        String id = conversations.appendExchange(conv.id(), message, reply, logs, cards, null, modelDung, tin, tout,
                System.currentTimeMillis() - t0, ban);
        List<String> used = logs.stream().map(ToolCallLog::name).distinct().toList();
        ChatReply out = new ChatReply(conv.id(), ban ? null : id, reply, cards, List.copyOf(turn.citations()), used, false, guard.usage(u.userId(), quota), ban ? null : modelDung);
        if (ban) l.onError(503, BAN);
        else l.onDone(out);
        return out;
    }

    /** Cau tu choi / chua cau hinh: mot delta toan van roi done. */
    private static ChatReply done(TurnListener l, ChatReply reply) {
        l.onDelta(reply.reply());
        l.onDone(reply);
        return reply;
    }

    /** Handle preset mobile prompts deterministically so they cannot drift into an unrelated topic. */
    private ChatReply localPresetFallback(String conversationId, String message, RequestUser user, Quota quota) {
        if (laCauHoiDoanhThu(message)) {
            if (!catalog.allowedNames(user).contains("doanh_thu")) {
                String reply = "Bạn không có quyền xem báo cáo doanh thu.";
                String id = conversations.appendExchange(conversationId, message, reply, List.of(), List.of(),
                        "VUOT_QUYEN", "LOCAL_GUARD", null, null, 0, false);
                return new ChatReply(conversationId, id, reply, List.of(), List.of(), List.of(), true,
                        guard.usage(user.userId(), quota), null);
            }
            return localRevenueFallback(conversationId, message, user, quota);
        }

        long started = System.nanoTime();
        PresetQuestionService.Answer answer = presetQuestions.answer(message, user, catalog.allowedNames(user));
        long elapsed = (System.nanoTime() - started) / 1_000_000;
        if (answer == null) return null;
        if (answer.refused()) {
            String id = conversations.appendExchange(conversationId, message, answer.reply(), List.of(), List.of(),
                    "VUOT_QUYEN", "LOCAL_GUARD", null, null, 0, false);
            return new ChatReply(conversationId, id, answer.reply(), List.of(), List.of(), List.of(), true,
                    guard.usage(user.userId(), quota), null);
        }

        List<ToolCallLog> calls = List.of();
        List<String> used = List.of();
        if (answer.toolName() != null) {
            calls = List.of(new ToolCallLog(answer.toolName(), answer.argsJson(), answer.reply(), elapsed, answer.status()));
            used = List.of(answer.toolName());
        }
        String modelName = answer.toolName() == null ? "LOCAL_PRESET" : "LOCAL_TOOL";
        String id = conversations.appendExchange(conversationId, message, answer.reply(), calls, List.of(), null,
                modelName, null, null, elapsed, false);
        return new ChatReply(conversationId, id, answer.reply(), List.of(), List.of(), used, false,
                guard.usage(user.userId(), quota), null);
    }

    /**
     * Fallback không cần LLM: câu hỏi doanh thu đi qua tool có kiểm tra quyền; câu hỏi khác tra kho nội quy.
     */
    private ChatReply localFallback(String conversationId, String message, RequestUser user, Quota quota) {
        if (laCauHoiDoanhThu(message)) {
            if (!catalog.allowedNames(user).contains("doanh_thu")) {
                String reply = "Bạn không có quyền xem báo cáo doanh thu.";
                String id = conversations.appendExchange(conversationId, message, reply, List.of(), List.of(),
                        "VUOT_QUYEN", "LOCAL_GUARD", null, null, 0, false);
                return new ChatReply(conversationId, id, reply, List.of(), List.of(), List.of(), true,
                        guard.usage(user.userId(), quota), null);
            }
            return localRevenueFallback(conversationId, message, user, quota);
        }

        List<KnowledgeService.SearchHit> hits;
        try {
            hits = knowledge.search(message);
        } catch (RuntimeException e) {
            log.warn("Tra cuu kho tri thuc fallback loi: {}", e.toString());
            hits = List.of();
        }
        if (hits.isEmpty()) {
            conversations.appendExchange(conversationId, message, CHUA_CAU_HINH, List.of(), List.of(),
                    null, null, null, null, 0, true);
            return new ChatReply(conversationId, null, CHUA_CAU_HINH, List.of(), List.of(), List.of(), false,
                    guard.usage(user.userId(), quota), null);
        }
        String reply = "Theo kho tri thức nội bộ:\n\n" + hits.stream()
                .map(h -> "**" + h.headingPath() + "**\n" + h.content())
                .collect(java.util.stream.Collectors.joining("\n\n"))
                + "\n\nThông tin trên được lấy từ nội quy đã nạp. Các nghiệp vụ cần dữ liệu trực tiếp "
                + "(hóa đơn, yêu cầu, khách...) cần cấu hình dịch vụ AI đầy đủ.";
        List<Citation> citations = hits.stream().map(h -> new Citation(h.headingPath(), h.score())).toList();
        String id = conversations.appendExchange(conversationId, message, reply, List.of(), List.of(), null,
                "LOCAL_KNOWLEDGE", null, null, 0, false);
        return new ChatReply(conversationId, id, reply, List.of(), citations, List.of(), false,
                guard.usage(user.userId(), quota), null);
    }

    /**
     * Câu hỏi doanh thu có thể lấy dữ liệu trực tiếp mà không cần LLM. Vẫn gọi Gateway bằng bearer đã xác minh,
     * và chỉ mở đường này cho người dùng được ToolCatalog cấp tool doanh_thu.
     */
    private ChatReply localRevenueFallback(String conversationId, String message, RequestUser user, Quota quota) {
        String period = kyDoanhThu(message);
        String args = period == null ? "{}" : "{\"period\":\"" + period + "\"}";
        long started = System.nanoTime();
        String reply;
        String status = "OK";
        try {
            var uri = GatewayClient.uri("/api/v1/billing/invoices/summary", "period", period);
            var summary = gateway.get(user, uri);
            if (!laTongHopDoanhThu(summary)) throw new IllegalStateException("Billing summary response is incomplete");
            String ky = period == null ? "toàn thời gian" : "kỳ " + period;
            NumberFormat number = NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN"));
            reply = "Doanh thu " + ky + ":\n"
                    + "- Tổng phát hành: " + number.format(summary.path("billedAmount").asLong()) + " đ\n"
                    + "- Đã thu: " + number.format(summary.path("collectedAmount").asLong()) + " đ\n"
                    + "- Còn phải thu: " + number.format(summary.path("outstandingAmount").asLong()) + " đ\n"
                    + "- Hóa đơn: " + summary.path("totalInvoices").asLong()
                    + " (đã thanh toán " + summary.path("paidInvoices").asLong()
                    + ", chưa thanh toán " + summary.path("unpaidInvoices").asLong()
                    + ", đang xử lý " + summary.path("processingInvoices").asLong()
                    + ", quá hạn " + summary.path("overdueInvoices").asLong()
                    + ", đã hủy " + summary.path("cancelledInvoices").asLong() + ").";
        } catch (GatewayCallException e) {
            status = "LOI";
            reply = e.status() == HttpStatus.FORBIDDEN.value()
                    ? "Bạn không có quyền xem báo cáo doanh thu."
                    : "Chưa lấy được số liệu doanh thu từ hệ thống. Vui lòng thử lại sau.";
        } catch (RuntimeException e) {
            status = "LOI";
            log.warn("Không lấy được báo cáo doanh thu khi LLM chưa cấu hình: {}", e.toString());
            reply = "Chưa lấy được số liệu doanh thu từ hệ thống. Vui lòng thử lại sau.";
        }

        long elapsed = (System.nanoTime() - started) / 1_000_000;
        ToolCallLog call = new ToolCallLog("doanh_thu", args, reply, elapsed, status);
        String id = conversations.appendExchange(conversationId, message, reply, List.of(call), List.of(), null,
                "LOCAL_TOOL", null, null, elapsed, false);
        return new ChatReply(conversationId, id, reply, List.of(), List.of(), List.of("doanh_thu"), false,
                guard.usage(user.userId(), quota), null);
    }

    private static boolean laTongHopDoanhThu(com.fasterxml.jackson.databind.JsonNode node) {
        return List.of("totalInvoices", "paidInvoices", "unpaidInvoices", "processingInvoices", "overdueInvoices",
                        "cancelledInvoices", "billedAmount", "collectedAmount", "outstandingAmount")
                .stream().allMatch(field -> node.path(field).isIntegralNumber());
    }

    public static boolean laCauHoiDoanhThu(String message) {
        String q = boDauThanh(message);
        return q.contains("doanh thu") || q.contains("thu phi") || q.contains("tong thu")
                || q.contains("so tien da thu") || q.contains("tien thu duoc");
    }

    public static String kyDoanhThu(String message) {
        String q = boDauThanh(message);
        Matcher matcher = BILLING_PERIOD.matcher(q);
        if (matcher.find()) return matcher.group(1) + "-" + matcher.group(2);
        Matcher monthFirst = BILLING_PERIOD_MONTH_FIRST.matcher(q);
        if (monthFirst.find()) {
            return YearMonth.of(Integer.parseInt(monthFirst.group(2)), Integer.parseInt(monthFirst.group(1))).toString();
        }
        if (q.matches(".*\\b(?:ky|thang)\\s+(?:nay|hien tai)\\b.*")) {
            return YearMonth.now(VN).toString();
        }
        return null;
    }

    private static String boDauThanh(String value) {
        return Normalizer.normalize(value == null ? "" : value.replace('đ', 'd').replace('Đ', 'D'), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    /**
     * Vong tool do CODE dieu khien (tat vong noi bo cua Spring AI, von khong gioi han so lan goi LLM):
     * toi da maxToolCalls vong chay tool, them mot lan cuoi KHONG tool neu het vong ma LLM van xin tool,
     * nen moi luot goi LLM toi da maxToolCalls + 2 lan. Dung som khi luot da het gio; lan cuoi loi → BAN.
     */
    private LoopResult loop(List<Message> msgs, TurnContext turn, Usage usage, TurnListener stream, Set<ToolGroups.Nhom> nhom) {
        var tools = catalog.callbacksFor(turn.user(), nhom);
        log.info("Nhom tool {} -> nap {} tool", nhom, tools.size());
        // Stream: OpenAiChatOptions de bat stream_options.include_usage (van dem token).
        // Luon OpenAiChatOptions de doi duoc model khi qua tai (LlmFallback); stream thi bat include_usage.
        OpenAiChatOptions opts = OpenAiChatOptions.builder()
                .toolCallbacks(tools)
                .toolContext(Map.of(ToolSupport.CONTEXT_KEY, turn))
                .internalToolExecutionEnabled(false)
                .streamUsage(stream != null)
                .build();
        String[] dangDung = {null};
        Prompt prompt = new Prompt(msgs, opts);
        ChatResponse resp = ask(prompt, stream, turn, dangDung);
        usage.add(resp);
        for (int vong = 0; resp != null && resp.hasToolCalls(); vong++) {
            if (turn.isCancelled() || vong >= props.maxToolCalls()) {
                log.warn("Dung vong tool sau {} vong (het gio: {})", vong, turn.isCancelled());
                break;
            }
            if (stream != null) resp.getResult().getOutput().getToolCalls().forEach(c -> stream.onTool(c.name()));
            ToolExecutionResult r = toolCalling.executeToolCalls(prompt, resp);
            if (turn.isCancelled()) break;
            prompt = new Prompt(r.conversationHistory(), opts);
            resp = ask(prompt, stream, turn, dangDung);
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
                    .toolChoice("none").streamUsage(stream != null).build();
            resp = ask(new Prompt(cuoi, khongTool), stream, turn, dangDung);
            usage.add(resp);
        }
        return new LoopResult(resp, usage, dangDung[0]);
    }

    /**
     * Goi LLM, qua tai thi doi model theo LlmFallback: bat dau tu model vua chay duoc trong luot. Stream da day
     * chu cho nguoi dung thi KHONG doi (tranh lap doan dau), nem loi nhu cu. Het gio luot thi dung.
     */
    private ChatResponse ask(Prompt prompt, TurnListener stream, TurnContext turn, String[] dangDung) {
        RuntimeException loi = null;
        for (String m : fallback.thuTu(dangDung[0])) {
            if (turn.isCancelled() || Thread.currentThread().isInterrupted()) break;
            boolean[] daDay = {false};
            try {
                OpenAiChatOptions o = (OpenAiChatOptions) prompt.getOptions().copy();
                o.setModel(m);
                ChatResponse r = askMot(new Prompt(prompt.getInstructions(), o), stream, daDay);
                fallback.thanhCong(m);
                if (!m.equals(dangDung[0]) && !m.equals(fallback.chinh())) log.warn("Luot dung model du phong {}", m);
                dangDung[0] = m;
                return r;
            } catch (RuntimeException e) {
                loi = e;
                if (daDay[0] || !LlmFallback.nenDoiModel(e)) throw e;
                fallback.loi(m);
                log.warn("Model {} loi ({}), thu model khac", m, LlmFallback.tomTat(e));
            }
        }
        throw loi != null ? loi : new IllegalStateException("Luot da het gio, khong goi LLM");
    }

    /** {@code stream == null}: call() nhu cu; nguoc lai stream, day tung doan chu va gop lai thanh mot phan hoi. */
    private ChatResponse askMot(Prompt prompt, TurnListener stream, boolean[] daDay) {
        if (stream == null) return chatModel.call(prompt);
        StringBuilder text = new StringBuilder();
        List<AssistantMessage.ToolCall> calls = new ArrayList<>();
        Integer[] tokens = {null, null};
        // blockLast: bi ngat (het gio, cancel(true)) thi huy subscription → dong ket noi LLM.
        chatModel.stream(prompt).doOnNext(r -> {
            for (Generation g : r.getResults()) {
                if (g.getOutput() == null) continue;
                String t = g.getOutput().getText();
                if (t != null && !t.isEmpty()) {
                    daDay[0] = true;
                    text.append(t);
                    stream.onDelta(t);
                }
                calls.addAll(g.getOutput().getToolCalls());
            }
            // include_usage: usage nam o chunk cuoi (choices rong); chunk khac usage rong/0 → giu ban cuoi khac 0.
            var meta = r.getMetadata();
            if (meta != null && meta.getUsage() != null) {
                var us = meta.getUsage();
                int total = (us.getPromptTokens() == null ? 0 : us.getPromptTokens())
                        + (us.getCompletionTokens() == null ? 0 : us.getCompletionTokens());
                if (total > 0) {
                    tokens[0] = us.getPromptTokens();
                    tokens[1] = us.getCompletionTokens();
                }
            }
        }).blockLast();
        AssistantMessage msg = AssistantMessage.builder().content(text.toString()).toolCalls(calls).build();
        var meta = tokens[0] == null && tokens[1] == null ? ChatResponseMetadata.builder().build()
                : ChatResponseMetadata.builder().usage(new DefaultUsage(tokens[0], tokens[1])).build();
        return new ChatResponse(List.of(new Generation(msg)), meta);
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
