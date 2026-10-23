package vn.edu.srp.billing.dto;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
/**
 * Dong dien/nuoc gui kem chiSoCu + chiSoMoi thi server tu tinh soLuong va amount
 * (bo qua amount client gui); donGia bo trong = lay fee_type.unit_price.
 */
public record ItemRequest(@NotBlank @Size(max = 100) String name,
                          @PositiveOrZero long amount,
                          @NotBlank @Size(max = 30) String feeTypeCode,
                          @PositiveOrZero @DecimalMax("99999999") @Digits(integer = 8, fraction = 2) BigDecimal chiSoCu,
                          @PositiveOrZero @DecimalMax("99999999") @Digits(integer = 8, fraction = 2) BigDecimal chiSoMoi,
                          @Positive @Max(10_000_000) Long donGia) {
    public ItemRequest(String name, long amount, String feeTypeCode) {
        this(name, amount, feeTypeCode, null, null, null);
    }
}
