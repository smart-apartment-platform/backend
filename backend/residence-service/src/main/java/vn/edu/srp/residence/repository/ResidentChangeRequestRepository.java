package vn.edu.srp.residence.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vn.edu.srp.residence.entity.ResidentChangeRequest;

public interface ResidentChangeRequestRepository extends JpaRepository<ResidentChangeRequest, UUID> {
    List<ResidentChangeRequest> findAllByResidentIdOrderByCreatedAtDesc(UUID residentId);
    List<ResidentChangeRequest> findAllByOrderByCreatedAtDesc();
    List<ResidentChangeRequest> findAllByStatusOrderByCreatedAtDesc(String status);
    boolean existsByResidentIdAndStatus(UUID residentId, String status);

    /** Hai quan ly bam duyet/tu choi cung luc: nguoi sau doi khoa roi thay da xu ly -> 409. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ResidentChangeRequest r where r.id = :id")
    Optional<ResidentChangeRequest> findByIdForUpdate(@Param("id") UUID id);
}
