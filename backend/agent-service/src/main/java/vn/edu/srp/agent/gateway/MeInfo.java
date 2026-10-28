package vn.edu.srp.agent.gateway;

import java.util.Set;
import java.util.UUID;

/**
 * Tu /auth/me. {@code roles} da mo rong ADMIN → ADMIN,MANAGER,SECURITY nhu gateway (VaiTro.moRong).
 * {@code aiDailyMessageLimit}/{@code aiDailyTokenLimit}: ghi de han muc theo tai khoan, null = theo vai tro.
 */
public record MeInfo(UUID userId, String username, String fullName, boolean aiAgentEnabled,
                     Set<String> roles, Set<String> perms, Integer aiDailyMessageLimit, Integer aiDailyTokenLimit) {

    public MeInfo(UUID userId, String username, String fullName, boolean aiAgentEnabled,
                  Set<String> roles, Set<String> perms) {
        this(userId, username, fullName, aiAgentEnabled, roles, perms, null, null);
    }
}
