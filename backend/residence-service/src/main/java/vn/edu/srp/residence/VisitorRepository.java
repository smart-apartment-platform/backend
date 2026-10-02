package vn.edu.srp.residence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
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

    /**
     * Chuyen CHO_DUYET -> HIEU_LUC | TU_CHOI MOT CACH NGUYEN TU. Tra ve so dong da doi: 0 nghia
     * la luot da duoc nguoi khac xu ly truoc (hai cu dan cung bam, hoac cu dan va bao ve ghi
     * de cung luc). Doc-roi-ghi o tang ung dung khong chan duoc cua so do; dieu kien
     * {@code status = 'CHO_DUYET'} trong WHERE thi chan duoc — dong thu hai doi khoa dong,
     * danh gia lai WHERE sau khi dong thu nhat commit, va khong con khop.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Visitor v
            SET v.status = :status, v.approvalMethod = :method, v.approverId = :approverId,
                v.approvedAt = :at, v.rejectReason = :reason, v.note = :note
            WHERE v.id = :id AND v.status = 'CHO_DUYET'
            """)
    int decideIfPending(@Param("id") UUID id,
                        @Param("status") String status,
                        @Param("method") String method,
                        @Param("approverId") UUID approverId,
                        @Param("at") Instant at,
                        @Param("reason") String reason,
                        @Param("note") String note);

    /**
     * Huy luot dang CHO_DUYET hoac HIEU_LUC MOT CACH NGUYEN TU. Tra ve 0 neu luot da sang
     * TU_CHOI/DA_HUY (vi du vua bi decide xu ly). Khong doc-roi-ghi de khong de len cac cot
     * duyet/tu choi do giao dich khac vua commit.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Visitor v SET v.status = 'DA_HUY' WHERE v.id = :id AND v.status IN ('CHO_DUYET', 'HIEU_LUC')")
    int cancelIfActive(@Param("id") UUID id);
}
