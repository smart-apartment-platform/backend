package vn.edu.srp.agent.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import vn.edu.srp.agent.config.AgentProperties;
import vn.edu.srp.agent.dto.RequestUser;
import vn.edu.srp.agent.dto.ChatReply;
import vn.edu.srp.agent.dto.ChatRequest;
import vn.edu.srp.agent.service.ChatService;

@RestController
public class ChatController {

    private final ChatService service;
    private final AgentProperties props;

    public ChatController(ChatService service, AgentProperties props) {
        this.service = service;
        this.props = props;
    }

    @PostMapping("/chat")
    ChatReply chat(@Valid @RequestBody ChatRequest req, HttpServletRequest http) {
        return service.chat(RequestUser.from(http), req);
    }

    /** Kiem tra truoc luot loi → HTTP loi thuong (chua mo stream); sau do start/tool/delta…/done|error. */
    @PostMapping("/chat/stream")
    SseEmitter stream(@Valid @RequestBody ChatRequest req, HttpServletRequest http, HttpServletResponse res) {
        ChatService.Prepared p = service.prepare(RequestUser.from(http), req);
        // Ngan sach luot da tu dong luot; han emitter rong hon de khong cat truoc su kien done/error.
        res.setHeader("X-Accel-Buffering", "no");   // nginx khong dem stream
        res.setHeader("Cache-Control", "no-cache");
        SseEmitter emitter = new SseEmitter(props.timeoutSeconds() * 1000L + 10_000);
        service.stream(p, new SseTurnListener(emitter));
        return emitter;
    }
}
