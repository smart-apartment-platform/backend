package vn.edu.srp.residence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.UUID;

public interface VisitorRepository extends JpaRepository<Visitor, UUID> {

    /** Tien kiem truoc INSERT, thay vi bat loi tu INSERT — xem VisitorService.luuVoiMaDuyNhat. */
    boolean existsByMa(String ma);

    /** GET /visitors/toi (spec 6.1): loc theo nguoi_moi_id, KHONG theo apartmentCode. */
    Page<Visitor> findAllByNguoiMoiId(UUID nguoiMoiId, Pageable pageable);

    /** GET /visitors (spec 6.1), danh cho MANAGER/SECURITY: loc theo can, khoang thoi gian, trang thai. */
    @Query("""
            SELECT v FROM Visitor v
            WHERE (:apartmentCode IS NULL OR v.apartmentCode = :apartmentCode)
              AND (:trangThai IS NULL OR v.trangThai = :trangThai)
              AND (:tu IS NULL OR v.hieuLucTu >= :tu)
              AND (:den IS NULL OR v.hieuLucDen <= :den)
            """)
    Page<Visitor> timTheoBoLoc(@Param("apartmentCode") String apartmentCode,
                                @Param("trangThai") String trangThai,
                                @Param("tu") Instant tu,
                                @Param("den") Instant den,
                                Pageable pageable);
}
