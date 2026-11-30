package vn.edu.srp.billing.entity;

import org.junit.jupiter.api.*;
import org.springframework.http.HttpStatus;
import vn.edu.srp.billing.dto.CreateInvoiceRequest;
import vn.edu.srp.billing.dto.ItemRequest;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import vn.edu.srp.billing.repository.ApartmentReadRepository;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.repository.FeeTypeRepository;
import vn.edu.srp.billing.dto.GenerateRequest;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.service.InvoiceService;
import vn.edu.srp.billing.repository.PaymentRepository;
import vn.edu.srp.billing.repository.ResidentReadRepository;
import vn.edu.srp.billing.service.ResidentService;

class FeeTypeTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    ApartmentReadRepository apartments = mock(ApartmentReadRepository.class);
    FeeTypeRepository feeTypes = mock(FeeTypeRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);
    ResidentReadRepository residents = mock(ResidentReadRepository.class);
    ResidentService residentService = new ResidentService(residents);
    InvoiceService service = new InvoiceService(invoices, payments, apartments, feeTypes, outbox, residentService);

    @BeforeEach
    void setUp() {
        when(apartments.findById("A1-101")).thenReturn(Optional.of(
                new ApartmentRead("A1-101", "A1", 500_000, "OCCUPIED")));
        when(invoices.existsByApartmentCodeAndPeriod(any(), any())).thenReturn(false);
        when(invoices.save(any(Invoice.class))).thenAnswer(a -> a.getArgument(0));
        when(payments.findByInvoiceIdAndStatus(any(), any())).thenReturn(List.of());
        when(feeTypes.existsByCodeAndActiveTrue(any())).thenReturn(true);
    }

    CreateInvoiceRequest req(String feeTypeCode) {
        return new CreateInvoiceRequest("A1-101", "2026-09", LocalDate.now().plusDays(15),
                List.of(new ItemRequest("Phi quan ly", 500_000, feeTypeCode)), null);
    }

    @Test
    @DisplayName("tao hoa don giu lai ma loai phi tren tung dong")
    void keepsFeeTypeCode() {
        var res = service.create(req("MANAGEMENT"));

        assertThat(res.items()).hasSize(1);
        assertThat(res.items().get(0).feeTypeCode()).isEqualTo("MANAGEMENT");
    }

    @Test
    @DisplayName("loai phi khong ton tai hoac da vo hieu hoa -> 400")
    void unknownFeeType_returns400() {
        when(feeTypes.existsByCodeAndActiveTrue("KHONG_CO")).thenReturn(false);

        assertThatThrownBy(() -> service.create(req("KHONG_CO")))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

        verify(invoices, never()).save(any());
    }

    @Test
    @DisplayName("generate() gan loai MANAGEMENT cho dong sinh tu monthly_fee")
    void generate_assignsManagementFeeType() {
        when(apartments.findByStatus("OCCUPIED")).thenReturn(List.of(
                new ApartmentRead("A1-101", "A1", 500_000, "OCCUPIED")));
        when(apartments.findById("A1-101")).thenReturn(Optional.of(
                new ApartmentRead("A1-101", "A1", 500_000, "OCCUPIED")));

        service.generate(new vn.edu.srp.billing.dto.GenerateRequest(
                "2026-09", LocalDate.now().plusDays(15), null));

        var captor = org.mockito.ArgumentCaptor.forClass(Invoice.class);
        verify(invoices).save(captor.capture());
        assertThat(captor.getValue().getItems().get(0).getFeeTypeCode()).isEqualTo("MANAGEMENT");
    }
}
