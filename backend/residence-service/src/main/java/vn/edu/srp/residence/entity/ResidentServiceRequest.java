package vn.edu.srp.residence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "resident_service_request")
public class ResidentServiceRequest {
    @Id private UUID id;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(name = "apartment_code", nullable = false) private String apartmentCode;
    @Column(nullable = false) private String title;
    @Column(nullable = false) private String category;
    private String detail;
    @Column(nullable = false) private String status;
    @Column(name = "created_at", nullable = false) private Instant createdAt = Instant.now();
    @Column(name = "updated_at", nullable = false) private Instant updatedAt = Instant.now();

    private Short rating;
    @Column(name = "rating_comment") private String ratingComment;
    @Column(name = "rated_at") private Instant ratedAt;

    @Column(name = "assignee_id") private UUID assigneeId;
    @Column(name = "assignee_name") private String assigneeName;
    @Column(nullable = false) private String priority = "NORMAL";
    @Column(name = "due_at") private Instant dueAt;

    protected ResidentServiceRequest() {}

    public ResidentServiceRequest(UUID userId, String apartmentCode, String title, String category, String detail) {
        this.id = UUID.randomUUID(); this.userId = userId; this.apartmentCode = apartmentCode;
        this.title = title; this.category = category; this.detail = detail; this.status = "NEW";
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getApartmentCode() { return apartmentCode; }
    public String getTitle() { return title; }
    public String getCategory() { return category; }
    public String getDetail() { return detail; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Short getRating() { return rating; }
    public String getRatingComment() { return ratingComment; }
    public Instant getRatedAt() { return ratedAt; }
    public UUID getAssigneeId() { return assigneeId; }
    public String getAssigneeName() { return assigneeName; }
    public String getPriority() { return priority; }
    public Instant getDueAt() { return dueAt; }
    /** assigneeId null = bo phan cong (xoa ca ten). */
    public void assign(UUID assigneeId, String assigneeName, String priority, Instant dueAt) {
        this.assigneeId = assigneeId; this.assigneeName = assigneeId == null ? null : assigneeName;
        this.priority = priority; this.dueAt = dueAt; this.updatedAt = Instant.now();
    }
    public void rate(int rating, String comment) { this.rating = (short) rating; this.ratingComment = comment; this.ratedAt = Instant.now(); }
    public void setStatus(String status) { this.status = status; this.updatedAt = Instant.now(); }
}
