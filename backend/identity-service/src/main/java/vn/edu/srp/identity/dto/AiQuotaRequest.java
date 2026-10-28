package vn.edu.srp.identity.dto;

/** Ghi de han muc tro ly AI theo tai khoan; null = theo vai tro. */
public record AiQuotaRequest(Integer aiDailyMessageLimit, Integer aiDailyTokenLimit) {
}
