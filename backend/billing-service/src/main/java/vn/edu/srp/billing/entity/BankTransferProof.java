package vn.edu.srp.billing.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "bank_transfer_proof")
public class BankTransferProof {
    @Id @Column(name = "payment_id") UUID paymentId;
    @Column(name = "uploaded_by", nullable = false) UUID uploadedBy;
    @Column(name = "mime_type", nullable = false, length = 20) public String mimeType;
    @Column(nullable = false) public byte[] content;
    @Column(name = "uploaded_at", nullable = false) Instant uploadedAt;
    protected BankTransferProof() {}
    public BankTransferProof(UUID paymentId, UUID userId, String mimeType, byte[] content) {
        this.paymentId = paymentId; this.uploadedBy = userId; this.mimeType = mimeType;
        this.content = content; this.uploadedAt = Instant.now();
    }
}
