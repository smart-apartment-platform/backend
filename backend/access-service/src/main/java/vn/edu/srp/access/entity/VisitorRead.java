package vn.edu.srp.access.entity;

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

    /** CHO_DUYET | HIEU_LUC | TU_CHOI | DA_HUY — trang thai SAU su kien gan nhat (V7). */
    @Column(name = "trang_thai", nullable = false)
    private String status;

    @Column(name = "qua_dem", nullable = false)
    private boolean overnight;

    @Column(name = "cccd_khach")
    private String guestIdCard;

    protected VisitorRead() {
        // JPA
    }

    public VisitorRead(String code, String fullName, String apartmentCode, String plateNumber,
                Instant validFrom, Instant validTo, String status) {
        this.code = code;
        this.fullName = fullName;
        this.apartmentCode = apartmentCode;
        this.plateNumber = plateNumber;
        this.validFrom = validFrom;
        this.validTo = validTo;
        this.status = status;
    }

    public VisitorRead(String code, String fullName, String apartmentCode, String plateNumber,
                Instant validFrom, Instant validTo, String status, boolean overnight, String guestIdCard) {
        this(code, fullName, apartmentCode, plateNumber, validFrom, validTo, status);
        this.overnight = overnight;
        this.guestIdCard = guestIdCard;
    }

    public boolean isOvernight() { return overnight; }
    public String getGuestIdCard() { return guestIdCard; }
    public String getCode() { return code; }
    public String getFullName() { return fullName; }
    public String getApartmentCode() { return apartmentCode; }
    public String getPlateNumber() { return plateNumber; }
    public Instant getValidFrom() { return validFrom; }
    public Instant getValidTo() { return validTo; }
    public String getStatus() { return status; }

    /**
     * Upsert tu mot su kien bat ky (Kafka giao it nhat mot lan).
     *
     * <p>DA_HUY va TU_CHOI la trang thai KET THUC: mot ban tin giao lai (cu hon) mang
     * HIEU_LUC khong duoc hoi sinh mot luot da bi huy/tu choi — cung ly do ban cu khong cho
     * apply() cham vao trang thai da huy cu.
     */
    public void apply(String fullName, String apartmentCode, String plateNumber, Instant validFrom, Instant validTo,
               String status) {
        apply(fullName, apartmentCode, plateNumber, validFrom, validTo, status, this.overnight, this.guestIdCard);
    }

    public void apply(String fullName, String apartmentCode, String plateNumber, Instant validFrom, Instant validTo,
               String status, boolean overnight, String guestIdCard) {
        this.overnight = overnight;
        this.guestIdCard = guestIdCard;
        this.fullName = fullName;
        this.apartmentCode = apartmentCode;
        this.plateNumber = plateNumber;
        this.validFrom = validFrom;
        this.validTo = validTo;
        if (!"DA_HUY".equals(this.status) && !"TU_CHOI".equals(this.status)) {
            this.status = status;
        }
    }
}
