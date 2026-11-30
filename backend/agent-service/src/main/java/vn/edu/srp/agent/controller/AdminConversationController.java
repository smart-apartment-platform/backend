package vn.edu.srp.agent.controller;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.agent.client.AiAccessChecker;
import vn.edu.srp.agent.exception.AgentException;
import vn.edu.srp.agent.dto.RequestUser;
import vn.edu.srp.agent.repository.ConversationStore;

/** Gateway da chan /agent/admin/** cho ADMIN; kiem them danh tinh (/auth/me) va X-Roles o day (bao ve hai lop). */
@RestController
public class AdminConversationController {

    private final ConversationStore store;
    private final AiAccessChecker access;

    public AdminConversationController(ConversationStore store, AiAccessChecker access) {
        this.store = store;
        this.access = access;
    }

    @GetMapping("/admin/conversations")
    Map<String, Object> list(@RequestParam(required = false) UUID userId, @RequestParam(required = false) String role,
                             @RequestParam(required = false) Boolean refused, @RequestParam(required = false) Instant from,
                             @RequestParam(required = false) Instant to, @RequestParam(defaultValue = "0") int page,
                             @RequestParam(defaultValue = "20") int size, @RequestParam(required = false) String feedback,
                             HttpServletRequest req) {
        admin(req);
        return store.adminList(userId, role, refused, from, to, page, size, feedback);
    }

    @GetMapping("/admin/conversations/{id}")
    Map<String, Object> detail(@PathVariable String id, HttpServletRequest req) {
        admin(req);
        return store.detail(id, null);
    }

    private void admin(HttpServletRequest req) {
        RequestUser h = RequestUser.from(req);
        RequestUser u = h.verified(access.me(h));
        if (!u.hasRole("ADMIN")) throw new AgentException(HttpStatus.FORBIDDEN, "Chỉ quản trị viên.");
    }
}
