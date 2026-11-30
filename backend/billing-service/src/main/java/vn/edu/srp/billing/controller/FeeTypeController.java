package vn.edu.srp.billing.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.entity.FeeType;
import vn.edu.srp.billing.repository.FeeTypeRepository;

/**
 * Danh muc loai phi — form hoa don lay don gia goi y cho dong dien/nuoc; man "Don gia" (P0-2)
 * cua ban quan ly xem ca loai da tat va sua tung dong.
 */
@RestController
public class FeeTypeController {

    public record FeeTypeResponse(String code, String name, String unit, long unitPrice, boolean active) {
        static FeeTypeResponse of(FeeType f) {
            return new FeeTypeResponse(f.getCode(), f.getName(), f.getUnit(), f.getUnitPrice(), f.isActive());
        }
    }

    /** Ca 4 truong bat buoc (Boolean/Long boc de phat hien thieu thay vi mac dinh false/0). */
    public record UpdateFeeTypeRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Size(max = 20) String unit,
            @NotNull @PositiveOrZero Long unitPrice,
            @NotNull Boolean active) { }

    private final FeeTypeRepository feeTypes;
    FeeTypeController(FeeTypeRepository feeTypes) { this.feeTypes = feeTypes; }

    @GetMapping("/fee-types")
    List<FeeTypeResponse> list(@RequestHeader("X-Roles") String roles) {
        if (!InvoiceController.isAdmin(roles)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen xem danh muc loai phi");
        }
        // Ban quan ly can thay ca loai da tat de bat lai; form hoa don tu loc active o client.
        return feeTypes.findAll().stream().map(FeeTypeResponse::of).toList();
    }

    @PutMapping("/fee-types/{code}")
    @Transactional
    FeeTypeResponse update(@PathVariable String code,
                           @RequestHeader("X-Roles") String roles,
                           @Valid @RequestBody UpdateFeeTypeRequest req) {
        if (!InvoiceController.isAdmin(roles)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen sua loai phi");
        }
        FeeType f = feeTypes.findById(code)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay loai phi " + code));
        f.update(req.name().trim(), req.unit().trim(), req.unitPrice(), req.active());
        return FeeTypeResponse.of(feeTypes.save(f));
    }
}
