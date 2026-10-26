package vn.edu.srp.agent.gateway;

import java.util.Set;
import java.util.UUID;

/** Tu /auth/me. {@code roles} da mo rong ADMIN → ADMIN,MANAGER,SECURITY nhu gateway (VaiTro.moRong). */
public record MeInfo(UUID userId, String username, String fullName, boolean aiAgentEnabled,
                     Set<String> roles, Set<String> perms) {}
