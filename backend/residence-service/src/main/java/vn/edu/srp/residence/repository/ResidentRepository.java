package vn.edu.srp.residence.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vn.edu.srp.residence.entity.Resident;

public interface ResidentRepository extends JpaRepository<Resident, UUID> {

    Page<Resident> findAllBy(Pageable pageable);

    /** Khong phan trang — dung de suy ra nguoi o cua can ho, luon can toan bo. */
    List<Resident> findAllByStatus(String status);

    long countByApartmentCodeAndStatus(String apartmentCode, String status);

    List<Resident> findAllByApartmentCodeAndStatus(String apartmentCode, String status);

    Optional<Resident> findByIdCard(String idCard);

    /** Khoa hang khi tao tai khoan: hai lan bam dong thoi khong tao ra hai tai khoan cho mot ho so. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Resident r where r.id = :id")
    Optional<Resident> findByIdForUpdate(@Param("id") UUID id);

    /** Khoa phu khi nhap Excel cu dan khong co CCCD (P1 #5): ho ten + ma can. */
    List<Resident> findAllByFullNameIgnoreCaseAndApartmentCode(String fullName, String apartmentCode);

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

    /** Gan tai khoan chi khi ho so chua co tai khoan (chong hai lien ket ghi de nhau). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Resident r SET r.userId = :userId WHERE r.id = :id AND r.userId IS NULL")
    int ganUserIdNeuTrong(@Param("id") UUID id, @Param("userId") UUID userId);
}
