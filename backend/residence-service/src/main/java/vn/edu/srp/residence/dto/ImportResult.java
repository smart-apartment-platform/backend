package vn.edu.srp.residence.dto;

import java.util.List;

/**
 * Ket qua nhap Excel chung (P1 #5). {@code row} la so dong trong Excel (dong 1 = tieu de),
 * {@code column} la tieu de cot (null neu loi ca dong). Co loi o bat ky dong nao thi khong ghi gi
 * va created/updated = 0.
 */
public record ImportResult(int total, int created, int updated, int skipped, List<RowError> errors, boolean dryRun) {

    public record RowError(int row, String column, String message) { }
}
