package vn.edu.srp.access;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Ban sao cuc bo cua mot luot khach, dung tu Kafka `visitor.events` (spec muc 3.2, 5).
 * Cong doi chieu tren bang nay, KHONG goi sang residence-service (spec muc 2.2).
 */
@Entity
@Table(name = "visitor_read")
public class VisitorRead {

    @Id
    @Column(name = "ma")
    private String code;

    @Column(name = "ho_ten", nullable = false)
    private String fullName;

    @Column(name = "apartment_code", nullable = false)
    private String apartmentCode;

    @Column(name = "bien_so_xe")
    private String plateNumber;

    @Column(name = "hieu_luc_tu", nullable = false)
    private Instant validFrom;

    @Column(name = "hieu_luc_den", nullable = false)
    private Instant validTo;

    /** Dat true khi nhan duoc `visitor.cancelled` (Task 3). */
    @Column(name = "da_huy", nullable = false)
    private boolean cancelled = false;

    protected VisitorRead() {
        // JPA
    }

    VisitorRead(String code, String fullName, String apartmentCode, String plateNumber,
                Instant validFrom, Instant validTo) {
        this.code = code;
        this.fullName = fullName;
        this.apartmentCode = apartmentCode;
        this.plateNumber = plateNumber;
        this.validFrom = validFrom;
        this.validTo = validTo;
    }

    public String getCode() { return code; }
    public String getFullName() { return fullName; }
    public String getApartmentCode() { return apartmentCode; }
    public String getPlateNumber() { return plateNumber; }
    public Instant getValidFrom() { return validFrom; }
    public Instant getValidTo() { return validTo; }
    public boolean isCancelled() { return cancelled; }

    void markCancelled() { this.cancelled = true; }

    // Cap nhat cho lan `visitor.invited` thu hai tro di (Kafka giao it nhat mot lan, Task 3).
    // KHONG dong cham den cancelled: neu message invited nay la ban giao lai cua ban tin da xu ly
    // truoc do (dung noi dung), va giua chung da nhan duoc visitor.cancelled, thi ghi de cancelled
    // ve false se hoi sinh mot luot tham da bi huy — sai voi hanh vi bat buoc so 3.
    void apply(String fullName, String apartmentCode, String plateNumber, Instant validFrom, Instant validTo) {
        this.fullName = fullName;
        this.apartmentCode = apartmentCode;
        this.plateNumber = plateNumber;
        this.validFrom = validFrom;
        this.validTo = validTo;
    }
}
