package vn.edu.srp.billing.service;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import vn.edu.srp.billing.dto.ImportResult;
import vn.edu.srp.billing.dto.ImportResult.RowError;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import vn.edu.srp.billing.entity.ApartmentRead;
import vn.edu.srp.billing.repository.ApartmentReadRepository;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.entity.FeeType;
import vn.edu.srp.billing.repository.FeeTypeRepository;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.entity.InvoiceItem;
import vn.edu.srp.billing.repository.InvoiceRepository;

/** Nhap chi so dien nuoc tu Excel (#5): tat ca hoac khong, loi theo dong, tinh tien theo don gia. */
public class MeterReadingServiceTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    ApartmentReadRepository apartments = mock(ApartmentReadRepository.class);
    FeeTypeRepository feeTypes = mock(FeeTypeRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);
    InvoiceService invoiceService = mock(InvoiceService.class);
    MeterReadingService service = new MeterReadingService(invoices, apartments, feeTypes, outbox, invoiceService, 15);

    Invoice unpaid;

    @BeforeEach
    void setUp() {
        when(feeTypes.findById("ELECTRIC")).thenReturn(Optional.of(new FeeType("ELECTRIC", "Tiền điện", "kWh", 3_500)));
        when(feeTypes.findById("WATER")).thenReturn(Optional.of(new FeeType("WATER", "Tiền nước", "m3", 15_000)));
        for (String c : List.of("A1-101", "A1-102", "A1-103")) {
            when(apartments.findById(c)).thenReturn(Optional.of(new ApartmentRead(c, "A1", 800_000, "OCCUPIED")));
        }
        when(invoices.findStatusByApartmentCodeAndPeriod(anyString(), anyString())).thenReturn(Optional.empty());
        when(invoices.findIdByApartmentCodeAndPeriod(anyString(), anyString())).thenReturn(Optional.empty());
        when(invoices.save(any(Invoice.class))).thenAnswer(a -> a.getArgument(0));
        when(invoiceService.generateCode()).thenReturn("INV-2026-0100", "INV-2026-0101", "INV-2026-0102");

        // A1-101 da co hoa don UNPAID: phi quan ly + mot dong dien cu (se bi thay)
        unpaid = new Invoice("INV-2026-0001", "A1-101", "2026-10", "UNPAID",
                LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 15), 1_150_000, null);
        unpaid.replaceItems(new ArrayList<>(List.of(
                new InvoiceItem("Phi quan ly", 800_000, (short) 0, "MANAGEMENT"),
                new InvoiceItem("Tiền điện", 350_000, (short) 1, "ELECTRIC", "kWh",
                        BigDecimal.ZERO, BigDecimal.valueOf(100), BigDecimal.valueOf(100), 3_500L))));
        unpaid.setTotalAmount(1_150_000);
        when(invoices.findStatusByApartmentCodeAndPeriod("A1-101", "2026-10")).thenReturn(Optional.of("UNPAID"));
        when(invoices.findIdByApartmentCodeAndPeriod("A1-101", "2026-10")).thenReturn(Optional.of(unpaid.getId()));
        when(invoices.findByIdForUpdate(unpaid.getId())).thenReturn(Optional.of(unpaid));
    }

    /** headers + rows; null trong row = o trong. So duoc ghi thanh o NUMERIC. */
    public static MockMultipartFile xlsx(String[] headers, Object[]... rows) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet s = wb.createSheet("x");
            Row h = s.createRow(0);
            for (int i = 0; i < headers.length; i++) h.createCell(i).setCellValue(headers[i]);
            for (int r = 0; r < rows.length; r++) {
                Row row = s.createRow(r + 1);
                for (int c = 0; c < rows[r].length; c++) {
                    Object v = rows[r][c];
                    if (v instanceof Number n) row.createCell(c).setCellValue(n.doubleValue());
                    else if (v != null) row.createCell(c).setCellValue(v.toString());
                }
            }
            wb.write(out);
            return new MockMultipartFile("file", "chi-so.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", out.toByteArray());
        }
    }

    public static final String[] H = {"Mã căn hộ", "Loại", "Chỉ số cũ", "Chỉ số mới"};

    @Test
    @DisplayName("hop le: thay dong dien cua hoa don UNPAID, tao hoa don moi cho can chua co, tinh tien theo don gia")
    void hopLe_ghiDung() throws Exception {
        var file = xlsx(H,
                new Object[]{"A1-101", "Điện", 100, 250.5},
                new Object[]{"A1-101", "Nước", 10, 15},
                new Object[]{null, null, null, null},                 // dong trong: bo qua
                new Object[]{"A1-102", "nuoc", "20", "23,5"});

        ImportResult r = service.importReadings("2026-10", file, false);

        assertThat(r.errors()).isEmpty();
        assertThat(r.total()).isEqualTo(3);
        assertThat(r.updated()).isEqualTo(1);
        assertThat(r.created()).isEqualTo(1);
        assertThat(r.dryRun()).isFalse();

        // A1-101: MANAGEMENT giu nguyen, ELECTRIC cu bi thay, them WATER
        assertThat(unpaid.getItems()).extracting(InvoiceItem::getFeeTypeCode)
                .containsExactly("MANAGEMENT", "ELECTRIC", "WATER");
        InvoiceItem dien = unpaid.getItems().get(1);
        assertThat(dien.getSoLuong()).isEqualByComparingTo("150.5");
        assertThat(dien.getDonGia()).isEqualTo(3_500L);
        assertThat(dien.getAmount()).isEqualTo(526_750L);           // 150.5 x 3500
        assertThat(unpaid.getItems().get(2).getAmount()).isEqualTo(75_000L); // 5 x 15000
        assertThat(unpaid.getTotalAmount()).isEqualTo(800_000L + 526_750L + 75_000L);

        // A1-102: hoa don moi, han = ngay 15 cua ky nhung khong som hon hom nay + 7, chi gom dong nuoc
        var captor = org.mockito.ArgumentCaptor.forClass(Invoice.class);
        verify(invoices, times(2)).save(captor.capture());
        Invoice moi = captor.getAllValues().stream().filter(i -> i.getApartmentCode().equals("A1-102")).findFirst().orElseThrow();
        assertThat(moi.getStatus()).isEqualTo("UNPAID");
        assertThat(moi.getPeriod()).isEqualTo("2026-10");
        LocalDate toiThieu = LocalDate.now(DueSoonJob.ZONE).plusDays(7);
        LocalDate ngay15 = LocalDate.of(2026, 10, 15);
        assertThat(moi.getDueDate()).isEqualTo(ngay15.isBefore(toiThieu) ? toiThieu : ngay15);
        assertThat(moi.getItems()).singleElement().satisfies(it -> {
            assertThat(it.getFeeTypeCode()).isEqualTo("WATER");
            assertThat(it.getAmount()).isEqualTo(52_500L);          // 3.5 x 15000
        });
        assertThat(moi.getTotalAmount()).isEqualTo(52_500L);
        verify(outbox, times(1)).record(any()); // chi hoa don moi phat invoice.issued
    }

    @Test
    @DisplayName("co loi o bat ky dong nao -> khong ghi gi, tra loi theo dong/cot")
    void coLoi_khongGhiGi() throws Exception {
        when(invoices.findStatusByApartmentCodeAndPeriod("A1-103", "2026-10")).thenReturn(Optional.of("PAID"));
        var file = xlsx(H,
                new Object[]{"A1-102", "Điện", 100, 120},              // hop le
                new Object[]{"A1-101", "Điện", 200, 150},              // moi < cu
                new Object[]{"Z9-999", "Nước", 1, 2},                  // can khong co
                new Object[]{"A1-103", "Điện", 1, 2},                  // hoa don da PAID
                new Object[]{"A1-102", "Gas", 1, 2},                   // loai sai
                new Object[]{"A1-102", "Nước", "abc", 2},              // khong phai so
                new Object[]{"A1-102", "Điện", 120, 130});             // trung dong

        ImportResult r = service.importReadings("2026-10", file, false);

        assertThat(r.errors()).extracting(RowError::row, RowError::column).containsExactly(
                tuple(3, "Chỉ số mới"), tuple(4, "Mã căn hộ"), tuple(5, "Mã căn hộ"),
                tuple(6, "Loại"), tuple(7, "Chỉ số cũ"), tuple(8, "Loại"));
        assertThat(r.errors().get(2).message()).contains("đã thanh toán");
        assertThat(r.total()).isEqualTo(7);
        assertThat(r.created()).isZero();
        assertThat(r.updated()).isZero();
        verify(invoices, never()).save(any());
        verifyNoInteractions(outbox);
        assertThat(unpaid.getTotalAmount()).isEqualTo(1_150_000L);
    }

    @Test
    @DisplayName("dryRun hop le -> bao so se tao/cap nhat nhung khong ghi")
    void dryRun_khongGhi() throws Exception {
        var file = xlsx(H, new Object[]{"A1-101", "Điện", 100, 200}, new Object[]{"A1-102", "Điện", 0, 10});

        ImportResult r = service.importReadings("2026-10", file, true);

        assertThat(r.dryRun()).isTrue();
        assertThat(r.errors()).isEmpty();
        assertThat(r.created()).isEqualTo(1);
        assertThat(r.updated()).isEqualTo(1);
        verify(invoices, never()).save(any());
        verify(invoices, never()).findByIdForUpdate(any());
        assertThat(unpaid.getTotalAmount()).isEqualTo(1_150_000L);
    }

    @Test
    @DisplayName("khop cot theo TIEU DE khong theo vi tri; thieu cot -> loi o dong tieu de")
    void khopTheoTieuDe() throws Exception {
        var doiCho = xlsx(new String[]{"Chỉ số mới", "Ghi chú", "Mã căn hộ", "Chỉ số cũ", "Loại"},
                new Object[]{110, "x", "A1-102", 100, "Điện"});
        ImportResult r = service.importReadings("2026-10", doiCho, true);
        assertThat(r.errors()).isEmpty();
        assertThat(r.created()).isEqualTo(1);

        var thieu = xlsx(new String[]{"Mã căn hộ", "Loại", "Chỉ số mới"}, new Object[]{"A1-102", "Điện", 1});
        ImportResult r2 = service.importReadings("2026-10", thieu, true);
        assertThat(r2.errors()).singleElement().satisfies(e -> {
            assertThat(e.row()).isEqualTo(1);
            assertThat(e.column()).isEqualTo("Chỉ số cũ");
        });
    }

    @Test
    @DisplayName("chua cau hinh don gia (unit_price = 0) -> loi dong")
    void chuaCoDonGia() throws Exception {
        when(feeTypes.findById("WATER")).thenReturn(Optional.of(new FeeType("WATER", "Tiền nước", "m3", 0)));
        ImportResult r = service.importReadings("2026-10", xlsx(H, new Object[]{"A1-102", "Nước", 1, 2}), false);
        assertThat(r.errors()).singleElement().satisfies(e -> assertThat(e.message()).contains("đơn giá"));
        verify(invoices, never()).save(any());
    }

    @Test
    @DisplayName("file khong phai xlsx / period sai -> 400")
    void fileSai_400() {
        var rac = new MockMultipartFile("file", "a.xlsx", "application/octet-stream", "khong phai excel".getBytes());
        assertThatThrownBy(() -> service.importReadings("2026-10", rac, true))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> service.importReadings("2026-13", rac, true))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    @DisplayName("mau: dien san can dang o, 2 dong/can, chi so cu = chi so moi ky truoc")
    void mau_dienSanChiSoCu() throws Exception {
        when(apartments.findByStatus("OCCUPIED")).thenReturn(List.of(
                new ApartmentRead("A1-102", "A1", 1, "OCCUPIED"), new ApartmentRead("A1-101", "A1", 1, "OCCUPIED")));
        when(invoices.findMeterReadings("2026-09")).thenReturn(List.<Object[]>of(
                new Object[]{"A1-101", "ELECTRIC", new BigDecimal("250.50")}));

        byte[] b = service.template("2026-10");

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(b))) {
            Sheet s = wb.getSheetAt(0);
            assertThat(s.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Mã căn hộ");
            assertThat(s.getRow(0).getCell(3).getStringCellValue()).isEqualTo("Chỉ số mới");
            assertThat(s.getLastRowNum()).isEqualTo(4);
            assertThat(s.getRow(1).getCell(0).getStringCellValue()).isEqualTo("A1-101");
            assertThat(s.getRow(1).getCell(1).getStringCellValue()).isEqualTo("Điện");
            assertThat(s.getRow(1).getCell(2).getNumericCellValue()).isEqualTo(250.5);
            assertThat(s.getRow(2).getCell(1).getStringCellValue()).isEqualTo("Nước");
            assertThat(s.getRow(2).getCell(2)).isNull();
            assertThat(s.getRow(3).getCell(0).getStringCellValue()).isEqualTo("A1-102");
        }
    }
}
