package vn.edu.srp.residence.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import vn.edu.srp.residence.entity.Facility;

public interface FacilityRepository extends JpaRepository<Facility, UUID> {
    List<Facility> findAllByActiveTrueOrderByNameAsc();
    List<Facility> findAllByOrderByActiveDescNameAsc();
    long countByActiveTrue();
}
