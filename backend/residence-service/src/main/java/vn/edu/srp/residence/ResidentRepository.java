package vn.edu.srp.residence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ResidentRepository extends JpaRepository<Resident, UUID> {

    Page<Resident> findAllBy(Pageable pageable);

    /** Khong phan trang — dung de suy ra nguoi o cua can ho, luon can toan bo. */
    List<Resident> findAllByStatus(String status);

    long countByApartmentCodeAndStatus(String apartmentCode, String status);

    List<Resident> findAllByApartmentCodeAndStatus(String apartmentCode, String status);

    Optional<Resident> findByIdCard(String idCard);

    boolean existsByIdCard(String idCard);

    /** Tim ban ghi cu dan theo tai khoan dang nhap (lien ket qua V5__resident_user_link.sql). */
    Optional<Resident> findByUserId(UUID userId);

    /**
     * Tim nguoi nhan don hang: chi cu dan ACTIVE CO tai khoan (khong tai khoan thi khong
     * nhan duoc thong bao, khong xac nhan lay duoc). {@code pattern} da viet thuong va boc %.
     */
    @Query("""
            SELECT r FROM Resident r
            WHERE r.status = 'ACTIVE' AND r.userId IS NOT NULL
              AND (LOWER(r.fullName) LIKE :pattern OR r.phone LIKE :pattern OR LOWER(r.apartmentCode) LIKE :pattern)
            ORDER BY r.fullName
            """)
    List<Resident> searchParcelRecipients(@Param("pattern") String pattern, Pageable pageable);
}
