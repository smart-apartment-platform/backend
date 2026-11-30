package vn.edu.srp.residence.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import vn.edu.srp.residence.entity.ResidentVehicle;

public interface ResidentVehicleRepository extends JpaRepository<ResidentVehicle, UUID> {
    List<ResidentVehicle> findAllByUserIdOrderByCreatedAtDesc(UUID userId);
    List<ResidentVehicle> findAllByOrderByCreatedAtDesc();
    boolean existsByLicensePlate(String licensePlate);
}
