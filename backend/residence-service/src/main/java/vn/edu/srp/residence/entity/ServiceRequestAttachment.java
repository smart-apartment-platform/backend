package vn.edu.srp.residence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "resident_service_request_attachment")
public class ServiceRequestAttachment {
    @Id private UUID id;
    @Column(name = "request_id", nullable = false) private UUID requestId;
    @Column(nullable = false) private String url;
    @Column(nullable = false) private String kind;
    @Column(name = "sort_order", nullable = false) private short sortOrder;

    protected ServiceRequestAttachment() {}

    public ServiceRequestAttachment(UUID requestId, String url, String kind, int sortOrder) {
        this.id = UUID.randomUUID(); this.requestId = requestId; this.url = url; this.kind = kind;
        this.sortOrder = (short) sortOrder;
    }

    public UUID getId() { return id; }
    public UUID getRequestId() { return requestId; }
    public String getUrl() { return url; }
    public String getKind() { return kind; }
    public short getSortOrder() { return sortOrder; }
}
