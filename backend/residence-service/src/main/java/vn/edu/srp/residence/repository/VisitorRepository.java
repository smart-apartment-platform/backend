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
import vn.edu.srp.residence.entity.Visitor;
import vn.edu.srp.residence.service.VisitorService;

public interface VisitorRepository extends JpaRepository<Visitor, UUID> {

    /** Tien kiem truoc INSERT, thay vi bat loi tu INSERT — xem VisitorService.saveWithUniqueCode. */
    boolean existsByCode(String code);

    /**
     * GET /visitors/toi: luot MINH moi, cong luot vang lai cua can minh (spec 2026-10-02 muc
     * 5.1). Luot cu dan khac cung can moi KHONG nam trong day.
     */
    @Query("""
            SELECT v FROM Visitor v
            WHERE v.inviterId = :inviterId
               OR (v.createdBy = 'BAO_VE' AND v.apartmentCode = :apartmentCode)
            """)
    Page<Visitor> findMine(@Param("inviterId") UUID inviterId,
                           @Param("apartmentCode") String apartmentCode,
                           Pageable pageable);

    /**
     * So luot cu dan thay duoc (cung dieu kien findMine) dang o mot trong cac trang thai cho
     * truoc — cho tro ly cu dan. inviterId la resident.id, khong phai user id.
     */
    @Query("""
            SELECT COUNT(v) FROM Visitor v
            WHERE (v.inviterId = :inviterId
                   OR (v.createdBy = 'BAO_VE' AND v.apartmentCode = :apartmentCode))
              AND v.status IN :statuses
            """)
    long countVisible(@Param("inviterId") UUID inviterId,
                      @Param("apartmentCode") String apartmentCode,
                      @Param("statuses") Collection<String> statuses);

    /**
     * Nhu countVisible nhung chi tinh luot co khoang hieu luc GIAO voi [from, to) — dung cho o
     * "khach hom nay" o tong quan cu dan.
     */
    @Query("""
            SELECT COUNT(v) FROM Visitor v
            WHERE (v.inviterId = :inviterId
                   OR (v.createdBy = 'BAO_VE' AND v.apartmentCode = :apartmentCode))
              AND v.status IN :statuses
              AND v.validFrom < :to
              AND v.validTo > :from
            """)
    long countVisibleInRange(@Param("inviterId") UUID inviterId,
                             @Param("apartmentCode") String apartmentCode,
                             @Param("from") Instant from,
                             @Param("to") Instant to,
                             @Param("statuses") Collection<String> statuses);

    long countByCreatedByAndStatus(String createdBy, String status);

    long countByStatus(String status);

    /**
     * GET /visitors cho MANAGER/SECURITY. Khoang [from, to] loc theo nghia GIAO NHAU voi khoang
     * hieu luc — "khach co hieu luc trong hom nay" la luot bat dau truoc cuoi ngay VA ket thuc
     * sau dau ngay, khong phai luot nam tron trong ngay. {@code from}/{@code to} KHONG duoc
     * null (Postgres khong suy ra kieu cua {@code ? IS NULL} voi timestamp): ben goi thay bang
     * can khong han, xem VisitorService.findAll. Ba tham so String thi null = khong loc.
     */
    @Query("""
            SELECT v FROM Visitor v
            WHERE (:apartmentCode IS NULL OR v.apartmentCode = :apartmentCode)
              AND (:status IS NULL OR v.status = :status)
              AND (:createdBy IS NULL OR v.createdBy = :createdBy)
              AND v.validTo >= :from
              AND v.validFrom <= :to
            """)
    Page<Visitor> findByFilter(@Param("apartmentCode") String apartmentCode,
                                @Param("status") String status,
                                @Param("createdBy") String createdBy,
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
