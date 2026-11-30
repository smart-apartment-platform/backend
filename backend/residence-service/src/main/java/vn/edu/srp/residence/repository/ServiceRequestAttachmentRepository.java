package vn.edu.srp.residence.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import vn.edu.srp.residence.entity.ServiceRequestAttachment;

public interface ServiceRequestAttachmentRepository extends JpaRepository<ServiceRequestAttachment, UUID> {
    List<ServiceRequestAttachment> findAllByRequestIdInOrderBySortOrderAsc(Collection<UUID> requestIds);
}
