package vn.edu.srp.billing.service;

import com.lowagie.text.*;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.controller.InvoiceController;
import vn.edu.srp.billing.entity.InvoiceItem;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.entity.Payment;
import vn.edu.srp.billing.repository.PaymentRepository;

/**
 * Hoa don / bien nhan PDF. Font DejaVu Sans nhung trong resources/fonts (Identity-H) de chu tieng
 * Viet co dau hien dung tren moi may, khong phu thuoc font he thong.
 */
@Service
public class InvoicePdfService {

    public record PdfFile(String fileName, byte[] content) { }

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter NGAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter GIO = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy").withZone(ZONE);

    private final InvoiceRepository invoices;
    private final PaymentRepository payments;
    private final ResidentService residentService;
    private final String tenToaNha;
    private final BaseFont font;
    private final BaseFont fontDam;

    InvoicePdfService(InvoiceRepository invoices, PaymentRepository payments, ResidentService residentService,
                      @Value("${srp.billing.ten-toa-nha:Smart Residence}") String tenToaNha) {
        this.invoices = invoices; this.payments = payments;
        this.residentService = residentService; this.tenToaNha = tenToaNha;
        this.font = loadFont("DejaVuSans.ttf");
        this.fontDam = loadFont("DejaVuSans-Bold.ttf");
    }

    /** Cung cach kiem can nhu myInvoiceDetail: 404 khi hoa don thuoc can khac. */
    @Transactional(readOnly = true)
    public PdfFile cuaToi(String userId, UUID id) {
        String apartmentCode = residentService.myApartment(userId);
        Invoice inv = findOrThrow(id);
        if (!apartmentCode.equals(inv.getApartmentCode())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "khong tim thay hoa don");
        }
        return render(inv);
    }

    @Transactional(readOnly = true)
    public PdfFile quanTri(String roles, UUID id) {
        if (!InvoiceController.isAdmin(roles)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen xem hoa don");
        }
        return render(findOrThrow(id));
    }

    private Invoice findOrThrow(UUID id) {
        return invoices.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay hoa don"));
    }

    PdfFile render(Invoice inv) {
        boolean daThanhToan = "PAID".equals(inv.getStatus());
        List<Payment> daThu = daThanhToan ? payments.findByInvoiceIdAndStatus(inv.getId(), "SUCCEEDED") : List.of();
        Font thuong = new Font(font, 10);
        Font dam = new Font(fontDam, 10);
        Font tieuDe = new Font(fontDam, 16);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 40, 40, 40, 40);
        PdfWriter.getInstance(doc, out);
        doc.open();

        doc.add(new Paragraph(tenToaNha, dam));
        Paragraph title = new Paragraph(daThanhToan ? "BIÊN NHẬN THANH TOÁN" : "HÓA ĐƠN DỊCH VỤ", tieuDe);
        title.setAlignment(Element.ALIGN_CENTER);
        title.setSpacingBefore(8);
        title.setSpacingAfter(12);
        doc.add(title);

        doc.add(new Paragraph("Mã hóa đơn: " + inv.getCode(), thuong));
        doc.add(new Paragraph("Căn hộ: " + inv.getApartmentCode(), thuong));
        doc.add(new Paragraph("Kỳ: tháng " + kyHienThi(inv.getPeriod()), thuong));
        doc.add(new Paragraph("Ngày lập: " + inv.getIssueDate().format(NGAY)
                + "    Hạn thanh toán: " + inv.getDueDate().format(NGAY), thuong));
        doc.add(new Paragraph("Trạng thái: " + trangThai(inv.getStatus()), thuong));

        PdfPTable table = new PdfPTable(new float[] {4.5f, 4.5f, 2.5f});
        table.setWidthPercentage(100);
        table.setSpacingBefore(12);
        table.addCell(cell("Khoản phí", dam, Element.ALIGN_LEFT));
        table.addCell(cell("Chi tiết", dam, Element.ALIGN_LEFT));
        table.addCell(cell("Thành tiền", dam, Element.ALIGN_RIGHT));
        for (InvoiceItem it : inv.getItems()) {
            table.addCell(cell(it.getName(), thuong, Element.ALIGN_LEFT));
            table.addCell(cell(chiTiet(it), thuong, Element.ALIGN_LEFT));
            table.addCell(cell(tien(it.getAmount()), thuong, Element.ALIGN_RIGHT));
        }
        PdfPCell tong = cell("Tổng cộng", dam, Element.ALIGN_LEFT);
        tong.setColspan(2);
        table.addCell(tong);
        table.addCell(cell(tien(inv.getTotalAmount()), dam, Element.ALIGN_RIGHT));
        doc.add(table);

        if (daThanhToan) {
            Paragraph bn = new Paragraph("BIÊN NHẬN", dam);
            bn.setSpacingBefore(14);
            doc.add(bn);
            for (Payment p : daThu) {
                doc.add(new Paragraph("Phương thức: " + phuongThuc(p.getMethod())
                        + "    Số tiền: " + tien(p.getAmount()), thuong));
                doc.add(new Paragraph("Thời điểm: " + (p.getPaidAt() == null ? "-" : GIO.format(p.getPaidAt()))
                        + "    Mã giao dịch: " + maGiaoDich(p), thuong));
            }
        }
        doc.close();

        String fileName = "hoa-don-" + safe(inv.getApartmentCode()) + "-" + safe(inv.getPeriod()) + ".pdf";
        return new PdfFile(fileName, out.toByteArray());
    }

    private static PdfPCell cell(String text, Font f, int align) {
        PdfPCell c = new PdfPCell(new Phrase(text, f));
        c.setHorizontalAlignment(align);
        c.setPadding(5);
        return c;
    }

    private static String chiTiet(InvoiceItem it) {
        if (it.getSoLuong() == null || it.getDonGia() == null) return "";
        String unit = it.getUnit() == null ? "" : " " + it.getUnit();
        return "Chỉ số " + so(it.getChiSoCu()) + " → " + so(it.getChiSoMoi()) + " = "
                + so(it.getSoLuong()) + unit + " × " + tien(it.getDonGia());
    }

    private static String so(BigDecimal v) {
        return v == null ? "-" : v.stripTrailingZeros().toPlainString().replace('.', ',');
    }

    static String tien(long vnd) {
        return NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(vnd) + " đ";
    }

    private static String kyHienThi(String period) {
        return period != null && period.matches("\\d{4}-\\d{2}") ? period.substring(5) + "/" + period.substring(0, 4) : period;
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

    private static String phuongThuc(String m) {
        return "MOMO".equals(m) ? "MoMo" : "MANUAL".equals(m) ? "Thu tại ban quản lý" : m;
    }

    private static String maGiaoDich(Payment p) {
        if (p.getProviderTxnId() != null) return p.getProviderTxnId();
        if (p.getOurOrderId() != null) return p.getOurOrderId();
        return p.getId().toString();
    }

    private static String safe(String s) {
        return s == null ? "" : s.replaceAll("[^A-Za-z0-9-]", "-");
    }

    private static BaseFont loadFont(String file) {
        try (InputStream in = InvoicePdfService.class.getResourceAsStream("/fonts/" + file)) {
            if (in == null) throw new IllegalStateException("thieu font /fonts/" + file);
            return BaseFont.createFont(file, BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, in.readAllBytes(), null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
