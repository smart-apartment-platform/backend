package vn.edu.srp.identity.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;
import vn.edu.srp.identity.entity.AppUser;

public interface AppUserRepository extends JpaRepository<AppUser, UUID> {

    Optional<AppUser> findByUsername(String username);

    boolean existsByUsername(String username);

    boolean existsByEmail(String email);

    /** Quen mat khau nhap email: khong phan biet hoa thuong. */
    Optional<AppUser> findFirstByEmailIgnoreCase(String email);

    /**
     * Nap kem vai tro trong MOT truy van.
     *
     * <p>{@code roles} la @ElementCollection EAGER nen mac dinh Hibernate ban them mot
     * SELECT cho TUNG nguoi dung — do that: 9 tai khoan = 10 truy van, 500 tai khoan =
     * 501 truy van. @EntityGraph gop lai thanh mot lan join.
     */
    @EntityGraph(attributePaths = "roles")
    Page<AppUser> findAllBy(Pageable pageable);

    /**
     * Dem quan tri vien con hoat dong, KHONG tinh mot tai khoan cu the.
     *
     * <p>Dung de chan thao tac lam he thong khong con ADMIN nao: khoa, xoa hoac ha vai tro
     * cua quan tri vien cuoi cung thi khong ai vao lai duoc man hinh quan tri nua, phai
     * sua thang database moi cuu duoc.
     */
    @Query("SELECT COUNT(u) FROM AppUser u JOIN u.roles r "
            + "WHERE r = 'ADMIN' AND u.enabled = TRUE AND u.id <> :excludeId")
    long countActiveAdmins(@Param("excludeId") UUID excludeId);

    /** Nguoi dung dang bat co it nhat mot vai tro trong {@code roles}; nap kem vai tro (P0-1b). */
    @EntityGraph(attributePaths = "roles")
    @Query("SELECT DISTINCT u FROM AppUser u WHERE u.enabled = TRUE AND EXISTS "
            + "(SELECT 1 FROM AppUser u2 JOIN u2.roles r WHERE u2 = u AND r IN :roles)")
    java.util.List<AppUser> findStaff(@Param("roles") java.util.Collection<String> roles);
}
