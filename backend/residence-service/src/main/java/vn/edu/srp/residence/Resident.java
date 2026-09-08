package vn.edu.srp.residence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Cu dan cua chung cu (bang `residence.resident` — xem V2__resident.sql). */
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

    /** CCCD/CMND — khoa tu nhien, UNIQUE o tang database. */
    @Column(name = "id_card", nullable = false, unique = true)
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

    protected Resident() {
        // JPA
    }

    Resident(String fullName, String block, String apartmentCode, String phone, String email,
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

    // --- Thay doi ------------------------------------------------------------
    // Khong co setter cho `id` va `idCard`: id la tham chieu cua cac dich vu khac,
    // con CCCD doi nghia la mot con nguoi khac chu khong phai sua thong tin.

    void setFullName(String fullName) { this.fullName = fullName; }
    void setBlock(String block) { this.block = block; }
    void setApartmentCode(String apartmentCode) { this.apartmentCode = apartmentCode; }
    void setPhone(String phone) { this.phone = phone; }
    void setEmail(String email) { this.email = email; }
    void setGender(String gender) { this.gender = gender; }
    void setStatus(String status) { this.status = status; }
    void setJoinDate(LocalDate joinDate) { this.joinDate = joinDate; }
    void setAvatarUrl(String avatarUrl) { this.avatarUrl = avatarUrl; }
    void setUserId(UUID userId) { this.userId = userId; }
}
