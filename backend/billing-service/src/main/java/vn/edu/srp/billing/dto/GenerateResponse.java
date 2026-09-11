package vn.edu.srp.billing.dto;

/**
 * Stage C: ten truong giu nguyen tieng Viet (chay ra JSON cho frontend) — doi cung frontend o Stage E.
 *
 * @param daTao       so hoa don thuc su tao ra
 * @param boQua       tong so can bi bo qua
 * @param daCoHoaDon  bo qua vi can do da co hoa don ky nay
 * @param khongCoPhi  bo qua vi monthly_fee = 0 — hoa don 0 dong khong ai tra duoc
 *                    (startMoMo tu choi so tien <= 0) va cung khong tu mat di
 * @param khongTonTai bo qua vi ma can khong co trong danh muc
 */
public record GenerateResponse(int daTao, int boQua, int daCoHoaDon, int khongCoPhi, int khongTonTai) { }
