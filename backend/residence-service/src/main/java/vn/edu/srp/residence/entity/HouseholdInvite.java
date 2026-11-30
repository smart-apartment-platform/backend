package vn.edu.srp.residence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Ma moi tao tai khoan cho thanh vien so ho (bang `residence.household_invite` — V34). */
@Entity
@Table(name = "household_invite")
public class HouseholdInvite {

    @Id
    private String code;

    @Column(name = "resident_id", nullable = false)
    private UUID residentId;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    protected HouseholdInvite() {
        // JPA
    }

    public HouseholdInvite(String code, UUID residentId, UUID createdBy, Instant expiresAt) {
        this.code = code;
        this.residentId = residentId;
        this.createdBy = createdBy;
        this.expiresAt = expiresAt;
    }

    public String getCode() { return code; }
    public UUID getResidentId() { return residentId; }
    public UUID getCreatedBy() { return createdBy; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getUsedAt() { return usedAt; }

    public void markUsed(Instant luc) { this.usedAt = luc; }
}
