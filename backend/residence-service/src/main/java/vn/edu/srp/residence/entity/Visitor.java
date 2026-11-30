package vn.edu.srp.residence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;
import vn.edu.srp.residence.service.VisitorService;

/** Mot luot khach tham (bang `residence.visitor` — xem V21__visitor.sql, V23__visitor_duyet.sql). */
@Entity
@Table(name = "visitor")
public class Visitor {

    public static final String CHO_DUYET = "CHO_DUYET";
    public static final String HIEU_LUC = "HIEU_LUC";
    public static final String TU_CHOI = "TU_CHOI";
    static final String DA_HUY = "DA_HUY";
    public static final String CU_DAN = "CU_DAN";
    public static final String BAO_VE = "BAO_VE";

    @Id
    private UUID id;

    /** Chuoi trong QR, 12 ky tu — xem VisitorService.generateCode(). */
    @Column(name = "ma", nullable = false, unique = true)
    private String code;

    @Column(name = "ho_ten", nullable = false)
    private String fullName;

    @Column(name = "so_dien_thoai")
    private String phoneNumber;

    @Column(name = "bien_so_xe")
    private String plateNumber;

    @Column(name = "apartment_code", nullable = false)
    private String apartmentCode;

    // Khong dat khoa ngoai toi resident: luot khach la ban ghi lich su, xoa cu dan
    // khong duoc xoa theo dau vet ai da moi ai vao toa nha (spec muc 3.1).
    @Column(name = "nguoi_moi_id")
    private UUID inviterId;

    /** CU_DAN | BAO_VE. */
    @Column(name = "tao_boi", nullable = false)
    private String createdBy;

    @Column(name = "hieu_luc_tu", nullable = false)
    private Instant validFrom;

    @Column(name = "hieu_luc_den", nullable = false)
    private Instant validTo;

    /**
     * CHO_DUYET | HIEU_LUC | TU_CHOI | DA_HUY (V23). HET_HAN suy ra tu hieu_luc_den luc doc,
     * khong luu cot — va "da vao/da ra" thuoc ve access-service, khong thuoc bang nay.
     */
    @Column(name = "trang_thai", nullable = false)
    private String status;

    @Column(name = "ghi_chu")
    private String note;

    /** QUAN_LY | CU_DAN | BAO_VE_GOI_DIEN; ghi ca khi duyet lan khi tu choi. */
    @Column(name = "cach_duyet")
    private String approvalMethod;

    /** User id (X-User-Id) cua nguoi quyet dinh. Khong khoa ngoai — ban ghi lich su. */
    @Column(name = "nguoi_duyet_id")
    private UUID approverId;

    @Column(name = "duyet_luc")
    private Instant approvedAt;

    @Column(name = "ly_do_tu_choi")
    private String rejectReason;

    /** Khach o qua dem: bat buoc cccdKhach 12 so (V32). */
    @Column(name = "qua_dem", nullable = false)
    private boolean overnight;

    @Column(name = "cccd_khach")
    private String guestIdCard;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected Visitor() {
        // JPA
    }

    public Visitor(String code, String fullName, String phoneNumber, String plateNumber, String apartmentCode,
            UUID inviterId, String createdBy, Instant validFrom, Instant validTo, String note) {
        this.id = UUID.randomUUID();
        this.code = code;
        this.fullName = fullName;
        this.phoneNumber = phoneNumber;
        this.plateNumber = plateNumber;
        this.apartmentCode = apartmentCode;
        this.inviterId = inviterId;
        this.createdBy = createdBy;
        this.validFrom = validFrom;
        this.validTo = validTo;
        this.status = CHO_DUYET;
        this.note = note;
    }

    public Visitor(String code, String fullName, String phoneNumber, String plateNumber, String apartmentCode,
            UUID inviterId, String createdBy, Instant validFrom, Instant validTo, String note,
            boolean overnight, String guestIdCard) {
        this(code, fullName, phoneNumber, plateNumber, apartmentCode, inviterId, createdBy, validFrom, validTo, note);
        this.overnight = overnight;
        this.guestIdCard = guestIdCard;
    }

    public UUID getId() { return id; }
    public boolean isOvernight() { return overnight; }
    public String getGuestIdCard() { return guestIdCard; }
    public String getCode() { return code; }
    public String getFullName() { return fullName; }
    public String getPhoneNumber() { return phoneNumber; }
    public String getPlateNumber() { return plateNumber; }
    public String getApartmentCode() { return apartmentCode; }
    public UUID getInviterId() { return inviterId; }
    public String getCreatedBy() { return createdBy; }
    public Instant getValidFrom() { return validFrom; }
    public Instant getValidTo() { return validTo; }
    public String getStatus() { return status; }
    public String getNote() { return note; }
    public Instant getCreatedAt() { return createdAt; }
    public String getApprovalMethod() { return approvalMethod; }
    public UUID getApproverId() { return approverId; }
    public Instant getApprovedAt() { return approvedAt; }
    public String getRejectReason() { return rejectReason; }

    // Khong co setter cho `id`, `ma` (ngoai doiMa) hay cac truong con lai: mot luot khach
    // la ban ghi lich su, sua tay cac truong nghiep vu se lam sai lich su thuc te.

    public void setStatus(String status) { this.status = status; }

    /** Sinh lai ma khi dung UNIQUE(ma) — xem VisitorService.saveWithUniqueCode. */
    public void changeCode(String newCode) { this.code = newCode; }
}
