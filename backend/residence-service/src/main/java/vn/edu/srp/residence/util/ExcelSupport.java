package vn.edu.srp.residence.util;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.dto.ImportResult;

/**
 * Doc/ghi .xlsx cho nhap/xuat can ho va cu dan (P1 #5). Ghi theo cach RevenueExcelExporter
 * (SXSSF, tieu de dam). Doc: dong 1 la tieu de, khop cot theo TIEU DE (khong theo vi tri,
 * khong phan biet hoa thuong/khoang trang, bo phan chu thich trong ngoac), bo dong trong.
 */
public final class ExcelSupport {

    static final long MAX_BYTES = 5L * 1024 * 1024;
    static final int MAX_ROWS = 2000;
    static final DateTimeFormatter NGAY = DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT);
    private static final Set<String> QUAN_LY = Set.of("ADMIN", "MANAGER");

    private ExcelSupport() { }

    /** Gateway cho RESIDENT GET /residence/** nen phai chan lai o day theo X-Roles. */
    public static void requireManager(String roles) {
        boolean ok = roles != null && Arrays.stream(roles.split(",")).map(String::trim).anyMatch(QUAN_LY::contains);
        if (!ok) throw new ApiException(HttpStatus.FORBIDDEN, "Chỉ ban quản lý (ADMIN/MANAGER) được nhập/xuất Excel");
    }

    /** Danh dau rollback transaction nhap hien tai (dryRun hoac co loi) — tat ca hoac khong. */
    public static void rollback() {
        TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
    }

    // ------------------------------------------------------------------ ghi

    /** Gia tri: String, Number, LocalDate (ghi thanh chuoi dd/MM/yyyy) hoac null. Cot trong textCols de dinh dang Text. */
    public static byte[] write(String sheetName, String[] headers, int[] widths, Set<Integer> textCols,
                        Set<Integer> moneyCols, List<Object[]> rows) {
        try (SXSSFWorkbook wb = new SXSSFWorkbook(100); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle dam = wb.createCellStyle();
            Font font = wb.createFont();
            font.setBold(true);
            dam.setFont(font);
            CellStyle text = wb.createCellStyle();
            text.setDataFormat(wb.createDataFormat().getFormat("@"));
            CellStyle tien = wb.createCellStyle();
            tien.setDataFormat(wb.createDataFormat().getFormat("#,##0"));

            Sheet s = wb.createSheet(sheetName);
            Row h = s.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                Cell c = h.createCell(i);
                c.setCellValue(headers[i]);
                c.setCellStyle(dam);
                s.setColumnWidth(i, widths[i] * 256);
                // O trong cua mau cung la Text: go so dien thoai/CCCD khong mat so 0 dau.
                if (textCols.contains(i)) s.setDefaultColumnStyle(i, text);
            }
            int r = 1;
            for (Object[] values : rows) {
                Row row = s.createRow(r++);
                for (int i = 0; i < values.length; i++) {
                    Object v = values[i];
                    if (v == null) continue;
                    Cell c = row.createCell(i);
                    if (v instanceof Number n && !textCols.contains(i)) {
                        c.setCellValue(n.doubleValue());
                        if (moneyCols.contains(i)) c.setCellStyle(tien);
                    } else {
                        c.setCellValue(v instanceof LocalDate d ? d.format(NGAY) : v.toString());
                        if (textCols.contains(i)) c.setCellStyle(text);
                    }
                }
            }
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ------------------------------------------------------------------ doc

    /** Bang da doc: cac dong du lieu khong trong, hoac loi o dong tieu de (thieu cot bat buoc). */
    public record Table(List<Line> lines, List<ImportResult.RowError> headerErrors) { }

    public static Table read(MultipartFile file, String[] headers, Set<String> required) {
        if (file == null || file.isEmpty()) throw new ApiException(HttpStatus.BAD_REQUEST, "Chưa chọn file Excel (.xlsx)");
        if (file.getSize() > MAX_BYTES) throw new ApiException(HttpStatus.BAD_REQUEST, "File vượt quá 5MB");
        try (InputStream in = file.getInputStream(); Workbook wb = WorkbookFactory.create(in)) {
            if (wb.getNumberOfSheets() == 0) throw new ApiException(HttpStatus.BAD_REQUEST, "File Excel không có trang tính nào");
            Sheet s = wb.getSheetAt(0);
            Row head = s.getRow(s.getFirstRowNum());
            Map<String, Integer> cols = new HashMap<>();
            Map<String, String> canonical = new HashMap<>();
            for (String h : headers) canonical.put(key(h), h);
            if (head != null) {
                for (Cell c : head) {
                    Object v = raw(c);
                    if (v == null) continue;
                    String h = canonical.get(key(v.toString()));
                    if (h != null) cols.putIfAbsent(h, c.getColumnIndex());
                }
            }
            List<ImportResult.RowError> headerErrors = new ArrayList<>();
            for (String h : headers) {
                if (required.contains(h) && !cols.containsKey(h)) {
                    headerErrors.add(new ImportResult.RowError(1, h, "Thiếu cột “" + h + "” ở dòng tiêu đề"));
                }
            }
            List<Line> lines = new ArrayList<>();
            int headRow = head == null ? 0 : head.getRowNum();
            for (int r = headRow + 1; r <= s.getLastRowNum(); r++) {
                Row row = s.getRow(r);
                if (row == null) continue;
                Map<String, Object> values = new HashMap<>();
                for (var e : cols.entrySet()) {
                    Object v = raw(row.getCell(e.getValue()));
                    if (v != null) values.put(e.getKey(), v);
                }
                if (values.isEmpty()) continue;
                if (lines.size() >= MAX_ROWS) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "File có hơn " + MAX_ROWS + " dòng dữ liệu — hãy chia nhỏ file");
                }
                lines.add(new Line(r + 1, cols.keySet(), values));
            }
            return new Table(lines, headerErrors);
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "File không phải định dạng Excel .xlsx hợp lệ");
        }
    }

    /** Khoa so khop tieu de: NFC, chu thuong, gop khoang trang, bo "(...)" o cuoi. */
    public static String key(String header) {
        String s = Normalizer.normalize(header, Normalizer.Form.NFC).toLowerCase(Locale.forLanguageTag("vi"));
        s = s.replaceAll("\\s+", " ").trim();
        s = s.replaceAll("\\s*\\([^)]*\\)$", "").trim();
        return s;
    }

    /** String (da trim, rong -> null), BigDecimal, LocalDate hoac null. */
    private static Object raw(Cell c) {
        if (c == null) return null;
        CellType t = c.getCellType() == CellType.FORMULA ? c.getCachedFormulaResultType() : c.getCellType();
        return switch (t) {
            case STRING -> {
                String v = c.getStringCellValue().trim();
                yield v.isEmpty() ? null : v;
            }
            case NUMERIC -> DateUtil.isCellDateFormatted(c)
                    ? c.getLocalDateTimeCellValue().toLocalDate()
                    : BigDecimal.valueOf(c.getNumericCellValue());
            case BOOLEAN -> String.valueOf(c.getBooleanCellValue());
            default -> null;
        };
    }

    /** Mot dong du lieu: doc theo tieu de, loi ghi vao danh sach cua dong. */
    public static final class Line {
        public final int row;
        private final Set<String> present;
        private final Map<String, Object> values;
        public final List<ImportResult.RowError> errors = new ArrayList<>();

        Line(int row, Set<String> present, Map<String, Object> values) {
            this.row = row;
            this.present = Set.copyOf(present);
            this.values = values;
        }

        /** File co cot nay khong (cot thieu = giu nguyen khi cap nhat). */
        boolean has(String header) { return present.contains(header); }

        public void error(String header, String message) { errors.add(new ImportResult.RowError(row, header, message)); }

        public String text(String header) {
            Object v = values.get(header);
            if (v == null) return null;
            if (v instanceof BigDecimal b) return b.stripTrailingZeros().toPlainString();
            if (v instanceof LocalDate d) return d.format(NGAY);
            return v.toString();
        }

        /** O so thi giu chu so; o chu thi nhan "4.000.000" (dau cham hang nghin) va "65,5" (phay thap phan). */
        public BigDecimal number(String header) {
            Object v = values.get(header);
            if (v == null) return null;
            if (v instanceof BigDecimal b) return b;
            String s = v.toString().replace(" ", "").replace(" ", "");
            if (s.matches("-?\\d{1,3}(\\.\\d{3})+")) s = s.replace(".", "");
            else if (s.matches("-?\\d{1,3}(,\\d{3})+")) s = s.replace(",", "");
            else s = s.replace(',', '.');
            try {
                return new BigDecimal(s);
            } catch (NumberFormatException e) {
                error(header, "Phải là số");
                return null;
            }
        }

        public Long whole(String header) {
            BigDecimal b = number(header);
            if (b == null) return null;
            try {
                return b.stripTrailingZeros().longValueExact();
            } catch (ArithmeticException e) {
                error(header, "Phải là số nguyên");
                return null;
            }
        }

        public LocalDate date(String header) {
            Object v = values.get(header);
            if (v == null) return null;
            if (v instanceof LocalDate d) return d;
            String s = v.toString();
            try {
                return LocalDate.parse(s, NGAY);
            } catch (Exception ignored) {
                try {
                    return LocalDate.parse(s);
                } catch (Exception e) {
                    error(header, "Ngày không hợp lệ, cần dạng dd/MM/yyyy");
                    return null;
                }
            }
        }
    }

    public static ImportResult result(int total, int created, int updated, List<ImportResult.RowError> errors, boolean dryRun) {
        return errors.isEmpty()
                ? new ImportResult(total, created, updated, 0, List.of(), dryRun)
                : new ImportResult(total, 0, 0, 0, List.copyOf(errors), dryRun);
    }
}
