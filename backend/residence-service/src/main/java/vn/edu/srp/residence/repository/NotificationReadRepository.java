package vn.edu.srp.residence.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import vn.edu.srp.residence.entity.NotificationRead;

public interface NotificationReadRepository extends JpaRepository<NotificationRead, NotificationRead.Key> {
    List<NotificationRead> findAllByUserId(UUID userId);
}
