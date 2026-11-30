package vn.edu.srp.identity.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.identity.dto.PermissionInfo;
import vn.edu.srp.identity.dto.UserPermissionsResponse;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import vn.edu.srp.identity.exception.ApiException;
import vn.edu.srp.identity.entity.AppUser;
import vn.edu.srp.identity.repository.AppUserRepository;
import vn.edu.srp.identity.entity.Permission;
import vn.edu.srp.identity.entity.UserPermission;
import vn.edu.srp.identity.repository.UserPermissionRepository;

/**
 * Phan quyen chi tiet — chi ADMIN goi duoc (gateway chan o /identity/**).
 *
 * <p>Quyen nam trong access token nen thay doi chi co hieu luc o lan cap token ke tiep.
 */
@Service
public class PermissionService {

    private final AppUserRepository users;
    private final UserPermissionRepository grants;

    PermissionService(AppUserRepository users, UserPermissionRepository grants) {
        this.users = users;
        this.grants = grants;
    }

    public List<PermissionInfo> catalog() {
        return Arrays.stream(Permission.values())
                .map(p -> new PermissionInfo(p.name(), p.label(), p.description(),
                        p.grantableTo().stream().sorted().toList()))
                .toList();
    }

    @Transactional(readOnly = true)
    public UserPermissionsResponse get(UUID userId) {
        AppUser user = find(userId);
        return response(user, codes(grants.findByUserId(userId)));
    }

    /**
     * Thay toan bo tap quyen. Ghi theo CHENH LECH (xoa cai bo di, them cai moi) thay vi xoa het
     * roi them lai: Hibernate flush INSERT truoc DELETE, nen them lai cung khoa chinh trong mot
     * transaction se dung rang buoc PRIMARY KEY.
     */
    @Transactional
    public UserPermissionsResponse replace(UUID userId, List<String> requested, UUID grantedBy) {
        AppUser user = find(userId);
        Set<String> wanted = new LinkedHashSet<>(requested);
        for (String code : wanted) {
            Permission p = parse(code);
            if (!p.grantableToAny(user.getRoles())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "quyen " + code
                        + " khong cap duoc cho vai tro " + user.getRoles().stream().sorted().toList());
            }
        }

        List<UserPermission> current = grants.findByUserId(userId);
        List<UserPermission> removed = current.stream()
                .filter(g -> !wanted.contains(g.getPermissionCode()))
                .toList();
        Set<String> kept = codes(current);
        List<UserPermission> added = wanted.stream()
                .filter(c -> !kept.contains(c))
                .map(c -> new UserPermission(userId, c, grantedBy))
                .toList();
        if (!removed.isEmpty()) {
            grants.deleteAll(removed);
        }
        if (!added.isEmpty()) {
            grants.saveAll(added);
        }
        return response(user, wanted);
    }

    private AppUser find(UUID userId) {
        return users.findById(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay tai khoan"));
    }

    private static Permission parse(String code) {
        try {
            return Permission.valueOf(code);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ma quyen khong hop le: " + code);
        }
    }

    private static Set<String> codes(List<UserPermission> list) {
        Set<String> s = new LinkedHashSet<>();
        list.forEach(g -> s.add(g.getPermissionCode()));
        return s;
    }

    private static UserPermissionsResponse response(AppUser user, Set<String> stored) {
        return new UserPermissionsResponse(user.getId(), user.getRoles().stream().sorted().toList(),
                Permission.effective(stored, user.getRoles()));
    }
}
