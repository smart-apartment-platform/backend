package vn.edu.srp.residence.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import vn.edu.srp.residence.entity.ResidentServiceRequest;

public interface ResidentServiceRequestRepository extends JpaRepository<ResidentServiceRequest, UUID> {
    List<ResidentServiceRequest> findAllByUserIdOrderByCreatedAtDesc(UUID userId);
    List<ResidentServiceRequest> findAllByOrderByCreatedAtDesc();
    List<ResidentServiceRequest> findAllByAssigneeIdOrderByCreatedAtDesc(UUID assigneeId);
    long countByUserIdAndStatusIn(UUID userId, List<String> statuses);
    long countByStatusIn(List<String> statuses);

    /** Nguyen tu: chi ghi khi chua co danh gia; tra 0 neu da co nguoi danh gia truoc. */
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update ResidentServiceRequest r set r.rating = :rating, r.ratingComment = :comment, r.ratedAt = :now where r.id = :id and r.rating is null")
    int rateIfUnrated(@Param("id") UUID id, @Param("rating") Short rating, @Param("comment") String comment,
                      @Param("now") java.time.Instant now);
}
