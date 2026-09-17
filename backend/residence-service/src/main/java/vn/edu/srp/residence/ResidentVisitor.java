package vn.edu.srp.residence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "resident_visitor")
public class ResidentVisitor {
    @Id private UUID id;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(name = "apartment_code", nullable = false) private String apartmentCode;
    @Column(name = "visitor_name", nullable = false) private String visitorName;
    @Column(nullable = false) private String phone;
    /** null = đăng ký giao hàng linh hoạt, không biết trước ngày shipper đến. */
    @Column(name = "visit_date") private LocalDate visitDate;
    @Column(nullable = false) private String purpose;
    @Column(name = "access_code", nullable = false, unique = true) private String accessCode;
    @Column(name = "order_code") private String orderCode;
    @Column(nullable = false) private String status;
    @Column(name = "created_at", nullable = false) private Instant createdAt = Instant.now();

    protected ResidentVisitor() {}

    public ResidentVisitor(UUID userId, String apartmentCode, String visitorName, String phone,
                           LocalDate visitDate, String purpose, String accessCode) {
        this(userId, apartmentCode, visitorName, phone, visitDate, purpose, accessCode, null);
    }

    public ResidentVisitor(UUID userId, String apartmentCode, String visitorName, String phone,
                           LocalDate visitDate, String purpose, String accessCode, String orderCode) {
        this.id = UUID.randomUUID(); this.userId = userId; this.apartmentCode = apartmentCode;
        this.visitorName = visitorName; this.phone = phone; this.visitDate = visitDate;
        this.purpose = purpose; this.accessCode = accessCode; this.orderCode = orderCode; this.status = "PENDING";
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getApartmentCode() { return apartmentCode; }
    public String getVisitorName() { return visitorName; }
    public String getPhone() { return phone; }
    public LocalDate getVisitDate() { return visitDate; }
    public String getPurpose() { return purpose; }
    public String getAccessCode() { return accessCode; }
    public String getOrderCode() { return orderCode; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    void setStatus(String status) { this.status = status; }
}
