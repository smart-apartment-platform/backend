package vn.edu.srp.billing.dto;
import java.math.BigDecimal;
import java.util.UUID;
public record InvoiceItemResponse(UUID id, String name, long amount, String feeTypeCode,
                                  String unit, BigDecimal chiSoCu, BigDecimal chiSoMoi,
                                  BigDecimal soLuong, Long donGia) { }
