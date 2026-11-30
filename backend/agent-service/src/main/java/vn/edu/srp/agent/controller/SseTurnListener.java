package vn.edu.srp.agent.controller;

import java.io.IOException;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import vn.edu.srp.agent.tools.ToolLabels;
import vn.edu.srp.agent.dto.ChatReply;
import vn.edu.srp.agent.service.TurnListener;

/**
 * Doi su kien luot chat thanh SSE. Dong bo vi luong vong LLM (delta/tool) va luong luot (done/error khi het gio)
 * co the gui cung luc; da dong (xong, loi, client ngat) thi bo qua moi su kien sau do.
 */
final class SseTurnListener implements TurnListener {

    private static final Logger log = LoggerFactory.getLogger(SseTurnListener.class);
    private final SseEmitter emitter;
    private boolean closed;

    SseTurnListener(SseEmitter emitter) {
        this.emitter = emitter;
        emitter.onCompletion(this::markClosed);
        emitter.onTimeout(this::markClosed);
        emitter.onError(e -> markClosed());
    }

    private synchronized void markClosed() { closed = true; }

    @Override public void onStart(String conversationId) { send("start", Map.of("conversationId", conversationId)); }

    @Override public void onTool(String name) { send("tool", Map.of("name", name, "label", ToolLabels.of(name))); }

    @Override public void onDelta(String text) {
        if (text != null && !text.isEmpty()) send("delta", Map.of("text", text));
    }

    @Override public void onDone(ChatReply reply) { finish("done", reply); }

    @Override public void onError(int status, String detail) { finish("error", Map.of("status", status, "detail", detail)); }

    private synchronized void finish(String name, Object data) {
        send(name, data);
        if (!closed) {
            closed = true;
            emitter.complete();
        }
    }

    private synchronized void send(String name, Object data) {
        if (closed) return;
        try {
            emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException e) {
            // Client da ngat: luot van chay xong va luu vao lich su, chi khong gui them.
            log.debug("Stream chat da dong: {}", e.toString());
            closed = true;
        }
    }
}
