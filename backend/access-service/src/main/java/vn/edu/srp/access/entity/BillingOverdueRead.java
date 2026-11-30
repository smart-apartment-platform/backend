package vn.edu.srp.access.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Ban doc cac hoa don dang qua han tu billing.events.
 *
 * <p>Bang nay chi giu cac hoa don dang qua han; khi billing phat
 * {@code payment.received} voi trang thai PAID (hoac {@code invoice.cancelled}),
 * dong tuong ung duoc xoa. Khoa theo invoice de mot can co the co nhieu ky no
 * va chi duoc mo lai khi tat ca cac ky da duoc xu ly.
 */
@Entity
@Table(name = "billing_overdue_read")
public class BillingOverdueRead {

    @Id
    @Column(name = "invoice_id", length = 100, nullable = false)
    private String invoiceId;

    @Column(name = "apartment_code", length = 50, nullable = false)
    private String apartmentCode;

    @Column(name = "period", length = 7)
    private String period;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected BillingOverdueRead() {
        // JPA
    }

    public BillingOverdueRead(String invoiceId, String apartmentCode, String period, Instant updatedAt) {
        this.invoiceId = invoiceId;
        this.apartmentCode = apartmentCode;
        this.period = period;
        this.updatedAt = updatedAt;
    }

    public String getInvoiceId() { return invoiceId; }
    public String getApartmentCode() { return apartmentCode; }
    public String getPeriod() { return period; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void refresh(String apartmentCode, String period, Instant updatedAt) {
        this.apartmentCode = apartmentCode;
        this.period = period;
        this.updatedAt = updatedAt;
    }
}
