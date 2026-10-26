package vn.edu.srp.billing.dto;

import java.util.List;

/** Ket qua nhap Excel dung chung (#5). Co loi o bat ky dong nao -> khong ghi gi. */
public record ImportResult(int total, int created, int updated, int skipped, List<RowError> errors, boolean dryRun) {
    public record RowError(int row, String column, String message) { }
}
