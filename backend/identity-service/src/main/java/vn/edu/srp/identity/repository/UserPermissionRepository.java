package vn.edu.srp.identity.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import vn.edu.srp.identity.entity.UserPermission;

public interface UserPermissionRepository extends JpaRepository<UserPermission, UserPermission.Key> {

    List<UserPermission> findByUserId(UUID userId);

    /** Nap quyen cho ca mot trang user trong MOT truy van (tranh N+1 o danh sach). */
    List<UserPermission> findByUserIdIn(Collection<UUID> userIds);
}
