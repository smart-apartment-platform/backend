package vn.edu.srp.residence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.springframework.http.HttpStatus;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import vn.edu.srp.residence.exception.ApiException;

/**
 * Mot ca khan cap do cu dan bao (spec 2026-10-05).
 *
 * <p>Luat chuyen trang thai nam o day chu khong nam trong service: moi duong goi (bao ve,
 * cu dan, test) deu phai qua cung mot cua, khong ai set thang status duoc.
 */
@Entity
@Table(name = "emergency")
public class Emergency {

    @Id private UUID id;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private EmergencyType type;
    private String note;
    @Column(name = "apartment_code", nullable = false) private String apartmentCode;
    private String block;
    private Short floor;
    @Column(name = "reporter_user_id", nullable = false) private UUID reporterUserId;
    @Column(name = "reporter_name", nullable = false) private String reporterName;
    @Column(name = "reporter_phone") private String reporterPhone;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private EmergencyStatus status;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @Column(name = "acknowledged_at") private Instant acknowledgedAt;
    @Column(name = "acknowledged_by") private UUID acknowledgedBy;
    @Column(name = "resolved_at") private Instant resolvedAt;
    @Column(name = "resolved_by") private UUID resolvedBy;
    @Column(name = "resolution_note") private String resolutionNote;
    @Column(name = "cancelled_at") private Instant cancelledAt;

    protected Emergency() {
        // JPA
    }

    public Emergency(EmergencyType type, String note, String apartmentCode, String block, Short floor,
              UUID reporterUserId, String reporterName, String reporterPhone) {
        this.id = UUID.randomUUID();
        this.type = type;
        this.note = blankToNull(note);
        this.apartmentCode = apartmentCode;
        this.block = block;
        this.floor = floor;
        this.reporterUserId = reporterUserId;
        this.reporterName = reporterName;
        this.reporterPhone = reporterPhone;
        this.status = EmergencyStatus.NEW;
        this.createdAt = Instant.now();
    }

    public void acknowledge(UUID by) {
        requireStatus(EmergencyStatus.NEW, "ca nay da duoc tiep nhan hoac da dong");
        this.status = EmergencyStatus.ACKNOWLEDGED;
        this.acknowledgedAt = Instant.now();
        this.acknowledgedBy = by;
    }

    public void resolve(UUID by, String note) {
        requireStatus(EmergencyStatus.ACKNOWLEDGED, "chi dong duoc ca da tiep nhan");
        this.status = EmergencyStatus.RESOLVED;
        this.resolvedAt = Instant.now();
        this.resolvedBy = by;
        this.resolutionNote = blankToNull(note);
    }

    public void cancel() {
        requireStatus(EmergencyStatus.NEW, "bao ve da tiep nhan, khong huy duoc nua");
        this.status = EmergencyStatus.CANCELLED;
        this.cancelledAt = Instant.now();
    }

    /** Thoi gian phan hoi: tu luc bao den luc bao ve tiep nhan. */
    public Long responseSeconds() {
        return acknowledgedAt == null ? null : Duration.between(createdAt, acknowledgedAt).toSeconds();
    }

    /** Thoi gian xu ly: tu luc bao den luc dong ca. */
    public Long handleSeconds() {
        return resolvedAt == null ? null : Duration.between(createdAt, resolvedAt).toSeconds();
    }

    private void requireStatus(EmergencyStatus expected, String message) {
        if (status != expected) {
            throw new ApiException(HttpStatus.CONFLICT, message);
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    public UUID getId() { return id; }
    public EmergencyType getType() { return type; }
    public String getNote() { return note; }
    public String getApartmentCode() { return apartmentCode; }
    public String getBlock() { return block; }
    public Short getFloor() { return floor; }
    public UUID getReporterUserId() { return reporterUserId; }
    public String getReporterName() { return reporterName; }
    public String getReporterPhone() { return reporterPhone; }
    public EmergencyStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getAcknowledgedAt() { return acknowledgedAt; }
    public UUID getAcknowledgedBy() { return acknowledgedBy; }
    public Instant getResolvedAt() { return resolvedAt; }
    public UUID getResolvedBy() { return resolvedBy; }
    public String getResolutionNote() { return resolutionNote; }
    public Instant getCancelledAt() { return cancelledAt; }
}
