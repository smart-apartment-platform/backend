package vn.edu.srp.billing.entity;

import jakarta.persistence.*;

import java.time.Instant;

/** Danh muc loai phi (muc 4.2 Fee Configuration). Man hinh quan ly thuoc spec D. */
@Entity
@Table(name = "fee_type")
public class FeeType {

    @Id private String code;
    @Column(nullable = false) private String name;
    @Column(nullable = false) private String unit;
    @Column(name = "unit_price", nullable = false) private long unitPrice;
    @Column(nullable = false) private boolean active = true;
    @Column(name = "created_at", nullable = false) private Instant createdAt = Instant.now();

    protected FeeType() { }

    public FeeType(String code, String name, String unit, long unitPrice) {
        this.code = code; this.name = name; this.unit = unit; this.unitPrice = unitPrice;
    }

    /** P0-2: ban quan ly sua ten, don vi, don gia, bat/tat. Ma loai phi khong doi (hoa don cu tham chieu). */
    public void update(String name, String unit, long unitPrice, boolean active) {
        this.name = name; this.unit = unit; this.unitPrice = unitPrice; this.active = active;
    }

    public String getCode() { return code; }
    public String getName() { return name; }
    public String getUnit() { return unit; }
    public long getUnitPrice() { return unitPrice; }
    public boolean isActive() { return active; }
}
