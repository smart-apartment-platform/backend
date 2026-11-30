package vn.edu.srp.billing.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payment")
public class Payment {
    @Id private UUID id;
    @Column(name = "invoice_id", nullable = false) private UUID invoiceId;
    @Column(nullable = false) private long amount;
    @Column(nullable = false) private String method;   // MANUAL | MOMO | BANK_TRANSFER
    @Enumerated(EnumType.STRING)
    @Column(name = "transfer_channel", length = 20) private BankTransferChannel transferChannel;
    @Column(nullable = false) private String status;   // PENDING | SUCCEEDED | FAILED
    @Column(name = "our_order_id") private String ourOrderId;
    @Column(name = "provider_txn_id") private String providerTxnId;
    @Column(name = "paid_at") private Instant paidAt;
    @JdbcTypeCode(SqlTypes.JSON) @Column(name = "raw_response") private String rawResponse;
    @Column(name = "created_at", nullable = false) private Instant createdAt = Instant.now();
    @Column(name = "pay_url") private String payUrl;
    @Column(name = "expires_at") private Instant expiresAt;

    protected Payment() { }
    public Payment(UUID invoiceId, long amount, String method, String status, String ourOrderId) {
        this.id = UUID.randomUUID(); this.invoiceId = invoiceId; this.amount = amount;
        this.method = method; this.status = status; this.ourOrderId = ourOrderId;
    }
    public UUID getId() { return id; }
    public UUID getInvoiceId() { return invoiceId; }
    public long getAmount() { return amount; }
    public String getMethod() { return method; }
    public BankTransferChannel getTransferChannel() { return transferChannel; }
    public String getStatus() { return status; }
    public String getOurOrderId() { return ourOrderId; }
    public String getProviderTxnId() { return providerTxnId; }
    public Instant getPaidAt() { return paidAt; }
    public Instant getCreatedAt() { return createdAt; }
    public String getPayUrl() { return payUrl; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setStatus(String s) { this.status = s; }
    public void setTransferChannel(BankTransferChannel channel) { this.transferChannel = channel; }
    public void setProviderTxnId(String t) { this.providerTxnId = t; }
    public void setPaidAt(Instant t) { this.paidAt = t; }
    public void setRawResponse(String r) { this.rawResponse = r; }
    public void setPayUrl(String payUrl) { this.payUrl = payUrl; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }

    /** Don MoMo con hieu luc de tai dung thay vi tao don moi. */
    public boolean stillValid() {
        return payUrl != null && expiresAt != null && expiresAt.isAfter(Instant.now());
    }
}
