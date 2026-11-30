package vn.edu.srp.residence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.util.UUID;

/** Thanh vien ho gia dinh (bang `residence.household_member` — xem V4__household.sql). */
@Entity
@Table(name = "household_member")
public class HouseholdMember {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "household_id", nullable = false)
    private Household household;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(name = "is_head", nullable = false)
    private boolean head;

    /** Có thể null với các thành viên được nhập từ chức năng quản lý hộ cũ. */
    @Column(name = "resident_id")
    private UUID residentId;

    @Column
    private String relation;

    @Column(nullable = false)
    private LocalDate dob;

    private String phone;

    private String job;

    protected HouseholdMember() {
        // JPA
    }

    public HouseholdMember(String fullName, boolean head, String relation, LocalDate dob, String phone, String job) {
        this.id = UUID.randomUUID();
        this.fullName = fullName;
        this.head = head;
        this.relation = relation;
        this.dob = dob;
        this.phone = phone;
        this.job = job;
    }

    public HouseholdMember(String fullName, String relation, LocalDate dob, String phone, String job) {
        this(fullName, false, relation, dob, phone, job);
    }

    public UUID getId() { return id; }
    public Household getHousehold() { return household; }
    public String getFullName() { return fullName; }
    public boolean isHead() { return head; }
    public UUID getResidentId() { return residentId; }
    public String getRelation() { return relation; }
    public LocalDate getDob() { return dob; }
    public String getPhone() { return phone; }
    public String getJob() { return job; }

    void setHousehold(Household household) { this.household = household; }
    public void setResidentId(UUID residentId) { this.residentId = residentId; }
    void setFullName(String fullName) { this.fullName = fullName; }
    void setHead(boolean head) { this.head = head; }
    void setRelation(String relation) { this.relation = relation; }
    void setDob(LocalDate dob) { this.dob = dob; }
    void setPhone(String phone) { this.phone = phone; }
    void setJob(String job) { this.job = job; }
}
