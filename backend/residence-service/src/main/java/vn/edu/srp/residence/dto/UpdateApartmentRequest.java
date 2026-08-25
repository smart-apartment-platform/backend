package vn.edu.srp.residence.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Cap nhat mot phan: truong nao null thi giu nguyen.
 *
 * <p>Khong co {@code code}: ma can ho la thu cu dan, hoa don va phuong tien deu tham
 * chieu toi — doi no la lam dut lien ket o bon noi khac.
 */
public record UpdateApartmentRequest(
        @Size(max = 10) String block,
        @Positive Short floor,
        @Positive BigDecimal areaSqm,
        @PositiveOrZero Short bedrooms,
        @Min(1) Short bathrooms,
        String status,
        @PositiveOrZero Long monthlyFee,
        @Size(max = 500) String note) {
}
