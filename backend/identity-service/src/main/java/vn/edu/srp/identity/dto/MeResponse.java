package vn.edu.srp.identity.dto;

import java.util.List;

/**
 * Ho so cua nguoi dang dang nhap.
 *
 * <p>Khong co so dien thoai / can ho / anh dai dien: nhung thu do thuoc ve BAN GHI CU DAN
 * ben residence-service (muc 6.2: schema `residence` giu residents, apartments, vehicles,
 * visitors), khong phai thuoc tai khoan dang nhap. identity-service chi giu danh tinh.
 */
public record MeResponse(
        String userId,
        String username,
        String fullName,
        String email,
        List<String> roles,
        /** Quyen bo sung con hieu luc, doc tu DB (khong tu token). */
        List<String> permissions,
        boolean aiAgentEnabled,
        Integer aiDailyMessageLimit,
        Integer aiDailyTokenLimit) {
}
