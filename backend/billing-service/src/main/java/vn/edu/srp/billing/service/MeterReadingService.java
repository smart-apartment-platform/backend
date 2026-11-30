package vn.edu.srp.billing.service;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import vn.edu.srp.billing.dto.ImportResult;
import vn.edu.srp.billing.dto.ImportResult.RowError;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.*;
import vn.edu.srp.billing.entity.ApartmentRead;
import vn.edu.srp.billing.repository.ApartmentReadRepository;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.event.BillingEvent;
import vn.edu.srp.billing.entity.FeeType;
import vn.edu.srp.billing.repository.FeeTypeRepository;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.entity.InvoiceItem;
import vn.edu.srp.billing.repository.InvoiceRepository;

/**
 * Mau va nhap chi so dien nuoc tu Excel (#5).
 *
 * <p>Ghi vao hoa don ky do cua tung can: UNPAID -> thay/them dong ELECTRIC/WATER va tinh lai tong;
 * chua co hoa don -> tao hoa don moi chi gom cac dong nay; trang thai khac -> loi dong. Tat ca
 * hoac khong: co loi o bat ky dong nao thi khong ghi gi (ca khi khong dryRun).
 */
@Service
public class MeterReadingService {

    static final String COT_MA_CAN = "Mã căn hộ";
    static final String COT_LOAI = "Loại";
    static final String COT_CU = "Chỉ số cũ";
    static final String COT_MOI = "Chỉ số mới";
    static final String[] COT = {COT_MA_CAN, COT_LOAI, COT_CU, COT_MOI};
    static final int MAX_ROWS = 2000;
    static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final Map<String, String> TEN_LOAI = Map.of("ELECTRIC", "Điện", "WATER", "Nước");

    private final InvoiceRepository invoices;
    private final ApartmentReadRepository apartments;
    private final FeeTypeRepository feeTypes;
    private final OutboxRecorder outbox;
    private final InvoiceService invoiceService;
    private final int dueDay;

    MeterReadingService(InvoiceRepository invoices, ApartmentReadRepository apartments, FeeTypeRepository feeTypes,
                        OutboxRecorder outbox, InvoiceService invoiceService,
                        @Value("${srp.billing.auto-generate.due-day:15}") int dueDay) {
        this.invoices = invoices; this.apartments = apartments; this.feeTypes = feeTypes;
        this.outbox = outbox; this.invoiceService = invoiceService; this.dueDay = dueDay;
    }

    // ---------------------------------------------------------------- mau

    /** Mau dien san can dang o (2 dong/can), chi so cu = chi so moi ky truoc neu co. */
    @Transactional(readOnly = true)
    public byte[] template(String period) {
        YearMonth ym = parsePeriod(period);
        Map<String, BigDecimal> truoc = new HashMap<>();
        for (Object[] r : invoices.findMeterReadings(ym.minusMonths(1).toString())) {
            truoc.put(r[0] + "|" + r[1], (BigDecimal) r[2]);
        }
        List<String> codes = apartments.findByStatus("OCCUPIED").stream().map(ApartmentRead::getCode).sorted().toList();
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle dam = wb.createCellStyle();
            Font font = wb.createFont();
            font.setBold(true);
            dam.setFont(font);
            Sheet s = wb.createSheet("Chỉ số " + ym);
            Row h = s.createRow(0);
            int[] rong = {14, 10, 14, 14};
            for (int i = 0; i < COT.length; i++) {
                Cell c = h.createCell(i);
                c.setCellValue(COT[i]);
                c.setCellStyle(dam);
                s.setColumnWidth(i, rong[i] * 256);
            }
            int r = 1;
            for (String code : codes) {
                for (String loai : List.of("ELECTRIC", "WATER")) {
                    Row row = s.createRow(r++);
                    row.createCell(0).setCellValue(code);
                    row.createCell(1).setCellValue(TEN_LOAI.get(loai));
                    BigDecimal cu = truoc.get(code + "|" + loai);
                    if (cu != null) row.createCell(2).setCellValue(cu.doubleValue());
                }
            }
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ---------------------------------------------------------------- nhap

    private record Line(int row, String apartmentCode, String feeType, BigDecimal cu, BigDecimal moi) { }

    @Transactional
    public ImportResult importReadings(String period, MultipartFile file, boolean dryRun) {
        YearMonth ym = parsePeriod(period);
        if (file == null || file.isEmpty()) throw new ApiException(HttpStatus.BAD_REQUEST, "Chưa chọn file");
        if (file.getSize() > MAX_BYTES) throw new ApiException(HttpStatus.BAD_REQUEST, "File vượt quá 5MB");

        List<RowError> errors = new ArrayList<>();
        List<Line> lines = new ArrayList<>();
        int total = parse(file, errors, lines);

        Map<String, FeeType> fees = new HashMap<>();
        for (String code : TEN_LOAI.keySet()) {
            feeTypes.findById(code).filter(FeeType::isActive).filter(f -> f.getUnitPrice() > 0)
                    .ifPresent(f -> fees.put(code, f));
        }

        // Kiem tung dong theo nghiep vu (can, hoa don, don gia, trung dong).
        Map<String, Optional<String>> statusByApt = new HashMap<>();
        Set<String> seen = new HashSet<>();
        for (Line l : lines) {
            if (apartments.findById(l.apartmentCode()).isEmpty()) {
                errors.add(new RowError(l.row(), COT_MA_CAN, "Căn hộ " + l.apartmentCode() + " không tồn tại"));
                continue;
            }
            if (!seen.add(l.apartmentCode() + "|" + l.feeType())) {
                errors.add(new RowError(l.row(), COT_LOAI, "Trùng dòng " + TEN_LOAI.get(l.feeType())
                        + " của căn " + l.apartmentCode()));
                continue;
            }
            if (!fees.containsKey(l.feeType())) {
                errors.add(new RowError(l.row(), COT_LOAI, "Chưa cấu hình đơn giá "
                        + TEN_LOAI.get(l.feeType()).toLowerCase(Locale.ROOT) + " (loại phí " + l.feeType() + ")"));
                continue;
            }
            Optional<String> status = statusByApt.computeIfAbsent(l.apartmentCode(),
                    c -> invoices.findStatusByApartmentCodeAndPeriod(c, ym.toString()));
            if (status.isPresent() && !"UNPAID".equals(status.get())) {
                errors.add(new RowError(l.row(), COT_MA_CAN, "Hóa đơn kỳ " + ym + " của căn " + l.apartmentCode()
                        + " " + moTaTrangThai(status.get()) + ", không sửa được"));
            }
        }

        int created = 0, updated = 0;
        Map<String, List<Line>> byApt = new LinkedHashMap<>();
        for (Line l : lines) byApt.computeIfAbsent(l.apartmentCode(), k -> new ArrayList<>()).add(l);
        for (String apt : byApt.keySet()) {
            Optional<String> status = statusByApt.get(apt);
            if (status == null) continue; // can khong ton tai/loi
            if (status.isPresent()) updated++; else created++;
        }
        if (!errors.isEmpty()) {
            errors.sort(Comparator.comparingInt(RowError::row));
            return new ImportResult(total, 0, 0, 0, errors, dryRun);
        }
        if (dryRun) return new ImportResult(total, created, updated, 0, List.of(), true);

        for (var e : byApt.entrySet()) write(ym, e.getKey(), e.getValue(), fees);
        return new ImportResult(total, created, updated, 0, List.of(), false);
    }

    private void write(YearMonth ym, String apt, List<Line> ls, Map<String, FeeType> fees) {
        UUID existingId = invoices.findIdByApartmentCodeAndPeriod(apt, ym.toString()).orElse(null);
        Invoice inv;
        if (existingId != null) {
            // Doc CO KHOA (nhu InvoiceService.update): mot IPN/thu tien mat chen vao giua luc kiem
            // va luc ghi thi dung lai, khong sua tien hoa don vua PAID. Nem -> rollback ca lan nhap.
            inv = invoices.findByIdForUpdate(existingId).orElseThrow();
            if (!"UNPAID".equals(inv.getStatus())) {
                throw new ApiException(HttpStatus.CONFLICT, "Hóa đơn kỳ " + ym + " của căn " + apt
                        + " vừa đổi trạng thái, vui lòng nhập lại");
            }
        } else {
            inv = new Invoice(invoiceService.generateCode(), apt, ym.toString(), "UNPAID", LocalDate.now(),
                    AutoInvoiceService.dueDate(ym, dueDay, LocalDate.now(DueSoonJob.ZONE)), 0, null);
        }
        Set<String> types = new HashSet<>();
        for (Line l : ls) types.add(l.feeType());
        List<InvoiceItem> items = inv.getItems();
        items.removeIf(it -> types.contains(it.getFeeTypeCode()));
        short order = (short) (items.stream().mapToInt(InvoiceItem::getSortOrder).max().orElse(-1) + 1);
        for (Line l : ls) {
            FeeType fee = fees.get(l.feeType());
            BigDecimal soLuong = l.moi().subtract(l.cu());
            long amount = soLuong.multiply(BigDecimal.valueOf(fee.getUnitPrice()))
                    .setScale(0, RoundingMode.HALF_UP).longValueExact();
            items.add(new InvoiceItem(fee.getName(), amount, order++, fee.getCode(), fee.getUnit(),
                    l.cu(), l.moi(), soLuong, fee.getUnitPrice()));
        }
        long total = 0;
        try {
            for (InvoiceItem it : items) total = Math.addExact(total, it.getAmount());
        } catch (ArithmeticException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Tổng tiền hóa đơn căn " + apt + " vượt giới hạn");
        }
        inv.setTotalAmount(total);
        inv = invoices.save(inv);
        if (existingId == null) outbox.record(BillingEvent.invoiceIssued(inv));
    }

    /** Doc file -> cac dong hop le ve dinh dang; loi dinh dang vao errors. @return so dong du lieu (khong trong). */
    private int parse(MultipartFile file, List<RowError> errors, List<Line> lines) {
        try (InputStream in = file.getInputStream(); Workbook wb = new XSSFWorkbook(in)) {
            Sheet s = wb.getNumberOfSheets() == 0 ? null : wb.getSheetAt(0);
            Row header = s == null ? null : s.getRow(s.getFirstRowNum());
            if (header == null) throw new ApiException(HttpStatus.BAD_REQUEST, "File không có dòng tiêu đề");
            DataFormatter fmt = new DataFormatter();
            FormulaEvaluator eval = wb.getCreationHelper().createFormulaEvaluator();
            Map<String, Integer> idx = new HashMap<>();
            for (Cell c : header) {
                String t = fmt.formatCellValue(c).trim();
                for (String col : COT) if (col.equalsIgnoreCase(t)) idx.putIfAbsent(col, c.getColumnIndex());
            }
            int headerRowNo = header.getRowNum() + 1;
            for (String col : COT) {
                if (!idx.containsKey(col)) errors.add(new RowError(headerRowNo, col, "Thiếu cột \"" + col + "\""));
            }
            if (!errors.isEmpty()) return 0;

            int total = 0;
            for (int r = header.getRowNum() + 1; r <= s.getLastRowNum(); r++) {
                Row row = s.getRow(r);
                if (row == null) continue;
                String ma = text(row, idx.get(COT_MA_CAN), fmt, eval);
                String loai = text(row, idx.get(COT_LOAI), fmt, eval);
                String cuRaw = text(row, idx.get(COT_CU), fmt, eval);
                String moiRaw = text(row, idx.get(COT_MOI), fmt, eval);
                if (ma.isEmpty() && loai.isEmpty() && cuRaw.isEmpty() && moiRaw.isEmpty()) continue;
                if (++total > MAX_ROWS) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "File vượt quá " + MAX_ROWS + " dòng dữ liệu");
                }
                int rowNo = r + 1;
                int before = errors.size();
                if (ma.isEmpty()) errors.add(new RowError(rowNo, COT_MA_CAN, "Thiếu mã căn hộ"));
                String feeType = parseLoai(loai);
                if (feeType == null) errors.add(new RowError(rowNo, COT_LOAI, "Loại phải là Điện hoặc Nước"));
                BigDecimal cu = number(row, idx.get(COT_CU), cuRaw, rowNo, COT_CU, errors);
                BigDecimal moi = number(row, idx.get(COT_MOI), moiRaw, rowNo, COT_MOI, errors);
                if (cu != null && moi != null && moi.compareTo(cu) < 0) {
                    errors.add(new RowError(rowNo, COT_MOI, "Chỉ số mới (" + moi.toPlainString()
                            + ") nhỏ hơn chỉ số cũ (" + cu.toPlainString() + ")"));
                }
                if (errors.size() == before) lines.add(new Line(rowNo, ma, feeType, cu, moi));
            }
            return total;
        } catch (ApiException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "File không đúng định dạng .xlsx");
        }
    }

    private static String text(Row row, int col, DataFormatter fmt, FormulaEvaluator eval) {
        Cell c = row.getCell(col);
        return c == null ? "" : fmt.formatCellValue(c, eval).trim();
    }

    private static BigDecimal number(Row row, int col, String raw, int rowNo, String column, List<RowError> errors) {
        if (raw.isEmpty()) {
            errors.add(new RowError(rowNo, column, "Thiếu " + column.toLowerCase(Locale.ROOT)));
            return null;
        }
        BigDecimal v;
        Cell c = row.getCell(col);
        try {
            if (c.getCellType() == CellType.NUMERIC
                    || (c.getCellType() == CellType.FORMULA && c.getCachedFormulaResultType() == CellType.NUMERIC)) {
                v = BigDecimal.valueOf(c.getNumericCellValue()).stripTrailingZeros();
            } else {
                v = new BigDecimal(raw.replace(" ", "").replace(',', '.'));
            }
        } catch (NumberFormatException | IllegalStateException e) {
            errors.add(new RowError(rowNo, column, "\"" + raw + "\" không phải là số"));
            return null;
        }
        if (v.signum() < 0) {
            errors.add(new RowError(rowNo, column, column + " không được âm"));
            return null;
        }
        if (v.compareTo(InvoiceService.CHI_SO_TOI_DA) > 0) {
            errors.add(new RowError(rowNo, column, column + " tối đa " + InvoiceService.CHI_SO_TOI_DA.toPlainString()));
            return null;
        }
        if (v.scale() > 2) {
            errors.add(new RowError(rowNo, column, column + " tối đa 2 chữ số thập phân"));
            return null;
        }
        return v;
    }

    private static String parseLoai(String s) {
        String t = s.trim().toLowerCase(Locale.ROOT);
        return switch (t) {
            case "điện", "dien", "electric" -> "ELECTRIC";
            case "nước", "nuoc", "water" -> "WATER";
            default -> null;
        };
    }

    private static String moTaTrangThai(String status) {
        return switch (status) {
            case "PAID" -> "đã thanh toán";
            case "PROCESSING" -> "đang xử lý thanh toán";
            case "CANCELLED" -> "đã hủy";
            case "OVERDUE" -> "đã quá hạn";
            default -> "ở trạng thái " + status;
        };
    }

    static YearMonth parsePeriod(String period) {
        try {
            if (period == null || !period.matches("\\d{4}-\\d{2}")) throw new DateTimeParseException("", "", 0);
            return YearMonth.parse(period);
        } catch (DateTimeParseException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "period phải dạng YYYY-MM");
        }
    }
}
