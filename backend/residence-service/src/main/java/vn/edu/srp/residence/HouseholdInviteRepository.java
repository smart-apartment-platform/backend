package vn.edu.srp.residence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

public interface HouseholdInviteRepository extends JpaRepository<HouseholdInvite, String> {

    /** Moi ho so toi da mot ma con hieu luc: tao ma moi thi bo cac ma chua dung. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM HouseholdInvite i WHERE i.residentId = :residentId AND i.usedAt IS NULL")
    void deleteUnusedByResidentId(@Param("residentId") UUID residentId);
}
