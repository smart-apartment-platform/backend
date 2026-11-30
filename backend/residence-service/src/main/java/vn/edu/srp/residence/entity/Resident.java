package vn.edu.srp.residence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Cu dan cua chung cu (bang `residence.resident` — xem V2__resident.sql + V5__verification.sql). */
@Entity
@Table(name = "resident")
public class Resident {

    @Id
    private UUID id;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(nullable = false)
    private String block;

    @Column(name = "apartment_code", nullable = false)
    private String apartmentCode;

    private String phone;

    private String email;

    /** CCCD/CMND — khoa tu nhien KHI CO (partial unique, V29). Tre em co the khong co. */
    @Column(name = "id_card")
    private String idCard;

    @Column(nullable = false)
    private String gender;

    @Column(nullable = false)
    private String status;

    @Column(name = "join_date", nullable = false)
    private LocalDate joinDate;

    @Column(name = "avatar_url")
    private String avatarUrl;

    /** Tai khoan dang nhap tuong ung ben identity-service. Null neu ho so tao tay. */
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    // -------------------------------------------------------------------------
    // Cac truong them tu V6__verification.sql (OCR CCCD)
    //
    // user_id KHONG nam o day: no da duoc them tu V5__resident_user_link.sql cung voi
    // partial unique index idx_resident_user_id.
    // -------------------------------------------------------------------------

    /**
     * Trang thai xac thuc CCCD.
     * NOT_VERIFIED → PENDING_VERIFICATION → VERIFIED / VERIFICATION_FAILED
     */
    @Column(name = "verification_status", nullable = false)
    private String verificationStatus = "NOT_VERIFIED";

    /** Ngay sinh lay tu OCR CCCD. */
    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;

    /** Quoc tich lay tu OCR CCCD. */
    @Column(name = "nationality")
    private String nationality;

    /** Que quan lay tu OCR CCCD. */
    @Column(name = "hometown")
    private String hometown;

    /** Dia chi thuong tru lay tu OCR CCCD. */
    @Column(name = "address")
    private String address;

    /** Ngay cap CCCD. */
    @Column(name = "issue_date")
    private LocalDate issueDate;

    /** Ngay het han CCCD (co the null). */
    @Column(name = "expiry_date")
    private LocalDate expiryDate;

    /** Thoi diem xac thuc thanh cong. */
    @Column(name = "verified_at")
    private Instant verifiedAt;

    // --- Dang ky khuon mat (V22) --------------------------------------------
    // Chi la co hien thi. Vector nam o schema `ai` do ai-service so huu.

    // short (khong phai int) de khop SMALLINT o V22. Duoi ddl-auto=validate,
    // Hibernate map int -> INTEGER va se tu choi khoi dong voi cot smallint.
    // Cung khuon voi Apartment.floor/bedrooms/bathrooms trong cung package.
    @Column(name = "face_enrolled_count", nullable = false)
    private short faceEnrolledCount = 0;

    @Column(name = "face_enrolled_at")
    private Instant faceEnrolledAt;

    /** userId nguoi dang ky khuon mat gan nhat (V29) — chu ho co the dang ky thay. */
    @Column(name = "face_enrolled_by")
    private UUID faceEnrolledBy;

    /** Luc chu ho xac nhan da duoc thanh vien dong y dang ky khuon mat (V29). */
    @Column(name = "face_consent_at")
    private Instant faceConsentAt;

    /** P1 #2 (V38): cu dan tu tat/bat nhan ban sao thong bao qua email. Khan cap van luon gui. */
    @Column(name = "email_notifications", nullable = false)
    private boolean emailNotifications = true;

    protected Resident() {
        // JPA
    }

    public Resident(String fullName, String block, String apartmentCode, String phone, String email,
             String idCard, String gender, String status, LocalDate joinDate, String avatarUrl) {
        this.id = UUID.randomUUID();
        this.fullName = fullName;
        this.block = block;
        this.apartmentCode = apartmentCode;
        this.phone = phone;
        this.email = email;
        this.idCard = idCard;
        this.gender = gender;
        this.status = status;
        this.joinDate = joinDate;
        this.avatarUrl = avatarUrl;
        this.verificationStatus = "NOT_VERIFIED";
    }

    public UUID getId() { return id; }
    public String getFullName() { return fullName; }
    public String getBlock() { return block; }
    public String getApartmentCode() { return apartmentCode; }
    public String getPhone() { return phone; }
    public String getEmail() { return email; }
    public String getIdCard() { return idCard; }
    public String getGender() { return gender; }
    public String getStatus() { return status; }
    public LocalDate getJoinDate() { return joinDate; }
    public String getAvatarUrl() { return avatarUrl; }
    public UUID getUserId() { return userId; }
    public Instant getCreatedAt() { return createdAt; }
    public String getVerificationStatus() { return verificationStatus; }
    public LocalDate getDateOfBirth() { return dateOfBirth; }
    public String getNationality() { return nationality; }
    public String getHometown() { return hometown; }
    public String getAddress() { return address; }
    public LocalDate getIssueDate() { return issueDate; }
    public LocalDate getExpiryDate() { return expiryDate; }
    public Instant getVerifiedAt() { return verifiedAt; }
    /** Tra ve int cho goi y de dung: short lam moi cho goi phai ep kieu. */
    public int getFaceEnrolledCount() { return faceEnrolledCount; }
    public Instant getFaceEnrolledAt() { return faceEnrolledAt; }
    public UUID getFaceEnrolledBy() { return faceEnrolledBy; }
    public Instant getFaceConsentAt() { return faceConsentAt; }
    public boolean isEmailNotifications() { return emailNotifications; }

    // --- Thay doi ------------------------------------------------------------
    // Khong co setter cho `id` va `idCard`: id la tham chieu cua cac dich vu khac,
    // con CCCD doi nghia la mot con nguoi khac chu khong phai sua thong tin.

    public void setFullName(String fullName) { this.fullName = fullName; }
    public void setBlock(String block) { this.block = block; }
    public void setApartmentCode(String apartmentCode) { this.apartmentCode = apartmentCode; }
    public void setPhone(String phone) { this.phone = phone; }
    public void setEmail(String email) { this.email = email; }
    public void setGender(String gender) { this.gender = gender; }
    public void setStatus(String status) { this.status = status; }
    public void setJoinDate(LocalDate joinDate) { this.joinDate = joinDate; }
    public void setAvatarUrl(String avatarUrl) { this.avatarUrl = avatarUrl; }
    public void setUserId(UUID userId) { this.userId = userId; }
    public void setVerificationStatus(String verificationStatus) { this.verificationStatus = verificationStatus; }
    public void setDateOfBirth(LocalDate dateOfBirth) { this.dateOfBirth = dateOfBirth; }
    public void setNationality(String nationality) { this.nationality = nationality; }
    public void setHometown(String hometown) { this.hometown = hometown; }
    public void setAddress(String address) { this.address = address; }
    public void setIssueDate(LocalDate issueDate) { this.issueDate = issueDate; }
    public void setExpiryDate(LocalDate expiryDate) { this.expiryDate = expiryDate; }
    public void setVerifiedAt(Instant verifiedAt) { this.verifiedAt = verifiedAt; }

    public void setFaceEnrolledBy(UUID faceEnrolledBy) { this.faceEnrolledBy = faceEnrolledBy; }
    public void setFaceConsentAt(Instant faceConsentAt) { this.faceConsentAt = faceConsentAt; }
    public void setEmailNotifications(boolean emailNotifications) { this.emailNotifications = emailNotifications; }

    /** Dat ca hai cung luc. Xoa dang ky thi goi setFaceEnrolled(0, null). */
    public void setFaceEnrolled(int soLuong, Instant luc) {
        this.faceEnrolledCount = (short) soLuong;
        this.faceEnrolledAt = luc;
    }
}
