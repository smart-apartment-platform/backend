package vn.edu.srp.agent.conversation;

import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.agent.web.RequestUser;

@RestController
public class ConversationController {

    private final ConversationStore store;

    public ConversationController(ConversationStore store) { this.store = store; }

    @GetMapping("/conversations")
    List<ConversationDoc> mine(HttpServletRequest req) {
        return store.mine(RequestUser.from(req).userId());
    }

    @GetMapping("/conversations/{id}")
    Map<String, Object> detail(@PathVariable String id, HttpServletRequest req) {
        return store.detail(id, RequestUser.from(req).userId());
    }
}
