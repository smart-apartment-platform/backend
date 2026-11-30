package vn.edu.srp.access;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

interface SecurityIncidentRepository extends JpaRepository<SecurityIncident, UUID> {
    List<SecurityIncident> findTop100ByOrderByCreatedAtDesc();
    long countByStatusIn(List<String> statuses);
    List<SecurityIncident> findByStatusInOrderByCreatedAtDesc(List<String> statuses);
}
