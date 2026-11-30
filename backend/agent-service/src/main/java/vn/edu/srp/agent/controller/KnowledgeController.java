package vn.edu.srp.agent.controller;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import vn.edu.srp.agent.client.AiAccessChecker;
import vn.edu.srp.agent.dto.MeInfo;
import vn.edu.srp.agent.exception.AgentException;
import vn.edu.srp.agent.dto.RequestUser;
import vn.edu.srp.agent.service.KnowledgeService;

@RestController
public class KnowledgeController {

    private final KnowledgeService knowledge;
    private final AiAccessChecker me;

    public KnowledgeController(KnowledgeService knowledge, AiAccessChecker me) {
        this.knowledge = knowledge;
        this.me = me;
    }

    @PostMapping("/admin/knowledge")
    Map<String, Object> upload(@RequestParam("file") MultipartFile file, HttpServletRequest req) throws Exception {
        String username = admin(req).username();
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        if (!name.toLowerCase().endsWith(".md")) throw new AgentException(HttpStatus.BAD_REQUEST, "Chỉ nhận file .md.");
        if (file.getSize() > 1_048_576) throw new AgentException(HttpStatus.BAD_REQUEST, "File tối đa 1 MB.");
        return knowledge.replace(name, new String(file.getBytes(), StandardCharsets.UTF_8), username);
    }

    @GetMapping("/admin/knowledge")
    Map<String, Object> overview(HttpServletRequest req) {
        admin(req);
        return knowledge.overview();
    }

    @PostMapping("/admin/knowledge/search")
    List<KnowledgeService.SearchHit> search(@RequestBody Map<String, String> body, HttpServletRequest req) {
        admin(req);
        return knowledge.search(body.getOrDefault("q", ""));
    }

    private MeInfo admin(HttpServletRequest req) {
        RequestUser h = RequestUser.from(req);
        MeInfo info = me.me(h);
        if (!h.verified(info).hasRole("ADMIN")) throw new AgentException(HttpStatus.FORBIDDEN, "Chỉ quản trị viên.");
        return info;
    }
}
