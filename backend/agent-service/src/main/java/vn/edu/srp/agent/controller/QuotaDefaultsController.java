package vn.edu.srp.agent.controller;

import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.agent.config.QuotaProperties.Limits;
import vn.edu.srp.agent.client.AiAccessChecker;
import vn.edu.srp.agent.dto.MeInfo;
import vn.edu.srp.agent.service.QuotaDefaultsService.Entry;
import vn.edu.srp.agent.exception.AgentException;
import vn.edu.srp.agent.dto.RequestUser;
import vn.edu.srp.agent.service.QuotaDefaultsService;
import vn.edu.srp.agent.config.QuotaProperties;

/** Han muc mac dinh theo vai tro. Gateway da chan /agent/admin/** cho ADMIN; kiem them danh tinh o day. */
@RestController
public class QuotaDefaultsController {

    static final String LOI = "Hạn mức phải là số nguyên dương, không quá 1.000.000.000.";

    private final QuotaDefaultsService service;
    private final AiAccessChecker access;

    public QuotaDefaultsController(QuotaDefaultsService service, AiAccessChecker access) {
        this.service = service;
        this.access = access;
    }

    @GetMapping("/admin/quota-defaults")
    Map<String, Entry> get(HttpServletRequest req) {
        admin(req);
        return service.all();
    }

    @PutMapping("/admin/quota-defaults")
    Map<String, Entry> put(@RequestBody JsonNode body, HttpServletRequest req) {
        MeInfo me = admin(req);
        if (body == null || !body.isObject()) throw new AgentException(HttpStatus.BAD_REQUEST, LOI);
        Map<String, Limits> changes = new LinkedHashMap<>();
        for (String group : new String[] {QuotaDefaultsService.RESIDENT, QuotaDefaultsService.STAFF}) {
            JsonNode g = body.get(group);
            if (g == null || g.isNull()) continue;
            if (!g.isObject()) throw new AgentException(HttpStatus.BAD_REQUEST, LOI);
            changes.put(group, new Limits(so(g, "per5Min"), so(g, "dailyMessages"), so(g, "dailyTokens")));
        }
        body.fieldNames().forEachRemaining(f -> {
            if (!changes.containsKey(f) && !body.get(f).isNull()) throw new AgentException(HttpStatus.BAD_REQUEST, "Nhóm không hợp lệ: " + f + ".");
        });
        return service.save(changes, me.username());
    }

    private static int so(JsonNode g, String field) {
        JsonNode n = g.get(field);
        if (n == null || !n.isIntegralNumber() || !n.canConvertToInt() || n.asInt() < 1 || n.asInt() > QuotaDefaultsService.MAX) {
            throw new AgentException(HttpStatus.BAD_REQUEST, LOI);
        }
        return n.asInt();
    }

    private MeInfo admin(HttpServletRequest req) {
        RequestUser h = RequestUser.from(req);
        MeInfo me = access.me(h);
        if (!h.verified(me).hasRole("ADMIN")) throw new AgentException(HttpStatus.FORBIDDEN, "Chỉ quản trị viên.");
        return me;
    }
}
