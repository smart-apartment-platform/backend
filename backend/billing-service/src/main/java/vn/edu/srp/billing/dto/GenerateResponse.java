package vn.edu.srp.billing.dto;

/**
 * @param created       so hoa don thuc su tao ra
 * @param skipped       tong so can bi bo qua
 * @param alreadyInvoiced  bo qua vi can do da co hoa don ky nay
 * @param noFee         bo qua vi monthly_fee = 0 — hoa don 0 dong khong ai tra duoc
 *                    (startMoMo tu choi so tien <= 0) va cung khong tu mat di
 * @param notFound      bo qua vi ma can khong co trong danh muc
 */
public record GenerateResponse(int created, int skipped, int alreadyInvoiced, int noFee, int notFound) { }
