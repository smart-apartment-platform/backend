package vn.edu.srp.agent.service;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import vn.edu.srp.agent.exception.GatewayCallException;
import vn.edu.srp.agent.client.AiAccessChecker;
import vn.edu.srp.agent.client.GatewayClient;
import vn.edu.srp.agent.exception.AgentException;
import vn.edu.srp.agent.dto.RequestUser;
import vn.edu.srp.agent.entity.PendingAction;
import vn.edu.srp.agent.repository.ConversationStore;
import vn.edu.srp.agent.repository.PendingActionStore;

@Service
public class ActionService {

    public record ActionResult(boolean ok, String message, JsonNode data) {}

    private final PendingActionStore store;
    private final GatewayClient gw;
    private final AiAccessChecker access;
    private final ConversationStore conversations;

    public ActionService(PendingActionStore store, GatewayClient gw, AiAccessChecker access,
                         ConversationStore conversations) {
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
        ActionResult r = a.loat() == null || a.loat().isEmpty() ? motLenh(u, a) : nhieuLenh(u, a);
        conversations.appendActionResult(a.conversationId(), u.userId(), r.message());
        return r;
    }

    private ActionResult motLenh(RequestUser u, PendingAction a) {
        try {
            JsonNode data = gw.send(u, HttpMethod.valueOf(a.method()), a.path(), a.body(), a.id());
            return new ActionResult(true, "Đã thực hiện: " + a.tieuDe() + ".", data);
        } catch (GatewayCallException e) {
            return new ActionResult(false, "Chưa thực hiện được " + a.tieuDe().toLowerCase() + ": " + lyDo(e) + ".", null);
        }
    }

    /** The gom: goi lan luot, dong loi khong chan dong sau; 401/403 thi dung luon (cac dong sau cung se loi). */
    private ActionResult nhieuLenh(RequestUser u, PendingAction a) {
        List<PendingAction.Goi> lenh = a.loat();
        List<String> loi = new ArrayList<>();
        int ok = 0;
        for (int i = 0; i < lenh.size(); i++) {
            PendingAction.Goi g = lenh.get(i);
            try {
                gw.send(u, HttpMethod.valueOf(g.method()), g.path(), g.body(), a.id() + "-" + i);
                ok++;
            } catch (GatewayCallException e) {
                loi.add(g.moTa() + ": " + lyDo(e));
                if (e.status() == 401 || e.status() == 403) {
                    int conLai = lenh.size() - i - 1;
                    if (conLai > 0) loi.add(conLai + " thao tác còn lại chưa chạy");
                    break;
                }
            }
        }
        if (loi.isEmpty()) return new ActionResult(true, "Đã thực hiện: " + a.tieuDe() + " (" + ok + " thao tác).", null);
        String msg = (ok == 0 ? "Chưa thực hiện được " + a.tieuDe().toLowerCase()
                : "Đã thực hiện một phần " + a.tieuDe().toLowerCase() + ": " + ok + "/" + lenh.size() + " thành công")
                + ". Lỗi: " + String.join("; ", loi) + ".";
        return new ActionResult(false, msg, null);
    }

    public void cancel(RequestUser u, String id) {
        access.requireEnabled(u);
        PendingAction a = store.peek(id).orElseThrow(() -> new AgentException(HttpStatus.GONE, "Thẻ đã hết hạn hoặc đã được xử lý."));
        if (!a.userId().equals(u.userId())) throw new AgentException(HttpStatus.FORBIDDEN, "Thẻ này không phải của bạn.");
        // GETDEL nguyen tu: neu xac nhan vua lay the truoc thi khong duoc ghi "Da huy" cho thao tac da thuc hien.
        if (store.take(id).isEmpty()) throw new AgentException(HttpStatus.GONE, "Thẻ đã hết hạn hoặc đã được xử lý.");
        conversations.appendActionResult(a.conversationId(), u.userId(), "Đã hủy: " + a.tieuDe() + ".");
    }

    /** Ly do cho nguoi dung: chi dung detail ProblemDetail cua 4xx; khong lo body tho/loi noi bo. */
    private static String lyDo(GatewayCallException e) {
        if (e.status() == 401) return "phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại";
        // ShiftGuardFilter: bao ve ngoai ca bi khoa ghi — the soan trong ca, het ca moi bam Xac nhan.
        if (e.status() == 403 && e.detail() != null && e.detail().contains("ca truc")) return "bạn đang ngoài ca trực, chỉ xem được";
        if (e.status() == 403) return "bạn không có quyền thực hiện thao tác này";
        if (e.status() >= 500) return "hệ thống đang bận, thử lại sau";
        return e.detail() == null || e.detail().isBlank() ? "yêu cầu chưa hợp lệ" : e.detail();
    }
}
