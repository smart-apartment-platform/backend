package vn.edu.srp.residence.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import vn.edu.srp.residence.entity.ServiceRequestHistory;

public interface ServiceRequestHistoryRepository extends JpaRepository<ServiceRequestHistory, UUID> {
    List<ServiceRequestHistory> findAllByRequestIdInOrderByCreatedAtAsc(Collection<UUID> requestIds);
}
