package vn.edu.srp.residence;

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

    @Column(name = "head_name", nullable = false)
    private String headName;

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

    public Household(String apartmentCode, String headName, LocalDate moveInDate, String status) {
        this.id = UUID.randomUUID();
        this.apartmentCode = apartmentCode;
        this.headName = headName;
        this.moveInDate = moveInDate;
        this.status = status;
    }

    public UUID getId() { return id; }
    public String getApartmentCode() { return apartmentCode; }
    public String getHeadName() { return headName; }
    public LocalDate getMoveInDate() { return moveInDate; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public List<HouseholdMember> getMembers() { return members; }

    void setApartmentCode(String apartmentCode) { this.apartmentCode = apartmentCode; }
    void setHeadName(String headName) { this.headName = headName; }
    void setMoveInDate(LocalDate moveInDate) { this.moveInDate = moveInDate; }
    void setStatus(String status) { this.status = status; }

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
