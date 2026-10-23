package vn.edu.srp.billing;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Danh muc loai phi dang dung — form hoa don lay don gia goi y cho dong dien/nuoc. */
@RestController
public class FeeTypeController {

    public record FeeTypeResponse(String code, String name, String unit, long unitPrice) { }

    private final FeeTypeRepository feeTypes;
    FeeTypeController(FeeTypeRepository feeTypes) { this.feeTypes = feeTypes; }

    @GetMapping("/fee-types")
    List<FeeTypeResponse> list(@RequestHeader("X-Roles") String roles) {
        InvoiceController.requireAdminAccess(roles);
        return feeTypes.findByActiveTrue().stream()
                .map(f -> new FeeTypeResponse(f.getCode(), f.getName(), f.getUnit(), f.getUnitPrice()))
                .toList();
    }
}
