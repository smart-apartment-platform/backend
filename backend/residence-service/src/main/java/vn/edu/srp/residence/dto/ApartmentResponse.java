package vn.edu.srp.residence.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Mot can ho.
 *
 * <p>{@code residentNames} duoc SUY RA tu bang resident (khop apartment_code), khong luu
 * lap trong bang apartment. Nho vay danh sach nguoi o luon dung: xoa mot cu dan la the
 * can ho cap nhat theo ngay, khong con canh bang can ho van hien ten nguoi da chuyen di.
 */
public record ApartmentResponse(
        UUID id,
        String code,
        String block,
        short floor,
        BigDecimal areaSqm,
        short bedrooms,
        short bathrooms,
        String status,
        long monthlyFee,
        String note,
        List<String> residentNames) {
}
