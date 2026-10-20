package vn.edu.srp.access;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

// AccessEventRepository nam o file rieng cung ten: nhanh nay da co san mot ban voi cac
// truy van cua luong quet cong, findTop100ByOrderByOccurredAtDesc da duoc chuyen sang do.

interface SecurityIncidentRepository extends JpaRepository<SecurityIncident, UUID> {
    List<SecurityIncident> findTop100ByOrderByCreatedAtDesc();
    long countByStatusIn(List<String> statuses);
    List<SecurityIncident> findByStatusInOrderByCreatedAtDesc(List<String> statuses);
}
