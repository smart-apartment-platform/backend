package vn.edu.srp.agent.config;

import java.util.Set;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Han muc tro ly AI theo vai tro (srp.agent.quota.*). Nhan vien = co bat ky vai tro nao khac RESIDENT
 * (vua cu dan vua nhan vien → han muc nhan vien). Ghi de theo tai khoan chi ap cho tin/ngay va token/ngay.
 */
@ConfigurationProperties(prefix = "srp.agent.quota")
public record QuotaProperties(Limits resident, Limits staff) {

    public record Limits(int per5Min, int perDay, int tokensPerDay) {}

    /** Han muc hieu luc; {@code source} = ACCOUNT neu co it nhat mot ghi de, nguoc lai ROLE. */
    public record Quota(int per5Min, int perDay, int tokensPerDay, String source) {}

    public Quota effective(Set<String> roles, Integer messageOverride, Integer tokenOverride) {
        boolean staffRole = roles.stream().anyMatch(r -> !"RESIDENT".equals(r));
        Limits l = staffRole ? staff : resident;
        boolean account = messageOverride != null || tokenOverride != null;
        return new Quota(l.per5Min(), messageOverride != null ? messageOverride : l.perDay(),
                tokenOverride != null ? tokenOverride : l.tokensPerDay(), account ? "ACCOUNT" : "ROLE");
    }
}
