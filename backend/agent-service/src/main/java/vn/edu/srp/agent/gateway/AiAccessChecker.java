package vn.edu.srp.agent.gateway;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import vn.edu.srp.agent.web.AgentException;
import vn.edu.srp.agent.web.RequestUser;

/**
 * Hoi /auth/me moi request: admin khoa AI la co hieu luc NGAY, khong cho token het han. Dong thoi kiem
 * X-User-Id khop chu token — goi thang cong 8085 voi X-User-Id gia ma token cua nguoi khac thi 401.
 */
@Component
public class AiAccessChecker {

    private final GatewayClient gateway;

    public AiAccessChecker(GatewayClient gateway) { this.gateway = gateway; }

    /** Thong tin nguoi dung hien tai (da kiem khop X-User-Id), KHONG kiem co khoa AI. */
    public MeInfo me(RequestUser u) {
        var me = gateway.get(u, "/api/v1/identity/auth/me");
        UUID id;
        try {
            id = UUID.fromString(me.path("userId").asText());
        } catch (IllegalArgumentException e) {
            id = null;
        }
        if (id == null || !id.equals(u.userId())) {
            throw new AgentException(HttpStatus.UNAUTHORIZED, "Phiên đăng nhập không hợp lệ, vui lòng đăng nhập lại.");
        }
        return new MeInfo(id, me.path("username").asText(), me.path("fullName").asText(""),
                me.path("aiAgentEnabled").asBoolean(true));
    }

    public MeInfo requireEnabled(RequestUser u) {
        var info = me(u);
        if (!info.aiAgentEnabled()) {
            throw new AgentException(HttpStatus.FORBIDDEN, "Tài khoản của bạn đã bị khóa trợ lý AI.");
        }
        return info;
    }
}
