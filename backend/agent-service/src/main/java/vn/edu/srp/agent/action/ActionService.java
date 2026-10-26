package vn.edu.srp.agent.action;

import java.util.Optional;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import vn.edu.srp.agent.gateway.GatewayCallException;
import vn.edu.srp.agent.gateway.GatewayClient;
import vn.edu.srp.agent.web.AgentException;
import vn.edu.srp.agent.web.RequestUser;

@Service
public class ActionService {

    public record ActionResult(boolean ok, String message, JsonNode data) {}

    private final PendingActionStore store;
    private final GatewayClient gw;
    private final Optional<ActionResultSink> conversations;

    public ActionService(PendingActionStore store, GatewayClient gw, Optional<ActionResultSink> conversations) {
        this.store = store;
        this.gw = gw;
        this.conversations = conversations;
    }

    public ActionResult confirm(RequestUser u, String id) {
        PendingAction a = store.peek(id).orElseThrow(() -> new AgentException(HttpStatus.GONE, "Thẻ đã hết hạn hoặc đã được xử lý. Hãy nhắn lại."));
        if (!a.userId().equals(u.userId())) throw new AgentException(HttpStatus.FORBIDDEN, "Thẻ này không phải của bạn.");
        a = store.take(id).orElseThrow(() -> new AgentException(HttpStatus.GONE, "Thẻ đã hết hạn hoặc đã được xử lý. Hãy nhắn lại."));
        ActionResult r;
        try {
            JsonNode data = gw.send(u, HttpMethod.valueOf(a.method()), a.path(), a.body());
            r = new ActionResult(true, "Đã thực hiện: " + a.tieuDe() + ".", data);
        } catch (GatewayCallException e) {
            String why = e.status() == 403 ? "bạn không có quyền thực hiện thao tác này" : e.detail();
            r = new ActionResult(false, "Chưa thực hiện được " + a.tieuDe().toLowerCase() + ": " + why + ".", null);
        }
        final ActionResult kq = r;
        final String conv = a.conversationId();
        conversations.ifPresent(c -> c.append(conv, u.userId(), kq.message()));
        return r;
    }

    public void cancel(RequestUser u, String id) {
        PendingAction a = store.peek(id).orElseThrow(() -> new AgentException(HttpStatus.GONE, "Thẻ đã hết hạn hoặc đã được xử lý."));
        if (!a.userId().equals(u.userId())) throw new AgentException(HttpStatus.FORBIDDEN, "Thẻ này không phải của bạn.");
        store.delete(id);
        conversations.ifPresent(c -> c.append(a.conversationId(), u.userId(), "Đã hủy: " + a.tieuDe() + "."));
    }
}
