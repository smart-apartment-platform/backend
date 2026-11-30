package vn.edu.srp.residence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Can ho trong toa nha (bang `residence.apartment` — xem V3__apartment.sql). */
@Entity
@Table(name = "apartment")
public class Apartment {

    @Id
    private UUID id;

    /** Ma can ho dang "A1-101" — trung dinh dang voi resident.apartment_code. */
    @Column(nullable = false, unique = true)
    private String code;

    @Column(nullable = false)
    private String block;

    @Column(nullable = false)
    private short floor;

    @Column(name = "area_sqm", nullable = false)
    private BigDecimal areaSqm;

    @Column(nullable = false)
    private short bedrooms;

    @Column(nullable = false)
    private short bathrooms;

    @Column(nullable = false)
    private String status;

    /** Phi hang thang, don vi VND (khong phai nghin dong). */
    @Column(name = "monthly_fee", nullable = false)
    private long monthlyFee;

    private String note;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected Apartment() {
        // JPA
    }

    public Apartment(String code, String block, short floor, BigDecimal areaSqm, short bedrooms,
              short bathrooms, String status, long monthlyFee, String note) {
        this.id = UUID.randomUUID();
        this.code = code;
        this.block = block;
        this.floor = floor;
        this.areaSqm = areaSqm;
        this.bedrooms = bedrooms;
        this.bathrooms = bathrooms;
        this.status = status;
        this.monthlyFee = monthlyFee;
        this.note = note;
    }

    public UUID getId() { return id; }
    public String getCode() { return code; }
    public String getBlock() { return block; }
    public short getFloor() { return floor; }
    public BigDecimal getAreaSqm() { return areaSqm; }
    public short getBedrooms() { return bedrooms; }
    public short getBathrooms() { return bathrooms; }
    public String getStatus() { return status; }
    public long getMonthlyFee() { return monthlyFee; }
    public String getNote() { return note; }
    public Instant getCreatedAt() { return createdAt; }

    // Khong co setter cho `id` va `code`: ma can ho la thu cu dan, hoa don va phuong tien
    // deu tham chieu toi — doi no la lam dut lien ket o bon noi khac.

    public void setBlock(String block) { this.block = block; }
    public void setFloor(short floor) { this.floor = floor; }
    public void setAreaSqm(BigDecimal areaSqm) { this.areaSqm = areaSqm; }
    public void setBedrooms(short bedrooms) { this.bedrooms = bedrooms; }
    public void setBathrooms(short bathrooms) { this.bathrooms = bathrooms; }
    public void setStatus(String status) { this.status = status; }
    public void setMonthlyFee(long monthlyFee) { this.monthlyFee = monthlyFee; }
    public void setNote(String note) { this.note = note; }
}
