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
                          @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal chiSoCu,
                          @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal chiSoMoi,
                          @Positive Long donGia) {
    public ItemRequest(String name, long amount, String feeTypeCode) {
        this(name, amount, feeTypeCode, null, null, null);
    }
}
