package vn.edu.srp.residence.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import vn.edu.srp.residence.service.VisitorService;

/**
 * apartmentCode CHI duoc dung khi nguoi goi la SECURITY/MANAGER. RESIDENT gui gi len day
 * cung bi VisitorService bo qua — ma can tra tu ho so cu dan theo X-User-Id, khong phai
 * tu than request (xem VisitorService.dangKy va spec muc 6.1).
 *
 * <p>Ten truong o day la ten key JSON body ma Frontend se gui len (Task 7). Chung da doi
 * sang tieng Anh trong dot rename: lam duoc vi man hinh do chua ton tai, nen chua co hop
 * dong nao de pha.
 */
public record CreateVisitorRequest(
        @NotBlank @Size(max = 100) String fullName,
        @Size(max = 20) String phone,
        @Size(max = 20) String plateNumber,
        @Size(max = 20) String apartmentCode,
        @NotNull Instant validFrom,
        @NotNull Instant validTo,
        @Size(max = 500) String note,
        /** Khach o qua dem (S4): bat buoc cccdKhach 12 so, toi da 7 ngay. */
        boolean quaDem,
        @Size(max = 12) String cccdKhach) {

    public CreateVisitorRequest(String fullName, String phone, String plateNumber, String apartmentCode,
                                Instant validFrom, Instant validTo, String note) {
        this(fullName, phone, plateNumber, apartmentCode, validFrom, validTo, note, false, null);
    }
}
