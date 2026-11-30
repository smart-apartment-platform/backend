package vn.edu.srp.billing.service;

import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.*;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

class RevenueExcelExporterTest {

    @Test @DisplayName("ba sheet tieng Viet co dau, cot so tien la so co dinh dang nghin")
    void xuat() throws Exception {
        var bc = new RevenueReportService.BaoCao("2026-09", "2026-10",
                List.of(new RevenueReportService.KyTongHop("2026-09", 2, 1_800_000, 1_200_000, 600_000, 1)),
                List.of(new RevenueReportService.CongNoCanHo("A1-102", 2, 1_100_000, "HD-2", LocalDate.of(2026, 9, 15))),
                List.of(new RevenueReportService.ChiTiet("HD-1", "A1-101", "2026-09", LocalDate.of(2026, 9, 15),
                                1_000_000, "PAID", LocalDate.of(2026, 9, 13)),
                        new RevenueReportService.ChiTiet("HD-2", "A1-102", "2026-09", LocalDate.of(2026, 9, 15),
                                800_000, "OVERDUE", null)));

        byte[] bytes = new RevenueExcelExporter().xuat(bc);

        try (var wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            assertThat(wb.getNumberOfSheets()).isEqualTo(3);
            Sheet s1 = wb.getSheetAt(0);
            assertThat(s1.getSheetName()).isEqualTo("Tổng hợp theo kỳ");
            assertThat(s1.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Kỳ");
            assertThat(s1.getRow(0).getCell(2).getStringCellValue()).isEqualTo("Tổng phát hành (VNĐ)");
            assertThat(s1.getRow(1).getCell(0).getStringCellValue()).isEqualTo("09/2026");
            var tien = s1.getRow(1).getCell(2);
            assertThat(tien.getCellType()).isEqualTo(CellType.NUMERIC);
            assertThat(tien.getNumericCellValue()).isEqualTo(1_800_000d);
            assertThat(tien.getCellStyle().getDataFormatString()).isEqualTo("#,##0");
            // Dong tong cong cuoi sheet.
            assertThat(s1.getRow(2).getCell(0).getStringCellValue()).isEqualTo("Tổng cộng");
            assertThat(s1.getRow(2).getCell(2).getNumericCellValue()).isEqualTo(1_800_000d);

            Sheet s2 = wb.getSheetAt(1);
            assertThat(s2.getSheetName()).isEqualTo("Công nợ theo căn hộ");
            assertThat(s2.getRow(0).getCell(3).getStringCellValue()).isEqualTo("Hóa đơn quá hạn lâu nhất");
            assertThat(s2.getRow(1).getCell(3).getStringCellValue()).isEqualTo("HD-2 (hạn 15/09/2026)");

            Sheet s3 = wb.getSheetAt(2);
            assertThat(s3.getSheetName()).isEqualTo("Chi tiết hóa đơn");
            assertThat(s3.getRow(0).getCell(6).getStringCellValue()).isEqualTo("Ngày thanh toán");
            assertThat(s3.getRow(1).getCell(5).getStringCellValue()).isEqualTo("Đã thanh toán");
            assertThat(s3.getRow(1).getCell(6).getStringCellValue()).isEqualTo("13/09/2026");
            assertThat(s3.getRow(2).getCell(5).getStringCellValue()).isEqualTo("Quá hạn");
            assertThat(s3.getRow(2).getCell(6).getStringCellValue()).isEmpty();
        }
    }
}
