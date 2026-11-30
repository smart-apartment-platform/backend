package vn.edu.srp.residence.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vn.edu.srp.residence.entity.Emergency;
import vn.edu.srp.residence.entity.EmergencyStatus;

public interface EmergencyRepository extends JpaRepository<Emergency, UUID> {

    boolean existsByReporterUserIdAndStatusIn(UUID reporterUserId, Collection<EmergencyStatus> statuses);

    Optional<Emergency> findFirstByReporterUserIdOrderByCreatedAtDesc(UUID reporterUserId);

    List<Emergency> findAllByStatusIn(Collection<EmergencyStatus> statuses);

    Page<Emergency> findAllBy(Pageable pageable);

    Page<Emergency> findAllByStatus(EmergencyStatus status, Pageable pageable);

    /**
     * Doc co KHOA HANG cho tiep nhan/dong ca: hai bao ve bam "Tiep nhan" cung luc thi nguoi
     * sau phai cho nguoi truoc commit roi moi thay ACKNOWLEDGED va nhan 409 — khong khoa thi
     * ca hai deu thay NEW va nguoi sau ghi de moc tiep nhan cua nguoi truoc.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Emergency e where e.id = :id")
    Optional<Emergency> findByIdForUpdate(@Param("id") UUID id);
}
