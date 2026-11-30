package vn.edu.srp.access.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;
import vn.edu.srp.access.entity.SecurityIncident;

// AccessEventRepository nam o file rieng cung ten: nhanh nay da co san mot ban voi cac
// truy van cua luong quet cong, findTop100ByOrderByOccurredAtDesc da duoc chuyen sang do.

public interface SecurityIncidentRepository extends JpaRepository<SecurityIncident, UUID> {
    List<SecurityIncident> findTop100ByOrderByCreatedAtDesc();
    long countByStatusIn(List<String> statuses);
    List<SecurityIncident> findByStatusInOrderByCreatedAtDesc(List<String> statuses);
}
