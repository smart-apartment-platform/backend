package vn.edu.srp.residence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface HouseholdRepository extends JpaRepository<Household, UUID> {
    
    @Query(value = "SELECT h FROM Household h LEFT JOIN FETCH h.members", 
           countQuery = "SELECT count(h) FROM Household h")
    Page<Household> findAllWithMembers(Pageable pageable);
}
