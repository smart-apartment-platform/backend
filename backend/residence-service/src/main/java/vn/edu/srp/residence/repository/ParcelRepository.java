package vn.edu.srp.residence.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.UUID;
import vn.edu.srp.residence.entity.Parcel;

public interface ParcelRepository extends JpaRepository<Parcel, UUID> {

    /**
     * Don cua MOT nguoi nhan. REQUESTED len dau (dang cho bao ve), roi moi nhat truoc. Thu tu
     * nam trong JPQL nen Pageable truyen vao phai unsorted — Sort cua Pageable se bi noi them
     * vao sau CASE va lam roi thu tu.
     */
    @Query(value = """
            SELECT p FROM Parcel p
            WHERE p.recipientUserId = :userId AND p.status IN :statuses
            ORDER BY CASE WHEN p.status = 'REQUESTED' THEN 0 ELSE 1 END, p.receivedAt DESC
            """,
            countQuery = "SELECT COUNT(p) FROM Parcel p WHERE p.recipientUserId = :userId AND p.status IN :statuses")
    Page<Parcel> findForRecipient(@Param("userId") UUID userId,
                                  @Param("statuses") Collection<String> statuses,
                                  Pageable pageable);

    /**
     * Moi don, cho SECURITY/MANAGER/ADMIN. {@code query} la mau LIKE da viet thuong va boc %,
     * hoac null = khong loc (String null thi Postgres suy ra kieu duoc, khac timestamp — xem
     * VisitorRepository.findByFilter).
     */
    @Query(value = """
            SELECT p FROM Parcel p
            WHERE p.status IN :statuses
              AND (:query IS NULL OR LOWER(p.apartmentCode) LIKE :query OR LOWER(p.residentName) LIKE :query)
            ORDER BY CASE WHEN p.status = 'REQUESTED' THEN 0 ELSE 1 END, p.receivedAt DESC
            """,
            countQuery = """
            SELECT COUNT(p) FROM Parcel p
            WHERE p.status IN :statuses
              AND (:query IS NULL OR LOWER(p.apartmentCode) LIKE :query OR LOWER(p.residentName) LIKE :query)
            """)
    Page<Parcel> findForStaff(@Param("statuses") Collection<String> statuses,
                              @Param("query") String query,
                              Pageable pageable);

    /**
     * WAITING -> REQUESTED, chi khi nguoi goi la chu don. Tra ve 0 khi don khong ton tai, khong
     * phai cua nguoi goi, hoac da roi WAITING — ben goi tu phan biet 404/409.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Parcel p SET p.status = 'REQUESTED', p.requestedAt = :at
            WHERE p.id = :id AND p.recipientUserId = :userId AND p.status = 'WAITING'
            """)
    int requestPickupIfWaiting(@Param("id") UUID id, @Param("userId") UUID userId, @Param("at") Instant at);

    /**
     * WAITING | REQUESTED -> PICKED_UP MOT CACH NGUYEN TU: hai bao ve cung bam "Da giao" thi
     * dong thu hai doi khoa dong, danh gia lai WHERE sau khi dong thu nhat commit, va khong con
     * khop (cung co che VisitorRepository.decideIfPending).
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Parcel p SET p.status = 'PICKED_UP', p.closedBy = :by, p.closedAt = :at
            WHERE p.id = :id AND p.status IN ('WAITING', 'REQUESTED')
            """)
    int handOverIfOpen(@Param("id") UUID id, @Param("by") UUID by, @Param("at") Instant at);

    /** WAITING -> CANCELLED. Don REQUESTED khong huy duoc: cu dan dang xuong lay. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Parcel p SET p.status = 'CANCELLED', p.closedBy = :by, p.closedAt = :at
            WHERE p.id = :id AND p.status = 'WAITING'
            """)
    int cancelIfWaiting(@Param("id") UUID id, @Param("by") UUID by, @Param("at") Instant at);
}
