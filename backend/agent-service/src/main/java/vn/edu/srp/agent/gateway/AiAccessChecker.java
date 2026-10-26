package vn.edu.srp.agent.gateway;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import vn.edu.srp.agent.web.AgentException;
import vn.edu.srp.agent.web.RequestUser;

/** Hoi /auth/me moi luot chat: admin khoa AI la co hieu luc NGAY, khong cho token het han. */
@Component
public class AiAccessChecker {

    private final GatewayClient gateway;

    public AiAccessChecker(GatewayClient gateway) { this.gateway = gateway; }

    /** Thong tin nguoi dung hien tai, KHONG kiem co khoa AI (admin nap kho tri thuc dung cai nay). */
    public MeInfo me(RequestUser u) {
        var me = gateway.get(u, "/api/v1/identity/auth/me");
        return new MeInfo(UUID.fromString(me.path("userId").asText()), me.path("username").asText(),
                me.path("fullName").asText(""), me.path("aiAgentEnabled").asBoolean(true));
    }

    public MeInfo requireEnabled(RequestUser u) {
        var info = me(u);
        if (!info.aiAgentEnabled()) {
            throw new AgentException(HttpStatus.FORBIDDEN, "Tài khoản của bạn đã bị khóa trợ lý AI.");
        }
        return info;
    }
}
