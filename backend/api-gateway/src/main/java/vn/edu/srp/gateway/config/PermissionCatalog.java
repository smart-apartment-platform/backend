package vn.edu.srp.gateway.config;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.http.HttpMethod;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * Quyen chi tiet ADMIN cap them cho nhan vien (claim {@code perms} trong JWT). Ma PHAI giong het
 * enum Permission o identity-service va src/auth/quyen.ts o frontend.
 *
 * <p>Moi quyen mo them dung cac duong cua no (luat dat trong {@link SecurityConfig}) va, CHI tren
 * cac duong do, gateway them {@code actsAs} vao X-Roles de service phia sau (dang kiem X-Roles)
 * chap nhan ma khong phai sua service. Duong o day phai trung voi duong trong SecurityConfig.
 */
public final class PermissionCatalog {

    /** {@code method == null}: moi phuong thuc. */
    public record Duong(HttpMethod method, PathPattern pattern) {
        boolean khop(HttpMethod m, PathContainer path) {
            return (method == null || method.equals(m)) && pattern.matches(path);
        }
    }

    /** {@code capCho}: vai tro duoc nhan quyen — token co perm ma vai tro khong nam trong day thi bo qua. */
    public record Quyen(String code, Set<String> capCho, String actsAs, List<Duong> duong) {
        boolean khop(HttpMethod m, PathContainer path) {
            return duong.stream().anyMatch(d -> d.khop(m, path));
        }
    }

    public static final List<Quyen> TAT_CA = List.of(
            new Quyen("REQUEST_MANAGE", Set.of("SECURITY"), "MANAGER", List.of(
                    moi("/api/v1/residence/resident/admin/requests"),
                    moi("/api/v1/residence/resident/admin/requests/**"),
                    get("/api/v1/identity/staff"))),
            new Quyen("NOTIFICATION_SEND", Set.of("SECURITY"), "MANAGER", List.of(
                    moi("/api/v1/residence/resident/admin/notifications"),
                    moi("/api/v1/residence/resident/admin/notifications/**"))),
            new Quyen("PATROL_CONFIG", Set.of("MANAGER", "SECURITY"), "ADMIN", List.of(
                    moi("/api/v1/access/security/patrol/admin/**"),
                    get("/api/v1/identity/staff"))),
            new Quyen("DOOR_CONTROL", Set.of("MANAGER"), "SECURITY", List.of(
                    moi("/api/v1/access/security/doors"),
                    moi("/api/v1/access/security/doors/**"),
                    get("/api/v1/access/security/gates"),
                    get("/api/v1/access/security/gates/**"))),
            new Quyen("CAMERA_MANAGE", Set.of("MANAGER"), "SECURITY", List.of(
                    moi("/api/v1/access/security/cameras"),
                    moi("/api/v1/access/security/cameras/**"),
                    moi("/api/v1/access/security/gates"),
                    moi("/api/v1/access/security/gates/**"),
                    get("/api/v1/access/security/doors"),
                    get("/api/v1/access/security/doors/**"))),
            new Quyen("INCIDENT_HANDLE", Set.of("MANAGER"), "SECURITY", List.of(
                    moi("/api/v1/access/security/alerts"),
                    moi("/api/v1/access/security/alerts/**"),
                    moi("/api/v1/access/security/incidents"),
                    moi("/api/v1/access/security/incidents/**"))),
            new Quyen("PARCEL_HANDLE", Set.of("MANAGER"), "SECURITY", List.of(
                    moi("/api/v1/residence/parcels"),
                    moi("/api/v1/residence/parcels/**"))));

    private PermissionCatalog() {
    }

    /**
     * Quyen con hieu luc: ma co trong danh muc VA cap duoc cho mot vai tro GOC cua token (chua mo
     * rong ADMIN). identity-service da loc san; loc lai o day de ma la / token cu dan co perms
     * khong mo duoc gi.
     */
    public static List<Quyen> hieuLuc(List<String> roles, List<String> perms) {
        if (roles == null || perms == null) return List.of();
        return TAT_CA.stream()
                .filter(q -> perms.contains(q.code()))
                .filter(q -> roles.stream().anyMatch(q.capCho()::contains))
                .toList();
    }

    /** Vai tro "dong vai" cua cac quyen co duong khop request nay (khong trung lap). */
    public static Set<String> dongVai(Collection<Quyen> quyen, HttpMethod method, String path) {
        PathContainer p = PathContainer.parsePath(path);
        Set<String> ketQua = new LinkedHashSet<>();
        for (Quyen q : quyen) {
            if (q.khop(method, p)) ketQua.add(q.actsAs());
        }
        return ketQua;
    }

    private static Duong moi(String pattern) {
        return new Duong(null, PathPatternParser.defaultInstance.parse(pattern));
    }

    private static Duong get(String pattern) {
        return new Duong(HttpMethod.GET, PathPatternParser.defaultInstance.parse(pattern));
    }
}
