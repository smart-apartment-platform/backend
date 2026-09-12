package vn.edu.srp.billing.dto;

/**
 * Tong hop cong no va thu tien cho man hinh dieu hanh cua quan ly.
 *
 * <p>Cac truong tien deu la VND day du, giong {@code InvoiceResponse.totalAmount}.
 * {@code collectedAmount} chi cong cac payment SUCCEEDED tren hoa don chua huy;
 * vi the bao cao phan anh giao dich thuc te, ke ca truong hop hoa don duoc thu lam
 * nhieu lan (thuong/phan) truoc khi chot PAID.
 */
public record RevenueSummaryResponse(
        long totalInvoices,
        long paidInvoices,
        long unpaidInvoices,
        long processingInvoices,
        long overdueInvoices,
        long cancelledInvoices,
        long billedAmount,
        long collectedAmount,
        long outstandingAmount) { }
