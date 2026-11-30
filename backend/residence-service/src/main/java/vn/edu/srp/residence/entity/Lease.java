package vn.edu.srp.residence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Hop dong thue can ho (V36__lease.sql). Tien la VND day du. */
@Entity
@Table(name = "lease")
public class Lease {
    @Id private UUID id;
    @Column(name = "apartment_code", nullable = false) private String apartmentCode;
    @Column(name = "tenant_resident_id") private UUID tenantResidentId;
    @Column(name = "tenant_name", nullable = false) private String tenantName;
    @Column(name = "tenant_phone") private String tenantPhone;
    @Column(name = "start_date", nullable = false) private LocalDate startDate;
    @Column(name = "end_date", nullable = false) private LocalDate endDate;
    @Column(name = "monthly_rent", nullable = false) private long monthlyRent;
    @Column(nullable = false) private long deposit;
    @Column(nullable = false) private String status = "ACTIVE";
    @Column(name = "terminated_at") private LocalDate terminatedAt;
    @Column(columnDefinition = "TEXT") private String note;
    @Column(name = "created_at", nullable = false) private Instant createdAt = Instant.now();
    @Column(name = "updated_at", nullable = false) private Instant updatedAt = Instant.now();

    protected Lease() {}

    public Lease(String apartmentCode, UUID tenantResidentId, String tenantName, String tenantPhone,
                 LocalDate startDate, LocalDate endDate, long monthlyRent, long deposit, String note) {
        this.id = UUID.randomUUID();
        update(apartmentCode, tenantResidentId, tenantName, tenantPhone, startDate, endDate, monthlyRent, deposit, note);
    }

    public void update(String apartmentCode, UUID tenantResidentId, String tenantName, String tenantPhone,
                LocalDate startDate, LocalDate endDate, long monthlyRent, long deposit, String note) {
        this.apartmentCode = apartmentCode; this.tenantResidentId = tenantResidentId; this.tenantName = tenantName;
        this.tenantPhone = tenantPhone; this.startDate = startDate; this.endDate = endDate;
        this.monthlyRent = monthlyRent; this.deposit = deposit; this.note = note; this.updatedAt = Instant.now();
    }

    public void terminate(LocalDate at, String reason) {
        this.status = "TERMINATED"; this.terminatedAt = at; this.updatedAt = Instant.now();
        if (reason != null && !reason.isBlank()) {
            String line = "Lý do chấm dứt: " + reason.trim();
            this.note = note == null || note.isBlank() ? line : note + "\n" + line;
        }
    }

    public UUID getId() { return id; }
    public String getApartmentCode() { return apartmentCode; }
    public UUID getTenantResidentId() { return tenantResidentId; }
    public String getTenantName() { return tenantName; }
    public String getTenantPhone() { return tenantPhone; }
    public LocalDate getStartDate() { return startDate; }
    public LocalDate getEndDate() { return endDate; }
    public long getMonthlyRent() { return monthlyRent; }
    public long getDeposit() { return deposit; }
    public String getStatus() { return status; }
    public LocalDate getTerminatedAt() { return terminatedAt; }
    public String getNote() { return note; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
