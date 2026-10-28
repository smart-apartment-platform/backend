package vn.edu.srp.identity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/** Nguoi dung cua he thong (bang `identity.app_user` — xem V2__auth.sql). */
@Entity
@Table(name = "app_user")
public class AppUser {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true)
    private String username;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    private String email;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    // Goi P1 #7 (V5): so lan sai mat khau LIEN TIEP va thoi diem het tam khoa.
    @Column(name = "failed_login_count", nullable = false)
    private int failedLoginCount;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    // Admin bat/tat tro ly AI theo tai khoan (V6).
    @Column(name = "ai_agent_enabled", nullable = false)
    private boolean aiAgentEnabled = true;

    // Han muc tro ly AI ghi de theo tai khoan (V7); null = theo vai tro.
    @Column(name = "ai_daily_message_limit")
    private Integer aiDailyMessageLimit;

    @Column(name = "ai_daily_token_limit")
    private Integer aiDailyTokenLimit;

    // Muc 9.2 chi co 4 vai tro co dinh nen luu thang ma vai tro; khong can entity
    // `Role` rieng. EAGER vi moi lan doc user (dang nhap, refresh) deu can vai tro
    // de dua vao claim `roles`.
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "user_role", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "role_code", nullable = false)
    private Set<String> roles = new LinkedHashSet<>();

    protected AppUser() {
        // JPA
    }

    AppUser(String username, String passwordHash, String fullName, String email, Set<String> roles) {
        this.id = UUID.randomUUID();
        this.username = username;
        this.passwordHash = passwordHash;
        this.fullName = fullName;
        this.email = email;
        this.roles = new LinkedHashSet<>(roles);
    }

    public UUID getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public Set<String> getRoles() {
        return roles;
    }

    public String getFullName() {
        return fullName;
    }

    public String getEmail() {
        return email;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public int getFailedLoginCount() {
        return failedLoginCount;
    }

    public boolean isAiAgentEnabled() {
        return aiAgentEnabled;
    }

    public Instant getLockedUntil() {
        return lockedUntil;
    }

    boolean isLockedAt(Instant now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    /**
     * Ghi nhan mot lan sai mat khau. Du {@code maxFailures} lan lien tiep thi khoa toi
     * {@code now + lockFor} va dem ve 0. Tra ve true neu lan nay lam tai khoan bi khoa.
     */
    boolean recordFailedLogin(Instant now, int maxFailures, java.time.Duration lockFor) {
        failedLoginCount++;
        if (failedLoginCount >= maxFailures) {
            failedLoginCount = 0;
            lockedUntil = now.plus(lockFor);
            return true;
        }
        return false;
    }

    /** Xoa dem sai va khoa. Tra ve true neu co gi thay doi (de khoi ghi DB thua). */
    boolean clearLoginFailures() {
        boolean changed = failedLoginCount != 0 || lockedUntil != null;
        failedLoginCount = 0;
        lockedUntil = null;
        return changed;
    }

    // --- Thay doi trang thai (dung cho quan tri tai khoan, muc 9.2) ------------
    // Khong co setter cho `username` va `id`: doi dinh danh cua mot tai khoan da ton
    // tai lam hong moi tham chieu tu dich vu khac (cu dan, hoa don deu tro toi userId).

    void setFullName(String fullName) {
        this.fullName = fullName;
    }

    void setEmail(String email) {
        this.email = email;
    }

    void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Integer getAiDailyMessageLimit() {
        return aiDailyMessageLimit;
    }

    public Integer getAiDailyTokenLimit() {
        return aiDailyTokenLimit;
    }

    void setAiQuota(Integer messageLimit, Integer tokenLimit) {
        this.aiDailyMessageLimit = messageLimit;
        this.aiDailyTokenLimit = tokenLimit;
    }

    void setAiAgentEnabled(boolean aiAgentEnabled) {
        this.aiAgentEnabled = aiAgentEnabled;
    }

    void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    /** Thay TOAN BO tap vai tro — man hinh quan tri gui len danh sach vai tro cuoi cung. */
    void setRoles(Set<String> roles) {
        this.roles.clear();
        this.roles.addAll(roles);
    }
}
