package vn.edu.srp.residence.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import vn.edu.srp.residence.entity.FacilityBooking;

public interface FacilityBookingRepository extends JpaRepository<FacilityBooking, UUID> {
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
