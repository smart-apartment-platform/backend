package vn.edu.srp.gateway.entity;

import java.time.Instant;
import java.util.List;

import org.springframework.data.annotation.Id;

/**
 * Mot dong nhat ky thao tac trong {@code srp_logs.audit_log} (#6 goi P1).
 * KHONG co body hay query — chi duong dan, ket qua va ai lam.
 */
public record AuditEntry(
        @Id String id,
        Instant at,
        String userId,
        String username,
        List<String> roles,
        List<String> perms,
        String method,
        String path,
        int status,
        long durationMs,
        String ip,
        String userAgent,
        String action) {

    public static final String COLLECTION = "audit_log";
}
