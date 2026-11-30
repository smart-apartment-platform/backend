package vn.edu.srp.residence.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import vn.edu.srp.residence.entity.Lease;

public interface LeaseRepository extends JpaRepository<Lease, UUID> {
    List<Lease> findAllByOrderByEndDateAsc();

    /** Co hop dong ACTIVE khac tren cung can ho giao khoang [start, end] (tinh ca hai dau)? */
    @Query("""
        select count(l) > 0 from Lease l
        where l.apartmentCode = :code and l.status = 'ACTIVE'
          and l.startDate <= :endDate and l.endDate >= :startDate
          and (:excludeId is null or l.id <> :excludeId)
        """)
    boolean existsActiveOverlap(@Param("code") String apartmentCode, @Param("startDate") LocalDate startDate,
                                @Param("endDate") LocalDate endDate, @Param("excludeId") UUID excludeId);
}
