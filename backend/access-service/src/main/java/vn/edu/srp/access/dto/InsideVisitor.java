package vn.edu.srp.access.dto;

import java.time.Instant;

/**
 * Mot khach dang trong toa (spec 2026-10-02 muc 5.2). overdue = da qua hieu_luc_den ma chua
 * ghi ra — KHONG tu dong dong, nguoi that xu ly (spec muc 2, quyet dinh 7).
 */
public record InsideVisitor(String code, String fullName, String apartmentCode, Instant enteredAt,
                            Instant validTo, boolean overdue, boolean quaDem) {
}
