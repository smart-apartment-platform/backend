package vn.edu.srp.identity.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Mot quyen bo sung da cap cho mot user (bang `identity.user_permission` — V4). */
@Entity
@Table(name = "user_permission")
@IdClass(UserPermission.Key.class)
public class UserPermission {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Id
    @Column(name = "permission_code")
    private String permissionCode;

    @Column(name = "granted_by")
    private UUID grantedBy;

    @Column(name = "granted_at", nullable = false)
    private Instant grantedAt = Instant.now();

    protected UserPermission() {
        // JPA
    }

    public UserPermission(UUID userId, String permissionCode, UUID grantedBy) {
        this.userId = userId;
        this.permissionCode = permissionCode;
        this.grantedBy = grantedBy;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getPermissionCode() {
        return permissionCode;
    }

    public UUID getGrantedBy() {
        return grantedBy;
    }

    public Instant getGrantedAt() {
        return grantedAt;
    }

    public static class Key implements Serializable {
        private UUID userId;
        private String permissionCode;

        protected Key() {
        }

        public Key(UUID userId, String permissionCode) {
            this.userId = userId;
            this.permissionCode = permissionCode;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(userId, k.userId)
                    && Objects.equals(permissionCode, k.permissionCode);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, permissionCode);
        }
    }
}
