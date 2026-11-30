package vn.edu.srp.agent.controller;

import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.agent.config.QuotaProperties;
import vn.edu.srp.agent.config.QuotaProperties.Quota;
import vn.edu.srp.agent.client.AiAccessChecker;
import vn.edu.srp.agent.exception.GatewayCallException;
import vn.edu.srp.agent.client.GatewayClient;
import vn.edu.srp.agent.exception.AgentException;
import vn.edu.srp.agent.dto.RequestUser;
import vn.edu.srp.agent.service.AbuseGuard;
import vn.edu.srp.agent.dto.QuotaUsage;

/**
 * Muc dung tro ly AI hom nay cua mot tai khoan. Gateway da chan /agent/admin/** cho ADMIN; kiem them o day.
 * Vai tro + ghi de lay tu identity bang token cua admin (khong tin tham so tu FE).
 */
@RestController
public class AdminUsageController {

    public record UsageView(UUID userId, String date, long messagesToday, long tokensToday, int messageLimit,
                            int tokenLimit, String limitSource, int per5MinLimit) {}

    private final AiAccessChecker access;
    private final GatewayClient gateway;
    private final AbuseGuard guard;
    private final QuotaProperties quotas;

    public AdminUsageController(AiAccessChecker access, GatewayClient gateway, AbuseGuard guard, QuotaProperties quotas) {
        this.access = access;
        this.gateway = gateway;
        this.guard = guard;
        this.quotas = quotas;
    }

    @GetMapping("/admin/usage")
    UsageView usage(@RequestParam UUID userId, HttpServletRequest req) {
        RequestUser h = RequestUser.from(req);
        RequestUser admin = h.verified(access.me(h));
        if (!admin.hasRole("ADMIN")) throw new AgentException(HttpStatus.FORBIDDEN, "Chỉ quản trị viên.");
        JsonNode user;
        try {
            user = gateway.get(admin, "/api/v1/identity/users/" + userId);
        } catch (GatewayCallException e) {
            if (e.status() == 404) throw new AgentException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản.");
            throw e;
        }
        Quota q = quotas.effective(AiAccessChecker.roles(user.path("roles")),
                AiAccessChecker.soDuong(user.path("aiDailyMessageLimit")), AiAccessChecker.soDuong(user.path("aiDailyTokenLimit")));
        QuotaUsage u = guard.usage(userId, q);
        return new UsageView(userId, AbuseGuard.today(), u.messagesToday(), u.tokensToday(), q.perDay(), q.tokensPerDay(),
                q.source(), q.per5Min());
    }
}
