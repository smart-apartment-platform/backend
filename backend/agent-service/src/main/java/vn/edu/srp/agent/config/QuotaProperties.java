package vn.edu.srp.agent.config;

import java.util.Set;
import java.util.function.Function;

import org.springframework.boot.context.properties.ConfigurationProperties;
import vn.edu.srp.agent.service.QuotaDefaultsService;

/**
 * Han muc tro ly AI theo vai tro (srp.agent.quota.*). Nhan vien = co bat ky vai tro nao khac RESIDENT
 * (vua cu dan vua nhan vien → han muc nhan vien). Ghi de theo tai khoan chi ap cho tin/ngay va token/ngay.
 * Gia tri trong yml la mac dinh goc; {@code QuotaDefaultsService} gan {@link #setDefaultsResolver} de dong
 * trong DB (neu co) thang yml — moi noi goi {@link #effective} deu dung mac dinh moi.
 */
@ConfigurationProperties(prefix = "srp.agent.quota")
public class QuotaProperties {

    public record Limits(int per5Min, int perDay, int tokensPerDay) {}

    /** Han muc hieu luc; {@code source} = ACCOUNT neu co it nhat mot ghi de, nguoc lai ROLE. */
    public record Quota(int per5Min, int perDay, int tokensPerDay, String source) {}

    private final Limits resident;
    private final Limits staff;
    private volatile Function<Boolean, Limits> defaultsResolver;

    public QuotaProperties(Limits resident, Limits staff) {
        this.resident = resident;
        this.staff = staff;
    }

    public Limits resident() { return resident; }

    public Limits staff() { return staff; }

    /** Mac dinh tu cau hinh (yml), khong tinh DB. */
    public Limits configured(boolean staffGroup) { return staffGroup ? staff : resident; }

    public void setDefaultsResolver(Function<Boolean, Limits> resolver) { this.defaultsResolver = resolver; }

    public Quota effective(Set<String> roles, Integer messageOverride, Integer tokenOverride) {
        boolean staffRole = roles.stream().anyMatch(r -> !"RESIDENT".equals(r));
        Function<Boolean, Limits> r = defaultsResolver;
        Limits l = r != null ? r.apply(staffRole) : configured(staffRole);
        boolean account = messageOverride != null || tokenOverride != null;
        return new Quota(l.per5Min(), messageOverride != null ? messageOverride : l.perDay(),
                tokenOverride != null ? tokenOverride : l.tokensPerDay(), account ? "ACCOUNT" : "ROLE");
    }
}
