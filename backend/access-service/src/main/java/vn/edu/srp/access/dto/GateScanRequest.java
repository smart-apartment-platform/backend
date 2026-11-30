package vn.edu.srp.access.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import vn.edu.srp.access.service.ScanService;

/**
 * Than POST /security/gate/scan. `code` KHONG @NotBlank: ma rong van phai di toi ScanService
 * de bi tu choi "thieu ma" VA duoc ghi lai — moi lan quet that bai la dau vet an ninh.
 */
public record GateScanRequest(
        @Size(max = 64) String code,
        @NotNull @Pattern(regexp = "IN|OUT") String direction,
        @Size(max = 50) String gate) {
}
