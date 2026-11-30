package vn.edu.srp.access.service;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import vn.edu.srp.access.dto.TuanTraDto;

class PatrolExcelExporterTest {

    PatrolExcelExporter exporter = new PatrolExcelExporter("http://localhost:5173/");

    @Test
    void haiSheetDungCotVaLinkAnhQuaTrangXemAnh() throws Exception {
        UUID pc = UUID.randomUUID();
        LocalDate ngay = LocalDate.of(2026, 10, 20);
        var bc = new TuanTraDto.BaoCao(ngay, ngay,
                List.of(new TuanTraDto.TongHop(pc, ngay, "Sang", "Tang ham B1", "Bao Ve A", 2, 1, 0, 1, 1)),
                List.of(
                        new TuanTraDto.DongBaoCao(pc, ngay, "Sang", "Tang ham B1", "Bao Ve A", "Cua thoat hiem",
                                "VAN_DE", "bi chan", "/api/v1/residence/files/a b.jpg", Instant.parse("2026-10-20T01:30:00Z")),
                        new TuanTraDto.DongBaoCao(pc, ngay, "Sang", "Tang ham B1", "Bao Ve A", "Binh chua chay",
                                "CHUA_KIEM_TRA", null, null, null)));

        byte[] file = exporter.xuat(bc);

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(file))) {
            Sheet s = wb.getSheet("Tuan tra");
            assertThat(s.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Ngày");
            assertThat(s.getRow(0).getCell(8).getStringCellValue()).isEqualTo("Giờ kiểm tra");
            assertThat(s.getLastRowNum()).isEqualTo(2);
            assertThat(s.getRow(1).getCell(5).getStringCellValue()).isEqualTo("Có vấn đề");
            assertThat(s.getRow(1).getCell(7).getHyperlink().getAddress())
                    .isEqualTo("http://localhost:5173/xem-anh?u=%2Fapi%2Fv1%2Fresidence%2Ffiles%2Fa+b.jpg");
            assertThat(s.getRow(1).getCell(8).getStringCellValue()).isEqualTo("20/10/2026 08:30");
            assertThat(s.getRow(2).getCell(5).getStringCellValue()).isEqualTo("Chưa kiểm tra");

            Sheet t = wb.getSheet("Tong hop");
            assertThat(t.getRow(1).getCell(3).getStringCellValue()).isEqualTo("Bao Ve A");
            assertThat(t.getRow(1).getCell(8).getNumericCellValue()).isEqualTo(1.0);
        }
    }
}
