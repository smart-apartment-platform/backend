package vn.edu.srp.agent.chat;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.agent.web.RequestUser;

@RestController
public class ChatController {

    private final ChatService service;

    public ChatController(ChatService service) { this.service = service; }

    @PostMapping("/chat")
    ChatReply chat(@Valid @RequestBody ChatRequest req, HttpServletRequest http) {
        return service.chat(RequestUser.from(http), req);
    }
}
