package vn.edu.srp.billing.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "apartment_read")
public class ApartmentRead {
    @Id private String code;
    private String block;
    @Column(name = "monthly_fee", nullable = false) private long monthlyFee;
    @Column(nullable = false) private String status;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt = Instant.now();

    protected ApartmentRead() { }
    public ApartmentRead(String code, String block, long monthlyFee, String status) {
        this.code = code; this.block = block; this.monthlyFee = monthlyFee; this.status = status;
    }
    public String getCode() { return code; }
    public String getBlock() { return block; }
    public long getMonthlyFee() { return monthlyFee; }
    public String getStatus() { return status; }
    public void apply(String block, long monthlyFee, String status) {
        this.block = block; this.monthlyFee = monthlyFee; this.status = status; this.updatedAt = Instant.now();
    }
}
