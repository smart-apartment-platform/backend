package vn.edu.srp.billing.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import vn.edu.srp.billing.service.OverdueReminderJob;

/** Hoa don dich vu (bang billing.invoice — xem V2__billing.sql). */
@Entity
@Table(name = "invoice")
public class Invoice {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true)
    private String code;

    @Column(name = "apartment_code", nullable = false)
    private String apartmentCode;

    @Column(nullable = false)
    private String period;

    @Column(nullable = false)
    private String status;

    @Column(name = "issue_date", nullable = false)
    private LocalDate issueDate;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(name = "total_amount", nullable = false)
    private long totalAmount;

    private String note;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "due_soon_notified_at")
    private Instant dueSoonNotifiedAt;

    @Column(name = "overdue_reminded_at")
    private Instant overdueRemindedAt;

    @Column(name = "overdue_reminder_count", nullable = false)
    private int overdueReminderCount;

    // Item thuoc cung mot cum du lieu voi hoa don nen dung cascade + orphanRemoval.
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "invoice_id", nullable = false)
    @OrderBy("sortOrder")
    private List<InvoiceItem> items = new ArrayList<>();

    protected Invoice() { }

    public Invoice(String code, String apartmentCode, String period, String status,
            LocalDate issueDate, LocalDate dueDate, long totalAmount, String note) {
        this.id = UUID.randomUUID();
        this.code = code;
        this.apartmentCode = apartmentCode;
        this.period = period;
        this.status = status;
        this.issueDate = issueDate;
        this.dueDate = dueDate;
        this.totalAmount = totalAmount;
        this.note = note;
    }

    public UUID getId() { return id; }
    public String getCode() { return code; }
    public String getApartmentCode() { return apartmentCode; }
    public String getPeriod() { return period; }
    public String getStatus() { return status; }
    public LocalDate getIssueDate() { return issueDate; }
    public LocalDate getDueDate() { return dueDate; }
    public long getTotalAmount() { return totalAmount; }
    public String getNote() { return note; }
    public Instant getCreatedAt() { return createdAt; }
    public List<InvoiceItem> getItems() { return items; }
    public Instant getDueSoonNotifiedAt() { return dueSoonNotifiedAt; }
    public Instant getOverdueRemindedAt() { return overdueRemindedAt; }
    public int getOverdueReminderCount() { return overdueReminderCount; }

    /**
     * Trang thai khi roi PROCESSING. Tinh LAI tu due_date chu khong nho trang thai cu:
     * tranh phai them cot, va tranh hoa don da qua han quay ve UNPAID.
     */
    public String statusAfterProcessing() {
        return dueDate.isBefore(LocalDate.now()) ? "OVERDUE" : "UNPAID";
    }

    // Khong co setter cho id/code/apartmentCode/period — la khoa dinh danh.
    public void setStatus(String status) { this.status = status; }
    public void setDueDate(LocalDate dueDate) { this.dueDate = dueDate; }
    public void setNote(String note) { this.note = note; }
    public void setTotalAmount(long totalAmount) { this.totalAmount = totalAmount; }
    public void setDueSoonNotifiedAt(Instant t) { this.dueSoonNotifiedAt = t; }
    /** Ghi nhan mot lan nhac lai qua han (OverdueReminderJob). */
    public void markOverdueReminded(Instant t) { this.overdueRemindedAt = t; this.overdueReminderCount++; }
    public void replaceItems(List<InvoiceItem> ns) { this.items.clear(); this.items.addAll(ns); }
}
