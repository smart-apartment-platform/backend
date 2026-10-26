package vn.edu.srp.agent.tools;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import vn.edu.srp.agent.action.ActionCard;
import vn.edu.srp.agent.knowledge.Citation;
import vn.edu.srp.agent.web.RequestUser;

/** Trang thai MOT luot chat, truyen vao tool qua ToolContext (khong gui cho LLM). */
public class TurnContext {
    private final RequestUser user;
    private final String conversationId;
    /** Moi luot mot id: the soan cung luot cung ton tai, the luot sau huy the luot truoc. */
    private final String turnId = UUID.randomUUID().toString();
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
    public String turnId() { return turnId; }
    public List<ToolCallLog> logs() { return logs; }
    public List<ActionCard> cards() { return cards; }
    public List<Citation> citations() { return citations; }

    public void cancel() { cancelled = true; }
    public boolean isCancelled() { return cancelled; }

    /** Tang dem; false neu da vuot gioi han so lan goi tool trong luot. */
    public boolean tryCount() { return calls.incrementAndGet() <= maxCalls; }
}
