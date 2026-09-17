package vn.edu.srp.residence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Mot luot khach tham (bang `residence.visitor` — xem V11__visitor.sql). */
@Entity
@Table(name = "visitor")
public class Visitor {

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
     * CHI hai gia tri: HIEU_LUC | DA_HUY. HET_HAN suy ra tu hieu_luc_den luc doc, khong
     * luu cot — va "da dung" thuoc ve access-service, khong thuoc bang nay (spec muc 2).
     */
    @Column(name = "trang_thai", nullable = false)
    private String status;

    @Column(name = "ghi_chu")
    private String note;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected Visitor() {
        // JPA
    }

    Visitor(String code, String fullName, String phoneNumber, String plateNumber, String apartmentCode,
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
        this.status = "HIEU_LUC";
        this.note = note;
    }

    public UUID getId() { return id; }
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

    // Khong co setter cho `id`, `ma` (ngoai doiMa) hay cac truong con lai: mot luot khach
    // la ban ghi lich su, sua tay cac truong nghiep vu se lam sai lich su thuc te.

    void setStatus(String status) { this.status = status; }

    /** Sinh lai ma khi dung UNIQUE(ma) — xem VisitorService.saveWithUniqueCode. */
    void changeCode(String newCode) { this.code = newCode; }
}
