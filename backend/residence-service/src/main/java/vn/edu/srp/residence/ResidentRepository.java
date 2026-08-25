package vn.edu.srp.residence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ResidentRepository extends JpaRepository<Resident, UUID> {

    List<Resident> findAllByOrderByCreatedAtDesc();

    Optional<Resident> findByIdCard(String idCard);

    boolean existsByIdCard(String idCard);
}
