package vn.edu.srp.billing.dto;

import vn.edu.srp.common.web.PageResponse;

/** Danh sach khoan phi cua can ho dang dang nhap, kem tong con no de hien o dau trang.
 *
 * <p>Stage C: ten class va truong giu nguyen (chay ra JSON cho frontend) — doi thanh
 * MyInvoicesResponse (totalDue/page) cung frontend o Stage E. */
public record HoaDonCuaToiResponse(String apartmentCode, long tongConNo, PageResponse<InvoiceResponse> trang) { }
