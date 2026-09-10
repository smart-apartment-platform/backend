package vn.edu.srp.billing;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "invoice_item")
public class InvoiceItem {
    @Id private UUID id;
    @Column(nullable = false) private String name;
    @Column(nullable = false) private long amount;
    @Column(name = "sort_order", nullable = false) private short sortOrder;
    @Column(name = "fee_type_code", nullable = false) private String feeTypeCode;

    protected InvoiceItem() { }
    InvoiceItem(String name, long amount, short sortOrder, String feeTypeCode) {
        this.id = UUID.randomUUID(); this.name = name; this.amount = amount;
        this.sortOrder = sortOrder; this.feeTypeCode = feeTypeCode;
    }
    public UUID getId() { return id; }
    public String getName() { return name; }
    public long getAmount() { return amount; }
    public short getSortOrder() { return sortOrder; }
    public String getFeeTypeCode() { return feeTypeCode; }
}
