package vn.edu.srp.residence.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** So dang ky thuong tru/tam tru (bang `residence.household` — xem V4__household.sql). */
@Entity
@Table(name = "household")
public class Household {

    @Id
    private UUID id;

    @Column(name = "apartment_code", nullable = false)
    private String apartmentCode;

    @Column(name = "move_in_date", nullable = false)
    private LocalDate moveInDate;

    @Column(nullable = false)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @OneToMany(mappedBy = "household", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<HouseholdMember> members = new ArrayList<>();

    protected Household() {
        // JPA
    }

    public Household(String apartmentCode, LocalDate moveInDate, String status) {
        this.id = UUID.randomUUID();
        this.apartmentCode = apartmentCode;
        this.moveInDate = moveInDate;
        this.status = status;
    }

    public UUID getId() { return id; }
    public String getApartmentCode() { return apartmentCode; }
    public LocalDate getMoveInDate() { return moveInDate; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public List<HouseholdMember> getMembers() { return members; }

    public void setApartmentCode(String apartmentCode) { this.apartmentCode = apartmentCode; }
    public void setMoveInDate(LocalDate moveInDate) { this.moveInDate = moveInDate; }
    public void setStatus(String status) { this.status = status; }

    public void addMember(HouseholdMember member) {
        members.add(member);
        member.setHousehold(this);
    }
    
    public void clearMembers() {
        for (HouseholdMember member : members) {
            member.setHousehold(null);
        }
        members.clear();
    }
}
