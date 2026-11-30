package vn.edu.srp.agent.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.agent.client.AiAccessChecker;
import vn.edu.srp.agent.dto.RequestUser;
import vn.edu.srp.agent.repository.ConversationStore;

/** Nguoi dung danh gia 👍/👎 cau tra loi cua tro ly trong hoi thoai cua chinh minh. */
@RestController
public class FeedbackController {

    public record FeedbackRequest(String rating, String comment) {}

    private final ConversationStore store;
    private final AiAccessChecker access;

    public FeedbackController(ConversationStore store, AiAccessChecker access) {
        this.store = store;
        this.access = access;
    }

    @PostMapping("/messages/{messageId}/feedback")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void feedback(@PathVariable String messageId, @RequestBody FeedbackRequest body, HttpServletRequest req) {
        var me = access.me(RequestUser.from(req));
        store.setFeedback(messageId, me.userId(), body.rating(), body.comment());
    }
}
