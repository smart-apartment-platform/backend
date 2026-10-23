package vn.edu.srp.residence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

interface ResidentVehicleRepository extends JpaRepository<ResidentVehicle, UUID> {
    List<ResidentVehicle> findAllByUserIdOrderByCreatedAtDesc(UUID userId);
    List<ResidentVehicle> findAllByOrderByCreatedAtDesc();
    boolean existsByLicensePlate(String licensePlate);
}

interface ResidentServiceRequestRepository extends JpaRepository<ResidentServiceRequest, UUID> {
    List<ResidentServiceRequest> findAllByUserIdOrderByCreatedAtDesc(UUID userId);
    List<ResidentServiceRequest> findAllByOrderByCreatedAtDesc();
    long countByUserIdAndStatusIn(UUID userId, List<String> statuses);
    long countByStatusIn(List<String> statuses);

    /** Nguyen tu: chi ghi khi chua co danh gia; tra 0 neu da co nguoi danh gia truoc. */
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update ResidentServiceRequest r set r.rating = :rating, r.ratingComment = :comment, r.ratedAt = :now where r.id = :id and r.rating is null")
    int rateIfUnrated(@Param("id") UUID id, @Param("rating") Short rating, @Param("comment") String comment,
                      @Param("now") java.time.Instant now);
}

interface ResidentNotificationRepository extends JpaRepository<ResidentNotification, UUID> {
    long countByAudience(String audience);
    List<ResidentNotification> findAllByOrderByCreatedAtDesc();

    @Query("""
        select n from ResidentNotification n
        where n.audience = 'GENERAL'
           or n.userId = :userId
           or (n.audience = 'PERSONAL' and n.apartmentCode = :apartmentCode)
        order by n.createdAt desc
        """)
    List<ResidentNotification> findVisible(@Param("userId") UUID userId, @Param("apartmentCode") String apartmentCode);
}

interface NotificationReadRepository extends JpaRepository<NotificationRead, NotificationRead.Key> {
    List<NotificationRead> findAllByUserId(UUID userId);
}

interface FacilityRepository extends JpaRepository<Facility, UUID> {
    List<Facility> findAllByActiveTrueOrderByNameAsc();
    List<Facility> findAllByOrderByActiveDescNameAsc();
    long countByActiveTrue();
}

interface FacilityBookingRepository extends JpaRepository<FacilityBooking, UUID> {
    List<FacilityBooking> findAllByUserIdOrderByBookingDateDescStartTimeDesc(UUID userId);
    List<FacilityBooking> findAllByOrderByBookingDateAscStartTimeAscCreatedAtAsc();

    @Query("""
        select count(b) > 0 from FacilityBooking b
        where b.facility.id = :facilityId and b.bookingDate = :date
          and b.status <> 'CANCELLED'
          and b.startTime < :endTime and b.endTime > :startTime
        """)
    boolean hasOverlap(@Param("facilityId") UUID facilityId, @Param("date") LocalDate date,
                       @Param("startTime") LocalTime startTime, @Param("endTime") LocalTime endTime);
}
