package vn.edu.srp.billing.dto;

import vn.edu.srp.common.web.PageResponse;

/** Danh sach khoan phi cua can ho dang dang nhap, kem tong con no de hien o dau trang. */
public record HoaDonCuaToiResponse(String apartmentCode, long tongConNo, PageResponse<InvoiceResponse> trang) { }
