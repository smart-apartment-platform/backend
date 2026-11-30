package vn.edu.srp.agent.dto;

import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import vn.edu.srp.agent.exception.AgentException;

/**
 * Nguoi dang chat, lay tu header gateway da kiem chu ky JWT. {@code bearer} la nguyen header
 * Authorization — tool dung no goi lai gateway nen moi luat phan quyen ap dung y nguyen cho AI.
 */
public record RequestUser(UUID userId, Set<String> roles, Set<String> perms, String bearer) {

    public static RequestUser from(HttpServletRequest req) {
        String id = req.getHeader("X-User-Id");
        String auth = req.getHeader("Authorization");
        if (id == null || id.isBlank() || auth == null || auth.isBlank()) {
            throw new AgentException(HttpStatus.UNAUTHORIZED, "Thiếu thông tin đăng nhập.");
        }
        return new RequestUser(UUID.fromString(id.trim()), tach(req.getHeader("X-Roles")),
                tach(req.getHeader("X-Perms")), auth.trim());
    }

    private static Set<String> tach(String csv) {
        if (csv == null || csv.isBlank()) return Set.of();
        return Arrays.stream(csv.split(",")).map(String::trim).filter(s -> !s.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * Nguoi dung hieu luc: userId (da khop) va vai tro/quyen lay tu /auth/me; header X-Roles/X-Perms bi bo
     * qua (goi thang cong 8085 co the gia mao). Chi giu bearer de goi lai gateway.
     */
    public RequestUser verified(MeInfo me) {
        return new RequestUser(me.userId(), me.roles(), me.perms(), bearer);
    }

    public boolean hasRole(String role) { return roles.contains(role); }

    public boolean hasPerm(String perm) { return perms.contains(perm); }
}
