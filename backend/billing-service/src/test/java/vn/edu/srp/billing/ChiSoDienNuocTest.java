package vn.edu.srp.billing;

import org.junit.jupiter.api.*;
import org.springframework.http.HttpStatus;
import vn.edu.srp.billing.dto.*;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import vn.edu.srp.billing.entity.ApartmentRead;
import vn.edu.srp.billing.repository.ApartmentReadRepository;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.entity.FeeType;
import vn.edu.srp.billing.repository.FeeTypeRepository;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.service.InvoiceService;
import vn.edu.srp.billing.repository.PaymentRepository;
import vn.edu.srp.billing.repository.ResidentReadRepository;
import vn.edu.srp.billing.service.ResidentService;

/** Dong dien/nuoc tinh tien tu chi so x don gia — server tinh, khong tin amount client gui. */
class ChiSoDienNuocTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    ApartmentReadRepository apartments = mock(ApartmentReadRepository.class);
    FeeTypeRepository feeTypes = mock(FeeTypeRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);
    ResidentService residentService = new ResidentService(mock(ResidentReadRepository.class));
    InvoiceService service = new InvoiceService(invoices, payments, apartments, feeTypes, outbox, residentService);

    @BeforeEach
    void setUp() {
        when(feeTypes.existsByCodeAndActiveTrue(any())).thenReturn(true);
        when(feeTypes.findById("ELECTRIC")).thenReturn(Optional.of(new FeeType("ELECTRIC", "Tien dien", "kWh", 3_500)));
        when(feeTypes.findById("WATER")).thenReturn(Optional.of(new FeeType("WATER", "Tien nuoc", "m3", 0)));
        when(apartments.findById("A1-101")).thenReturn(Optional.of(new ApartmentRead("A1-101", "A1", 800_000, "OCCUPIED")));
        when(invoices.save(any(Invoice.class))).thenAnswer(a -> a.getArgument(0));
    }

    CreateInvoiceRequest request(ItemRequest... items) {
        return new CreateInvoiceRequest("A1-101", "2026-09", LocalDate.of(2026, 9, 15), List.of(items), null);
    }

    static void assertStatus(Throwable e, HttpStatus status) {
        assertThat(e).isInstanceOf(ApiException.class);
        assertThat(((ApiException) e).getStatus()).isEqualTo(status);
    }

    @Test @DisplayName("chi so moi < chi so cu -> 400")
    void chiSoMoiNhoHonCu_400() {
        var item = new ItemRequest("Tien dien", 0, "ELECTRIC", new BigDecimal("200"), new BigDecimal("150"), null);
        assertThatThrownBy(() -> service.create(request(item)))
                .satisfies(e -> assertStatus(e, HttpStatus.BAD_REQUEST));
        verify(invoices, never()).save(any());
    }

    @Test @DisplayName("amount do server tinh = round(so luong x don gia mac dinh), bo qua amount client gui")
    void amountDoServerTinh() {
        var dien = new ItemRequest("Tien dien", 1, "ELECTRIC", new BigDecimal("100"), new BigDecimal("250.5"), null);
        var ql = new ItemRequest("Phi quan ly", 800_000, "MANAGEMENT");

        InvoiceResponse r = service.create(request(ql, dien));

        InvoiceItemResponse line = r.items().get(1);
        assertThat(line.soLuong()).isEqualByComparingTo("150.5");
        assertThat(line.donGia()).isEqualTo(3_500L);
        assertThat(line.unit()).isEqualTo("kWh");
        assertThat(line.chiSoCu()).isEqualByComparingTo("100");
        assertThat(line.chiSoMoi()).isEqualByComparingTo("250.5");
        assertThat(line.amount()).isEqualTo(526_750L);
        assertThat(r.totalAmount()).isEqualTo(800_000L + 526_750L);
        // dong khong co chi so giu hanh vi cu
        assertThat(r.items().get(0).amount()).isEqualTo(800_000L);
        assertThat(r.items().get(0).soLuong()).isNull();
    }

    @Test @DisplayName("lam tron tien ve dong gan nhat")
    void lamTron() {
        var nuoc = new ItemRequest("Tien nuoc", 0, "WATER", new BigDecimal("10.00"), new BigDecimal("10.33"), 6_869L);
        InvoiceResponse r = service.create(request(nuoc));
        // 0.33 * 6869 = 2266.77 -> 2267
        assertThat(r.items().get(0).amount()).isEqualTo(2_267L);
        assertThat(r.totalAmount()).isEqualTo(2_267L);
    }

    @Test @DisplayName("don gia mac dinh = 0 va khong gui don gia -> 400")
    void donGiaMacDinh0_400() {
        var nuoc = new ItemRequest("Tien nuoc", 0, "WATER", new BigDecimal("10"), new BigDecimal("20"), null);
        assertThatThrownBy(() -> service.create(request(nuoc)))
                .satisfies(e -> assertStatus(e, HttpStatus.BAD_REQUEST));
    }

    @Test @DisplayName("chi gui mot trong hai chi so -> 400")
    void thieuMotChiSo_400() {
        var dien = new ItemRequest("Tien dien", 0, "ELECTRIC", null, new BigDecimal("20"), null);
        assertThatThrownBy(() -> service.create(request(dien)))
                .satisfies(e -> assertStatus(e, HttpStatus.BAD_REQUEST));
    }

    @Test @DisplayName("sua hoa don: tong tinh lai tu dong do server tinh")
    void update_tinhLaiTong() {
        Invoice inv = new Invoice("INV-1", "A1-101", "2026-09", "UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(10), 100, null);
        UUID id = inv.getId();
        when(invoices.findByIdForUpdate(id)).thenReturn(Optional.of(inv));
        var dien = new ItemRequest("Tien dien", 999_999, "ELECTRIC", new BigDecimal("0"), new BigDecimal("10"), 4_000L);

        InvoiceResponse r = service.update(id, new UpdateInvoiceRequest(null, List.of(dien), null, null));

        assertThat(r.items().get(0).amount()).isEqualTo(40_000L);
        assertThat(r.totalAmount()).isEqualTo(40_000L);
    }

    @Test @DisplayName("don gia vuot gioi han -> 400 (khong tran so thanh 500)")
    void donGiaQuaLon_400() {
        var dien = new ItemRequest("Tien dien", 0, "ELECTRIC", new BigDecimal("0"), new BigDecimal("10"), 10_000_001L);
        assertThatThrownBy(() -> service.create(request(dien)))
                .satisfies(e -> assertStatus(e, HttpStatus.BAD_REQUEST));
    }

    @Test @DisplayName("chi so vuot gioi han -> 400")
    void chiSoQuaLon_400() {
        var dien = new ItemRequest("Tien dien", 0, "ELECTRIC", new BigDecimal("0"), new BigDecimal("100000000"), 3_500L);
        assertThatThrownBy(() -> service.create(request(dien)))
                .satisfies(e -> assertStatus(e, HttpStatus.BAD_REQUEST));
    }

    @Test @DisplayName("tong tien tran long -> 400")
    void tongTran_400() {
        var a = new ItemRequest("Phi 1", Long.MAX_VALUE, "OTHER");
        var b = new ItemRequest("Phi 2", 1, "OTHER");
        assertThatThrownBy(() -> service.create(request(a, b)))
                .satisfies(e -> assertStatus(e, HttpStatus.BAD_REQUEST));
    }

    @Test @DisplayName("doi han thanh toan -> xoa co da nhac sap han de nhac lai theo han moi")
    void doiHan_resetCoNhac() {
        Invoice inv = new Invoice("INV-2", "A1-101", "2026-09", "UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(2), 100, null);
        inv.setDueSoonNotifiedAt(java.time.Instant.now());
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));

        service.update(inv.getId(), new UpdateInvoiceRequest(LocalDate.now().plusDays(20), null, null, null));

        assertThat(inv.getDueSoonNotifiedAt()).isNull();
    }

    @Test @DisplayName("sua ghi chu, giu han -> giu co da nhac")
    void giuHan_giuCo() {
        Invoice inv = new Invoice("INV-3", "A1-101", "2026-09", "UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(2), 100, null);
        inv.setDueSoonNotifiedAt(java.time.Instant.now());
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));

        service.update(inv.getId(), new UpdateInvoiceRequest(inv.getDueDate(), null, "ghi chu", null));

        assertThat(inv.getDueSoonNotifiedAt()).isNotNull();
    }
}
