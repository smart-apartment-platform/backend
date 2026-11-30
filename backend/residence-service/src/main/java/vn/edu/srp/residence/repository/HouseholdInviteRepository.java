package vn.edu.srp.residence.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;
import vn.edu.srp.residence.entity.HouseholdInvite;

public interface HouseholdInviteRepository extends JpaRepository<HouseholdInvite, String> {

    /** Moi ho so toi da mot ma con hieu luc: tao ma moi thi bo cac ma chua dung. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM HouseholdInvite i WHERE i.residentId = :residentId AND i.usedAt IS NULL")
    void deleteUnusedByResidentId(@Param("residentId") UUID residentId);

    /** Dung ma nguyen tu: 1 neu chiem duoc, 0 neu da dung/het han/khong ton tai. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE HouseholdInvite i SET i.usedAt = :now WHERE i.code = :code AND i.usedAt IS NULL AND i.expiresAt > :now")
    int dungMa(@Param("code") String code, @Param("now") java.time.Instant now);

    /** Hoan lai ma vua chiem khi buoc gan tai khoan that bai. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE HouseholdInvite i SET i.usedAt = NULL WHERE i.code = :code")
    int traMa(@Param("code") String code);
}
