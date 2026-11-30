package vn.edu.srp.residence.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.UUID;
import java.util.List;
import java.util.Optional;
import vn.edu.srp.residence.entity.Household;

@Repository
public interface HouseholdRepository extends JpaRepository<Household, UUID> {
    
    @Query(value = "SELECT h FROM Household h LEFT JOIN FETCH h.members", 
           countQuery = "SELECT count(h) FROM Household h")
    Page<Household> findAllWithMembers(Pageable pageable);

    @Query("SELECT count(h) > 0 FROM Household h WHERE h.apartmentCode = :code AND h.status <> :status AND (:id IS NULL OR h.id <> :id)")
    boolean existsActiveHousehold(@Param("code") String code, @Param("status") String status, @Param("id") UUID id);

    Optional<Household> findFirstByApartmentCodeAndStatusOrderByCreatedAtDesc(String apartmentCode, String status);

    @Query("SELECT h FROM Household h JOIN h.members m WHERE m.residentId = :residentId AND h.status = :status ORDER BY h.createdAt DESC")
    List<Household> findByResidentIdAndStatus(@Param("residentId") UUID residentId, @Param("status") String status);

    /** Ho so con la thanh vien mot household APPROVED khac (vd ban quan ly chuyen ho). */
    @Query("SELECT count(m) > 0 FROM HouseholdMember m WHERE m.residentId = :residentId AND m.household.id <> :householdId AND m.household.status = 'APPROVED'")
    boolean conOHoKhac(@Param("residentId") UUID residentId, @Param("householdId") UUID householdId);
}
