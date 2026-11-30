package vn.edu.srp.residence.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import vn.edu.srp.residence.entity.ResidentNotification;

public interface ResidentNotificationRepository extends JpaRepository<ResidentNotification, UUID> {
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
