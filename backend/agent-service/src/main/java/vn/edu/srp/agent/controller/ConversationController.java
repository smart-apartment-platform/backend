package vn.edu.srp.agent.controller;

import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.agent.client.AiAccessChecker;
import vn.edu.srp.agent.dto.RequestUser;
import vn.edu.srp.agent.entity.ConversationDoc;
import vn.edu.srp.agent.repository.ConversationStore;

@RestController
public class ConversationController {

    private final ConversationStore store;
    private final AiAccessChecker access;

    public ConversationController(ConversationStore store, AiAccessChecker access) {
        this.store = store;
        this.access = access;
    }

    @GetMapping("/conversations")
    List<ConversationDoc> mine(HttpServletRequest req) {
        return store.mine(access.me(RequestUser.from(req)).userId());
    }

    @GetMapping("/conversations/{id}")
    Map<String, Object> detail(@PathVariable String id, HttpServletRequest req) {
        return store.detail(id, access.me(RequestUser.from(req)).userId());
    }
}
