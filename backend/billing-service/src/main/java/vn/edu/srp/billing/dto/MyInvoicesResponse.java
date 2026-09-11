package vn.edu.srp.billing.dto;

import vn.edu.srp.common.web.PageResponse;

/** Danh sach khoan phi cua can ho dang dang nhap, kem tong con no de hien o dau trang. */
public record MyInvoicesResponse(String apartmentCode, long totalDue, PageResponse<InvoiceResponse> page) { }
