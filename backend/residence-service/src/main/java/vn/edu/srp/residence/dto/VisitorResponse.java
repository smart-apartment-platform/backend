package vn.edu.srp.residence.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Mot luot khach tham, tra ve mang du ma (khong dau gach) de frontend dung QR ngay —
 * khong can goi them lan nua (spec muc 6.1).
 *
 * <p>Ten truong o day la ten key JSON. Chung da doi sang tieng Anh trong dot rename:
 * lam duoc vi man hinh khach o frontend (Task 7) CHUA TON TAI, nen chua co hop dong nao
 * de pha. Task 7 phai dung dung cac ten nay khi dung kieu TypeScript.
 */
public record VisitorResponse(
        UUID id,
        String code,
        String fullName,
        String phone,
        String plateNumber,
        String apartmentCode,
        String createdBy,
        Instant validFrom,
        Instant validTo,
        String status,
        String note,
        String approvalMethod,
        Instant approvedAt,
        String rejectReason,
        /** Suy ra: hieu_luc_den da qua. Khong luu (spec muc 3.1). */
        boolean expired,
        boolean quaDem,
        /** So dem (theo ngay lich gio VN) tu hieu_luc_tu den hieu_luc_den; 0 neu khong qua dem. */
        int soDem,
        String cccdKhach) {
}
