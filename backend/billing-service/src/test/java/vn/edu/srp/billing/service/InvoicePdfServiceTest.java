package vn.edu.srp.billing.service;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import org.junit.jupiter.api.*;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.entity.InvoiceItem;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.entity.Payment;
import vn.edu.srp.billing.repository.PaymentRepository;
import vn.edu.srp.billing.entity.ResidentRead;
import vn.edu.srp.billing.repository.ResidentReadRepository;

class InvoicePdfServiceTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    ResidentReadRepository residents = mock(ResidentReadRepository.class);
    InvoicePdfService service = new InvoicePdfService(invoices, payments,
            new ResidentService(residents), "Tòa nhà Smart Residence");

    UUID userId = UUID.randomUUID();

    Invoice invoice(String apartmentCode, String status) {
        Invoice i = new Invoice("INV-2026-0007", apartmentCode, "2026-09", status,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 15), 1_326_750, null);
        i.replaceItems(List.of(
                new InvoiceItem("Phí quản lý", 800_000, (short) 0, "MANAGEMENT"),
                new InvoiceItem("Tiền điện", 526_750, (short) 1, "ELECTRIC", "kWh",
                        new BigDecimal("100"), new BigDecimal("250.5"), new BigDecimal("150.5"), 3_500L)));
        return i;
    }

    @BeforeEach
    void setUp() {
        when(residents.findById(userId)).thenReturn(Optional.of(
                new ResidentRead(userId, UUID.randomUUID(), "A1-101", "Nguyen Van A", "ACTIVE")));
    }

    static String text(byte[] pdf) throws Exception {
        PdfReader reader = new PdfReader(pdf);
        try {
            StringBuilder sb = new StringBuilder();
            PdfTextExtractor ex = new PdfTextExtractor(reader);
            for (int p = 1; p <= reader.getNumberOfPages(); p++) sb.append(ex.getTextFromPage(p)).append('\n');
            return sb.toString();
        } finally {
            reader.close();
        }
    }

    @Test @DisplayName("PDF cu dan: bat dau %PDF, chu co dau doc lai duoc, co chi so x don gia")
    void pdfCuDan_coDau() throws Exception {
        Invoice inv = invoice("A1-101", "UNPAID");
        when(invoices.findById(inv.getId())).thenReturn(Optional.of(inv));

        InvoicePdfService.PdfFile f = service.cuaToi(userId.toString(), inv.getId());

        assertThat(new String(f.content(), 0, 4, StandardCharsets.US_ASCII)).isEqualTo("%PDF");
        assertThat(f.fileName()).isEqualTo("hoa-don-A1-101-2026-09.pdf");
        String t = text(f.content());
        assertThat(t).contains("Tòa nhà Smart Residence", "A1-101", "09/2026", "Phí quản lý", "Tiền điện",
                "Chưa thanh toán");
        assertThat(t).contains("150,5 kWh").contains("3.500");
        assertThat(t).doesNotContain("BIÊN NHẬN");
    }

    @Test @DisplayName("PDF hoa don da thanh toan: co BIEN NHAN + phuong thuc + ma giao dich")
    void pdfDaThanhToan_bienNhan() throws Exception {
        Invoice inv = invoice("A1-101", "PAID");
        when(invoices.findById(inv.getId())).thenReturn(Optional.of(inv));
        Payment p = new Payment(inv.getId(), 1_326_750, "MOMO", "SUCCEEDED", "ORDER-1");
        p.setProviderTxnId("MOMO-TXN-42");
        p.setPaidAt(Instant.parse("2026-09-10T03:00:00Z"));
        when(payments.findByInvoiceIdAndStatus(inv.getId(), "SUCCEEDED")).thenReturn(List.of(p));

        String t = text(service.quanTri("MANAGER", inv.getId()).content());

        assertThat(t).contains("BIÊN NHẬN", "MoMo", "MOMO-TXN-42", "Đã thanh toán");
    }

    @Test @DisplayName("cu dan lay PDF can khac -> 404")
    void canKhac_404() {
        Invoice inv = invoice("B2-202", "UNPAID");
        when(invoices.findById(inv.getId())).thenReturn(Optional.of(inv));

        assertThatThrownBy(() -> service.cuaToi(userId.toString(), inv.getId()))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test @DisplayName("PDF quan tri: RESIDENT -> 403")
    void quanTri_resident_403() {
        assertThatThrownBy(() -> service.quanTri("RESIDENT", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }
}
