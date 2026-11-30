package vn.edu.srp.billing.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

/**
 * Nhat ky MOI IPN nhan tu MoMo, ke ca IPN khong khop giao dich nao (mo coi) va IPN khong qua duoc
 * chu ky. Bang billing.payment_ipn_log da duoc tao o V6__payment_idempotency.sql.
 *
 * <p>Ly do ton tai: /payments/momo/ipn tra 204 cho moi thu no khong xu ly duoc, nen mot IPN bi bo
 * qua khong de lai gi ca — trong khi phia MoMo tien CO THE da tru cua khach. Bang nay la doi
 * chung duy nhat de doi soat voi sao ke MoMo: match theo orderId, amount, transId. {@code
 * raw_body} la ket qua cua Map<String, String> binding, khong byte-identical voi body MoMo gui
 * (vi JSON numbers duoc coerce thanh String), nen khong the kiem chung chu ky byte-exact. De
 * kiem chung byte-exact, can doc raw_body la raw String tai controller.
 */
@Entity
@Table(name = "payment_ipn_log")
public class PaymentIpnLog {

    @Id
    private UUID id;

    /** VARCHAR(50) va CO THE NULL: mot IPN mo coi khong buoc phai co orderId ta hieu duoc. */
    @Column(name = "order_id")
    private String orderId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "raw_body", nullable = false)
    private String rawBody;

    /** Da khop duoc mot hang payment hay chua. false = tien co the nam ngoai he thong. */
    @Column(nullable = false)
    private boolean matched;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt = Instant.now();

    protected PaymentIpnLog() { }

    public PaymentIpnLog(String orderId, String rawBody, boolean matched) {
        this.id = UUID.randomUUID();
        this.orderId = orderId;
        this.rawBody = rawBody;
        this.matched = matched;
    }

    public UUID getId() { return id; }
    public String getOrderId() { return orderId; }
    public String getRawBody() { return rawBody; }
    public boolean isMatched() { return matched; }
    public Instant getReceivedAt() { return receivedAt; }
}
