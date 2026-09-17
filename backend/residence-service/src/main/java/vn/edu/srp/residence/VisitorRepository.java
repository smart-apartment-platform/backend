package vn.edu.srp.residence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.UUID;

public interface VisitorRepository extends JpaRepository<Visitor, UUID> {

    /** Tien kiem truoc INSERT, thay vi bat loi tu INSERT — xem VisitorService.saveWithUniqueCode. */
    boolean existsByCode(String code);

    /** GET /visitors/toi (spec 6.1): loc theo nguoi_moi_id, KHONG theo apartmentCode. */
    Page<Visitor> findAllByInviterId(UUID inviterId, Pageable pageable);

    /** GET /visitors (spec 6.1), danh cho MANAGER/SECURITY: loc theo can, khoang thoi gian, trang thai. */
    @Query("""
            SELECT v FROM Visitor v
            WHERE (:apartmentCode IS NULL OR v.apartmentCode = :apartmentCode)
              AND (:status IS NULL OR v.status = :status)
              AND (:from IS NULL OR v.validFrom >= :from)
              AND (:to IS NULL OR v.validTo <= :to)
            """)
    Page<Visitor> findByFilter(@Param("apartmentCode") String apartmentCode,
                                @Param("status") String status,
                                @Param("from") Instant from,
                                @Param("to") Instant to,
                                Pageable pageable);
}
