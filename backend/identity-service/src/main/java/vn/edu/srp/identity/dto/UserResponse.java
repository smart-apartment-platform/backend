package vn.edu.srp.identity.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Mot tai khoan trong man hinh quan tri.
 *
 * <p>KHONG bao gio chua {@code passwordHash} — DTO rieng chinh la de bao dam dieu do,
 * tra thang entity ra ngoai thi mot ngay nao do them truong nhay cam la lo luon.
 */
public record UserResponse(
        UUID id,
        String username,
        String fullName,
        String email,
        List<String> roles,
        boolean enabled,
        Instant createdAt,
        /** Quyen bo sung con hieu luc voi vai tro hien tai (phan quyen chi tiet). */
        List<String> permissions,
        /** Goi P1 #7: thoi diem het tam khoa dang nhap; null neu khong bi khoa. */
        Instant lockedUntil,
        boolean aiAgentEnabled,
        Integer aiDailyMessageLimit,
        Integer aiDailyTokenLimit) {
}
