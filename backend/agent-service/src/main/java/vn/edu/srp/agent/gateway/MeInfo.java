package vn.edu.srp.agent.gateway;

import java.util.UUID;

public record MeInfo(UUID userId, String username, String fullName, boolean aiAgentEnabled) {}
