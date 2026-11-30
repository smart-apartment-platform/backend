package vn.edu.srp.billing.service;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/** Bao cao thu phi -> .xlsx (P0-5). Cung cach PatrolExcelExporter cua access-service: SXSSF, tieu de dam. */
@Component
public class RevenueExcelExporter {

    private static final DateTimeFormatter NGAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String[] COT_TONG_HOP = {
            "Kỳ", "Số hóa đơn", "Tổng phát hành (VNĐ)", "Đã thu (VNĐ)", "Còn nợ (VNĐ)", "Số quá hạn"};
    private static final String[] COT_CONG_NO = {
            "Căn hộ", "Số hóa đơn chưa thu", "Tổng nợ (VNĐ)", "Hóa đơn quá hạn lâu nhất"};
    private static final String[] COT_CHI_TIET = {
            "Mã hóa đơn", "Căn hộ", "Kỳ", "Hạn thanh toán", "Tổng tiền (VNĐ)", "Trạng thái", "Ngày thanh toán"};

    public byte[] xuat(RevenueReportService.BaoCao bc) {
        try (SXSSFWorkbook wb = new SXSSFWorkbook(100); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle dam = wb.createCellStyle();
            Font font = wb.createFont();
            font.setBold(true);
            dam.setFont(font);
            CellStyle tien = wb.createCellStyle();
            tien.setDataFormat(wb.createDataFormat().getFormat("#,##0"));
            CellStyle tienDam = wb.createCellStyle();
            tienDam.cloneStyleFrom(tien);
            tienDam.setFont(font);

            Sheet s = wb.createSheet("Tổng hợp theo kỳ");
            tieuDe(s, COT_TONG_HOP, dam, new int[]{10, 12, 22, 18, 18, 12});
            int r = 1;
            long[] cong = new long[5];
            for (var k : bc.tongHop()) {
                Row row = s.createRow(r++);
                row.createCell(0).setCellValue(ky(k.ky()));
                so(row, 1, k.soHoaDon(), null);
                so(row, 2, k.tongPhatHanh(), tien);
                so(row, 3, k.daThu(), tien);
                so(row, 4, k.conNo(), tien);
                so(row, 5, k.soQuaHan(), null);
                cong[0] += k.soHoaDon(); cong[1] += k.tongPhatHanh(); cong[2] += k.daThu();
                cong[3] += k.conNo(); cong[4] += k.soQuaHan();
            }
            Row tong = s.createRow(r);
            Cell nhan = tong.createCell(0);
            nhan.setCellValue("Tổng cộng");
            nhan.setCellStyle(dam);
            so(tong, 1, cong[0], dam);
            so(tong, 2, cong[1], tienDam);
            so(tong, 3, cong[2], tienDam);
            so(tong, 4, cong[3], tienDam);
            so(tong, 5, cong[4], dam);

            Sheet n = wb.createSheet("Công nợ theo căn hộ");
            tieuDe(n, COT_CONG_NO, dam, new int[]{12, 20, 18, 34});
            r = 1;
            for (var c : bc.congNo()) {
                Row row = n.createRow(r++);
                row.createCell(0).setCellValue(c.canHo());
                so(row, 1, c.soHoaDonChuaThu(), null);
                so(row, 2, c.tongNo(), tien);
                row.createCell(3).setCellValue(c.maQuaHanLauNhat() == null ? ""
                        : c.maQuaHanLauNhat() + " (hạn " + ngay(c.hanQuaHanLauNhat()) + ")");
            }

            Sheet d = wb.createSheet("Chi tiết hóa đơn");
            tieuDe(d, COT_CHI_TIET, dam, new int[]{22, 12, 10, 16, 18, 22, 16});
            r = 1;
            for (var i : bc.chiTiet()) {
                Row row = d.createRow(r++);
                row.createCell(0).setCellValue(i.ma());
                row.createCell(1).setCellValue(i.canHo());
                row.createCell(2).setCellValue(ky(i.ky()));
                row.createCell(3).setCellValue(ngay(i.han()));
                so(row, 4, i.tong(), tien);
                row.createCell(5).setCellValue(trangThai(i.trangThai()));
                row.createCell(6).setCellValue(ngay(i.ngayThanhToan()));
            }

            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void so(Row row, int col, long v, CellStyle style) {
        Cell c = row.createCell(col);
        c.setCellValue(v);
        if (style != null) c.setCellStyle(style);
    }

    /** "2026-09" -> "09/2026". */
    private static String ky(String k) {
        return k.length() == 7 ? k.substring(5) + "/" + k.substring(0, 4) : k;
    }

    private static String ngay(LocalDate d) {
        return d == null ? "" : d.format(NGAY);
    }

    private static String trangThai(String s) {
        return switch (s) {
            case "UNPAID" -> "Chưa thanh toán";
            case "PROCESSING" -> "Đang xử lý thanh toán";
            case "PAID" -> "Đã thanh toán";
            case "OVERDUE" -> "Quá hạn";
            case "CANCELLED" -> "Đã hủy";
            default -> s;
        };
    }

    private static void tieuDe(Sheet sheet, String[] cot, CellStyle dam, int[] doRongKyTu) {
        Row row = sheet.createRow(0);
        for (int i = 0; i < cot.length; i++) {
            Cell c = row.createCell(i);
            c.setCellValue(cot[i]);
            c.setCellStyle(dam);
            sheet.setColumnWidth(i, doRongKyTu[i] * 256);
        }
    }
}
