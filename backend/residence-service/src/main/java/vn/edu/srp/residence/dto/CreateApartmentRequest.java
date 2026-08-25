package vn.edu.srp.residence.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record CreateApartmentRequest(
        // Dinh dang <toa>-<so>, vi du "A1-101" — trung voi resident.apartment_code.
        @NotBlank @Pattern(regexp = "^[A-Z]\\d?-\\d{3,4}$",
                message = "ma can ho phai dang A1-101 hoac A-101")
        @Size(max = 20) String code,

        @NotBlank @Size(max = 10) String block,
        @NotNull @Positive Short floor,
        @NotNull @Positive BigDecimal areaSqm,
        @NotNull @PositiveOrZero Short bedrooms,
        @NotNull @Min(1) Short bathrooms,
        @NotBlank String status,

        /** Don vi VND (khong phai nghin dong). */
        @NotNull @PositiveOrZero Long monthlyFee,

        @Size(max = 500) String note) {
}
