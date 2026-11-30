package vn.edu.srp.agent.client;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import vn.edu.srp.agent.exception.AgentException;
import vn.edu.srp.agent.dto.RequestUser;
import vn.edu.srp.agent.dto.MeInfo;

/**
 * Hoi /auth/me moi request: admin khoa AI la co hieu luc NGAY, khong cho token het han. Dong thoi kiem
 * X-User-Id khop chu token — goi thang cong 8085 voi X-User-Id gia ma token cua nguoi khac thi 401.
 */
@Component
public class AiAccessChecker {

    private final GatewayClient gateway;

    public AiAccessChecker(GatewayClient gateway) { this.gateway = gateway; }

    /**
     * Thong tin nguoi dung hien tai (da kiem khop X-User-Id), KHONG kiem co khoa AI. Vai tro/quyen lay tu
     * /auth/me (qua gateway, tu JWT), KHONG tu X-Roles/X-Perms — dung {@link RequestUser#verified}.
     */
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
                me.path("aiAgentEnabled").asBoolean(true), moRong(chuoi(me.path("roles"))), chuoi(me.path("permissions")),
                soDuong(me.path("aiDailyMessageLimit")), soDuong(me.path("aiDailyTokenLimit")));
    }

    /** Ghi de han muc: so nguyen ≥ 1, con lai (null, thieu, sai kieu) → null = theo vai tro. */
    public static Integer soDuong(JsonNode n) {
        return n.canConvertToInt() && n.isIntegralNumber() && n.asInt() >= 1 ? n.asInt() : null;
    }

    public static Set<String> roles(JsonNode arr) { return chuoi(arr); }

    private static Set<String> chuoi(JsonNode arr) {
        Set<String> out = new LinkedHashSet<>();
        if (arr.isArray()) arr.forEach(n -> { if (n.isTextual() && !n.asText().isBlank()) out.add(n.asText().trim()); });
        return out;
    }

    /** Giong api-gateway VaiTro.moRong: ADMIN kem MANAGER va SECURITY (khong kem RESIDENT). */
    static Set<String> moRong(Set<String> roles) {
        Set<String> out = new LinkedHashSet<>(roles);
        if (out.contains("ADMIN")) out.addAll(List.of("MANAGER", "SECURITY"));
        return Set.copyOf(out);
    }

    public MeInfo requireEnabled(RequestUser u) {
        var info = me(u);
        if (!info.aiAgentEnabled()) {
            throw new AgentException(HttpStatus.FORBIDDEN, "Tài khoản của bạn đã bị khóa trợ lý AI.");
        }
        return info;
    }
}
