package vn.edu.srp.agent.tools;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import vn.edu.srp.agent.dto.ActionCard;
import vn.edu.srp.agent.dto.Citation;
import vn.edu.srp.agent.dto.RequestUser;
import vn.edu.srp.agent.dto.ToolCallLog;

/** Trang thai MOT luot chat, truyen vao tool qua ToolContext (khong gui cho LLM). */
public class TurnContext {
    private final RequestUser user;
    private final String conversationId;
    /** Thoi diem bat dau luot: the soan cung luot cung ton tai, the luot moi hon huy the luot cu hon. */
    private final long startedAt = System.currentTimeMillis();
    private final int maxCalls;
    private final AtomicInteger calls = new AtomicInteger();
    private final List<ToolCallLog> logs = Collections.synchronizedList(new ArrayList<>());
    private final List<ActionCard> cards = Collections.synchronizedList(new ArrayList<>());
    private final List<Citation> citations = Collections.synchronizedList(new ArrayList<>());
    /** Dat khi luot da het gio va da tra loi nguoi dung: tool khong duoc chay tiep. */
    private volatile boolean cancelled;

    public TurnContext(RequestUser user, String conversationId, int maxCalls) {
        this.user = user;
        this.conversationId = conversationId;
        this.maxCalls = maxCalls;
    }

    public RequestUser user() { return user; }
    public String conversationId() { return conversationId; }
    public long startedAt() { return startedAt; }
    public List<ToolCallLog> logs() { return logs; }
    public List<ActionCard> cards() { return cards; }
    public List<Citation> citations() { return citations; }

    public void cancel() { cancelled = true; }
    public boolean isCancelled() { return cancelled; }

    /** Tang dem; false neu da vuot gioi han so lan goi tool trong luot. */
    public boolean tryCount() { return calls.incrementAndGet() <= maxCalls; }
}
