package vn.edu.srp.access.service;

import org.apache.poi.common.usermodel.HyperlinkType;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Hyperlink;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import vn.edu.srp.access.util.CaTrucClock;
import vn.edu.srp.access.entity.KetQuaKiemTra;
import vn.edu.srp.access.dto.TuanTraDto;

/**
 * Bao cao tuan tra -> .xlsx (spec muc 7). SXSSF de bao cao dai khong an het RAM. Link anh tro
 * ve trang /xem-anh cua web (trang do tai anh kem token) — anh qua gateway can dang nhap.
 */
@Component
public class PatrolExcelExporter {

    private static final DateTimeFormatter NGAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter GIO = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(CaTrucClock.VN);
    private static final Map<String, String> NHAN = Map.of(
            KetQuaKiemTra.OK, "OK",
            KetQuaKiemTra.VAN_DE, "Có vấn đề",
            KetQuaKiemTra.CHUA_KIEM_TRA, "Chưa kiểm tra");
    private static final String[] COT_CHI_TIET = {
            "Ngày", "Ca", "Khu vực", "Bảo vệ", "Điểm kiểm tra", "Trạng thái", "Ghi chú", "Ảnh", "Giờ kiểm tra"};
    private static final String[] COT_TONG_HOP = {
            "Ngày", "Ca", "Khu vực", "Bảo vệ", "Tổng điểm", "Đã kiểm tra", "OK", "Có vấn đề", "Chưa kiểm tra"};

    private final String publicBaseUrl;

    PatrolExcelExporter(@Value("${patrol.public-base-url:http://localhost:5173}") String publicBaseUrl) {
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    public byte[] xuat(TuanTraDto.BaoCao bc) {
        try (SXSSFWorkbook wb = new SXSSFWorkbook(100); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle dam = wb.createCellStyle();
            Font font = wb.createFont();
            font.setBold(true);
            dam.setFont(font);

            Sheet s = wb.createSheet("Tuan tra");
            tieuDe(s, COT_CHI_TIET, dam, new int[]{12, 10, 18, 20, 26, 14, 40, 12, 18});
            int r = 1;
            for (TuanTraDto.DongBaoCao d : bc.chiTiet()) {
                Row row = s.createRow(r++);
                row.createCell(0).setCellValue(d.ngay().format(NGAY));
                row.createCell(1).setCellValue(d.caTruc());
                row.createCell(2).setCellValue(d.khuVuc());
                row.createCell(3).setCellValue(d.baoVe());
                row.createCell(4).setCellValue(d.diem());
                row.createCell(5).setCellValue(NHAN.getOrDefault(d.trangThai(), d.trangThai()));
                row.createCell(6).setCellValue(d.ghiChu() == null ? "" : d.ghiChu());
                Cell anh = row.createCell(7);
                if (d.anhUrl() != null) {
                    anh.setCellValue("Xem ảnh");
                    Hyperlink link = wb.getCreationHelper().createHyperlink(HyperlinkType.URL);
                    link.setAddress(publicBaseUrl + "/xem-anh?u=" + URLEncoder.encode(d.anhUrl(), StandardCharsets.UTF_8));
                    anh.setHyperlink(link);
                }
                row.createCell(8).setCellValue(d.kiemTraLuc() == null ? "" : GIO.format(d.kiemTraLuc()));
            }

            Sheet t = wb.createSheet("Tong hop");
            tieuDe(t, COT_TONG_HOP, dam, new int[]{12, 10, 18, 20, 11, 12, 8, 11, 13});
            r = 1;
            for (TuanTraDto.TongHop h : bc.tongHop()) {
                Row row = t.createRow(r++);
                row.createCell(0).setCellValue(h.ngay().format(NGAY));
                row.createCell(1).setCellValue(h.caTruc());
                row.createCell(2).setCellValue(h.khuVuc());
                row.createCell(3).setCellValue(h.baoVe());
                row.createCell(4).setCellValue(h.tongDiem());
                row.createCell(5).setCellValue(h.daKiemTra());
                row.createCell(6).setCellValue(h.ok());
                row.createCell(7).setCellValue(h.vanDe());
                row.createCell(8).setCellValue(h.chuaKiemTra());
            }

            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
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
