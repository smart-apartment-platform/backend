package vn.edu.srp.agent.action;

import java.util.Optional;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import vn.edu.srp.agent.gateway.GatewayCallException;
import vn.edu.srp.agent.gateway.AiAccessChecker;
import vn.edu.srp.agent.gateway.GatewayClient;
import vn.edu.srp.agent.web.AgentException;
import vn.edu.srp.agent.web.RequestUser;

@Service
public class ActionService {

    public record ActionResult(boolean ok, String message, JsonNode data) {}

    private final PendingActionStore store;
    private final GatewayClient gw;
    private final AiAccessChecker access;
    private final Optional<ActionResultSink> conversations;

    public ActionService(PendingActionStore store, GatewayClient gw, AiAccessChecker access,
                         Optional<ActionResultSink> conversations) {
        this.store = store;
        this.gw = gw;
        this.access = access;
        this.conversations = conversations;
    }

    public ActionResult confirm(RequestUser u, String id) {
        // Admin khoa AI thi the con han cung khong xac nhan duoc nua.
        access.requireEnabled(u);
        PendingAction a = store.peek(id).orElseThrow(() -> new AgentException(HttpStatus.GONE, "Thẻ đã hết hạn hoặc đã được xử lý. Hãy nhắn lại."));
        if (!a.userId().equals(u.userId())) throw new AgentException(HttpStatus.FORBIDDEN, "Thẻ này không phải của bạn.");
        a = store.take(id).orElseThrow(() -> new AgentException(HttpStatus.GONE, "Thẻ đã hết hạn hoặc đã được xử lý. Hãy nhắn lại."));
        ActionResult r;
        try {
            JsonNode data = gw.send(u, HttpMethod.valueOf(a.method()), a.path(), a.body());
            r = new ActionResult(true, "Đã thực hiện: " + a.tieuDe() + ".", data);
        } catch (GatewayCallException e) {
            String why = lyDo(e);
            r = new ActionResult(false, "Chưa thực hiện được " + a.tieuDe().toLowerCase() + ": " + why + ".", null);
        }
        final ActionResult kq = r;
        final String conv = a.conversationId();
        conversations.ifPresent(c -> c.append(conv, u.userId(), kq.message()));
        return r;
    }

    public void cancel(RequestUser u, String id) {
        access.requireEnabled(u);
        PendingAction a = store.peek(id).orElseThrow(() -> new AgentException(HttpStatus.GONE, "Thẻ đã hết hạn hoặc đã được xử lý."));
        if (!a.userId().equals(u.userId())) throw new AgentException(HttpStatus.FORBIDDEN, "Thẻ này không phải của bạn.");
        // GETDEL nguyen tu: neu xac nhan vua lay the truoc thi khong duoc ghi "Da huy" cho thao tac da thuc hien.
        if (store.take(id).isEmpty()) throw new AgentException(HttpStatus.GONE, "Thẻ đã hết hạn hoặc đã được xử lý.");
        conversations.ifPresent(c -> c.append(a.conversationId(), u.userId(), "Đã hủy: " + a.tieuDe() + "."));
    }

    /** Ly do cho nguoi dung: chi dung detail ProblemDetail cua 4xx; khong lo body tho/loi noi bo. */
    private static String lyDo(GatewayCallException e) {
        if (e.status() == 401) return "phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại";
        if (e.status() == 403) return "bạn không có quyền thực hiện thao tác này";
        if (e.status() >= 500) return "hệ thống đang bận, thử lại sau";
        return e.detail() == null || e.detail().isBlank() ? "yêu cầu chưa hợp lệ" : e.detail();
    }
}
