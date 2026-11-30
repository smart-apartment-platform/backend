package vn.edu.srp.access.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vn.edu.srp.access.entity.Gate;

public interface GateRepository extends JpaRepository<Gate, UUID> {
    List<Gate> findAllByOrderByTenAsc();
    Optional<Gate> findByMa(String ma);
    boolean existsByMa(String ma);
    Optional<Gate> findByTenIgnoreCase(String ten);
    /** Cong dang gan cua nay — moi cua toi da mot cong (ux_gate_door). */
    Optional<Gate> findByDoorId(UUID doorId);
}
