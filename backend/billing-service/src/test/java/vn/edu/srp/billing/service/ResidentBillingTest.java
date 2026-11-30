package vn.edu.srp.billing.service;

import org.junit.jupiter.api.*;
import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import vn.edu.srp.billing.repository.ApartmentReadRepository;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.repository.FeeTypeRepository;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.entity.InvoiceItem;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.repository.PaymentRepository;
import vn.edu.srp.billing.entity.ResidentRead;
import vn.edu.srp.billing.repository.ResidentReadRepository;

class ResidentBillingTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    ApartmentReadRepository apartments = mock(ApartmentReadRepository.class);
    FeeTypeRepository feeTypes = mock(FeeTypeRepository.class);
    ResidentReadRepository residents = mock(ResidentReadRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);

    ResidentService residentService = new ResidentService(residents);
    InvoiceService service = new InvoiceService(invoices, payments, apartments, feeTypes, outbox, residentService);

    UUID userId = UUID.randomUUID();

    Invoice invoice(String apartmentCode) {
        Invoice i = new Invoice("INV-2026-0001", apartmentCode, "2026-09", "UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(15), 500_000, null);
        i.replaceItems(List.of(new InvoiceItem("Phi quan ly", 500_000, (short) 0, "MANAGEMENT")));
        return i;
    }

    @BeforeEach
    void setUp() {
        when(residents.findById(userId)).thenReturn(Optional.of(
                new ResidentRead(userId, UUID.randomUUID(), "A1-101", "Nguyen Van A", "ACTIVE")));
        when(payments.findByInvoiceIdAndStatus(any(), any())).thenReturn(List.of());
    }

    @Test
    @DisplayName("chi tra hoa don cua can ho minh, kem tong con no")
    void onlyReturnsMyInvoices() {
        when(invoices.findByApartmentCode(eq("A1-101"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(invoice("A1-101"))));
        when(invoices.sumDue("A1-101")).thenReturn(500_000L);

        var res = service.myInvoices(userId.toString(), null, null, null, null);

        assertThat(res.page().items()).hasSize(1);
        assertThat(res.page().items().get(0).apartmentCode()).isEqualTo("A1-101");
        assertThat(res.totalDue()).isEqualTo(500_000L);
        verify(invoices).findByApartmentCode(eq("A1-101"), any(Pageable.class));
    }

    @Test
    @DisplayName("mo hoa don cua CAN KHAC -> 404, khong tiet lo hoa don do ton tai")
    void otherApartmentInvoice_returns404() {
        Invoice othersInvoice = invoice("B2-202");
        when(invoices.findById(othersInvoice.getId())).thenReturn(Optional.of(othersInvoice));

        assertThatThrownBy(() -> service.myInvoiceDetail(userId.toString(), othersInvoice.getId()))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    @DisplayName("mo hoa don cua chinh minh -> tra chi tiet kem loai phi tung dong")
    void myInvoice_returnsDetail() {
        Invoice mine = invoice("A1-101");
        when(invoices.findById(mine.getId())).thenReturn(Optional.of(mine));

        var res = service.myInvoiceDetail(userId.toString(), mine.getId());

        assertThat(res.items().get(0).feeTypeCode()).isEqualTo("MANAGEMENT");
    }

    @Test
    @DisplayName("tai khoan chua co ho so cu dan -> 403")
    void noProfile_returns403() {
        UUID unknown = UUID.randomUUID();
        when(residents.findById(unknown)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.myInvoices(unknown.toString(), null, null, null, null))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    /**
     * Bao dam yeu cau quan trong nhat cua task: A khong the thay hoa don cua B DU BIET dung UUID
     * cua hoa don do. residents luon tra ve can ho cua A (setUp), boi vay khac voi test
     * hoa_don_can_khac_thi_404 (chi khang dinh ket qua 404), test nay con khang dinh KHONG mot
     * truong nao cua hoa don B bi lo ra ngoai — kim tra ca ApiException lan payload deu khong the
     * ro ri du chi mot phan.
     */
    @Test
    @DisplayName("A biet dung UUID hoa don cua B nhung khong the trich duoc bat ky truong nao cua no")
    void cannotLeakAnyFieldOfOthersInvoice() {
        Invoice cuaB = invoice("B2-202");
        when(invoices.findById(cuaB.getId())).thenReturn(Optional.of(cuaB));

        ApiException error = catchThrowableOfType(ApiException.class,
                () -> service.myInvoiceDetail(userId.toString(), cuaB.getId()));

        assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(error.getMessage())
                .as("thong bao loi khong duoc chua ma can, so tien hay bat ky du lieu nao cua B")
                .doesNotContain("B2-202", "500000", "500,000", "500.000");
    }
}
