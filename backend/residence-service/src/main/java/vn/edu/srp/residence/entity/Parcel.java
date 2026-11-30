package vn.edu.srp.residence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;
import vn.edu.srp.residence.repository.ParcelRepository;

/** Mot lan bao ve nhan hang ship cho mot cu dan (bang `residence.parcel` — xem V25__don_hang.sql). */
@Entity
@Table(name = "parcel")
public class Parcel {

    public static final String WAITING = "WAITING";
    public static final String REQUESTED = "REQUESTED";
    public static final String PICKED_UP = "PICKED_UP";
    public static final String CANCELLED = "CANCELLED";

    @Id
    private UUID id;

    @Column(name = "resident_id", nullable = false)
    private UUID residentId;

    @Column(name = "recipient_user_id", nullable = false)
    private UUID recipientUserId;

    @Column(name = "resident_name", nullable = false)
    private String residentName;

    @Column(name = "apartment_code", nullable = false)
    private String apartmentCode;

    @Column(name = "quantity", nullable = false)
    private int quantity;

    @Column(name = "note")
    private String note;

    /** WAITING | REQUESTED | PICKED_UP | CANCELLED. Chi doi qua cac lenh nguyen tu cua ParcelRepository. */
    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "received_by", nullable = false)
    private UUID receivedBy;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt = Instant.now();

    @Column(name = "requested_at")
    private Instant requestedAt;

    @Column(name = "closed_by")
    private UUID closedBy;

    @Column(name = "closed_at")
    private Instant closedAt;

    protected Parcel() {
        // JPA
    }

    /** Chup ten, ma can va tai khoan cua nguoi nhan TAI LUC NHAN — cu dan chuyen can sau do khong lam doi don cu. */
    public Parcel(Resident recipient, int quantity, String note, UUID receivedBy) {
        if (recipient.getUserId() == null) {
            throw new IllegalArgumentException("nguoi nhan phai co tai khoan");
        }
        this.id = UUID.randomUUID();
        this.residentId = recipient.getId();
        this.recipientUserId = recipient.getUserId();
        this.residentName = recipient.getFullName();
        this.apartmentCode = recipient.getApartmentCode();
        this.quantity = quantity;
        this.note = note;
        this.status = WAITING;
        this.receivedBy = receivedBy;
    }

    public UUID getId() { return id; }
    public UUID getResidentId() { return residentId; }
    public UUID getRecipientUserId() { return recipientUserId; }
    public String getResidentName() { return residentName; }
    public String getApartmentCode() { return apartmentCode; }
    public int getQuantity() { return quantity; }
    public String getNote() { return note; }
    public String getStatus() { return status; }
    public UUID getReceivedBy() { return receivedBy; }
    public Instant getReceivedAt() { return receivedAt; }
    public Instant getRequestedAt() { return requestedAt; }
    public UUID getClosedBy() { return closedBy; }
    public Instant getClosedAt() { return closedAt; }
}
