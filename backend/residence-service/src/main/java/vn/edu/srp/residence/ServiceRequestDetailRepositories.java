package vn.edu.srp.residence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

interface ServiceRequestAttachmentRepository extends JpaRepository<ServiceRequestAttachment, UUID> {
    List<ServiceRequestAttachment> findAllByRequestIdInOrderBySortOrderAsc(Collection<UUID> requestIds);
}

interface ServiceRequestHistoryRepository extends JpaRepository<ServiceRequestHistory, UUID> {
    List<ServiceRequestHistory> findAllByRequestIdInOrderByCreatedAtAsc(Collection<UUID> requestIds);
}
