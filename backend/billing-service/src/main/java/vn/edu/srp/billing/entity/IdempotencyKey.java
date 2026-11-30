package vn.edu.srp.billing.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

@Entity
@Table(name = "idempotency_key")
public class IdempotencyKey {

    @Id @Column(name = "key") private String key;
    @Column(nullable = false) private String endpoint;
    @Column(name = "request_hash", nullable = false) private String requestHash;
    @Column(name = "status_code") private Short statusCode;
    @JdbcTypeCode(SqlTypes.JSON) @Column(name = "response_body") private String responseBody;
    @Column(name = "created_at", nullable = false) private Instant createdAt = Instant.now();

    protected IdempotencyKey() { }

    public IdempotencyKey(String key, String endpoint, String requestHash, int statusCode, String responseBody) {
        this.key = key; this.endpoint = endpoint; this.requestHash = requestHash;
        this.statusCode = (short) statusCode; this.responseBody = responseBody;
    }

    public String getKey() { return key; }
    public String getEndpoint() { return endpoint; }
    public String getRequestHash() { return requestHash; }
    public Short getStatusCode() { return statusCode; }
    public String getResponseBody() { return responseBody; }
}
