package vn.edu.srp.billing.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "invoice_item")
public class InvoiceItem {
    @Id private UUID id;
    @Column(nullable = false) private String name;
    @Column(nullable = false) private long amount;
    @Column(name = "sort_order", nullable = false) private short sortOrder;
    @Column(name = "fee_type_code", nullable = false) private String feeTypeCode;
    // Chi dong dien/nuoc nhap chi so moi co cac cot nay (V8); don gia la snapshot luc lap hoa don.
    private String unit;
    @Column(name = "chi_so_cu") private BigDecimal chiSoCu;
    @Column(name = "chi_so_moi") private BigDecimal chiSoMoi;
    @Column(name = "so_luong") private BigDecimal soLuong;
    @Column(name = "don_gia") private Long donGia;

    protected InvoiceItem() { }
    public InvoiceItem(String name, long amount, short sortOrder, String feeTypeCode) {
        this.id = UUID.randomUUID(); this.name = name; this.amount = amount;
        this.sortOrder = sortOrder; this.feeTypeCode = feeTypeCode;
    }
    public InvoiceItem(String name, long amount, short sortOrder, String feeTypeCode, String unit,
                BigDecimal chiSoCu, BigDecimal chiSoMoi, BigDecimal soLuong, Long donGia) {
        this(name, amount, sortOrder, feeTypeCode);
        this.unit = unit; this.chiSoCu = chiSoCu; this.chiSoMoi = chiSoMoi;
        this.soLuong = soLuong; this.donGia = donGia;
    }
    public UUID getId() { return id; }
    public String getName() { return name; }
    public long getAmount() { return amount; }
    public short getSortOrder() { return sortOrder; }
    public String getFeeTypeCode() { return feeTypeCode; }
    public String getUnit() { return unit; }
    public BigDecimal getChiSoCu() { return chiSoCu; }
    public BigDecimal getChiSoMoi() { return chiSoMoi; }
    public BigDecimal getSoLuong() { return soLuong; }
    public Long getDonGia() { return donGia; }
}
