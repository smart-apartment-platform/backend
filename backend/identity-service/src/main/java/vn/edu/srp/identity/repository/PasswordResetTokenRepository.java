package vn.edu.srp.identity.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import vn.edu.srp.identity.entity.PasswordResetToken;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, UUID> {

    Optional<PasswordResetToken> findByTokenHash(String tokenHash);

    /** So yeu cau tu {@code since} — gioi han 3 yeu cau/gio/user. Token da huy van duoc dem. */
    long countByUserIdAndCreatedAtAfter(UUID userId, Instant since);

    /** Huy (danh dau da dung) moi token chua dung cua user — chi lien ket moi nhat con hieu luc. */
    @Modifying
    @Query("UPDATE PasswordResetToken t SET t.usedAt = :now WHERE t.userId = :userId AND t.usedAt IS NULL")
    int invalidateUnused(@Param("userId") UUID userId, @Param("now") Instant now);
}
