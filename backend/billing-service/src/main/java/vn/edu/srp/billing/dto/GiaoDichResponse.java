package vn.edu.srp.billing.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Mot dong lich su giao dich (cay 3.3): thoi gian, so tien, phuong thuc, ma, trang thai.
 *
 * <p>{@code invoiceCode} duoc keo kem de man hinh lich su khong phai goi them
 * /invoices/toi/{id} cho tung dong chi de hien "INV-2026-0001".
 *
 * <p>Stage C: ten class giu nguyen (chay ra JSON cho frontend) — doi thanh TransactionResponse
 * cung frontend o Stage E.
 */
public record GiaoDichResponse(UUID id, UUID invoiceId, String invoiceCode, long amount,
                               String method, String status, String orderId,
                               String providerTxnId, Instant paidAt, Instant createdAt) { }
