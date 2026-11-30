package vn.edu.srp.billing.service;

import org.junit.jupiter.api.*;
import org.springframework.http.HttpStatus;
import vn.edu.srp.billing.dto.*;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.mockito.Mockito.inOrder;
import vn.edu.srp.billing.entity.ApartmentRead;
import vn.edu.srp.billing.repository.ApartmentReadRepository;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.event.BillingEvent;
import vn.edu.srp.billing.repository.FeeTypeRepository;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.entity.Payment;
import vn.edu.srp.billing.repository.PaymentRepository;
import vn.edu.srp.billing.repository.ResidentReadRepository;

class InvoiceServiceTest {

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
        when(feeTypes.existsByCodeAndActiveTrue(any())).thenReturn(true);
    }

    CreateInvoiceRequest validRequest() {
        return new CreateInvoiceRequest("A1-101", "2026-09", LocalDate.of(2026, 9, 15),
                List.of(new ItemRequest("Phi quan ly", 800_000, "MANAGEMENT"),
                        new ItemRequest("Phi gui xe", 120_000, "PARKING")), null);
    }

    @Test @DisplayName("tao hoa don: tong = tong item, trang thai UNPAID, phat su kien")
    void create_computesTotal() {
        when(apartments.findById("A1-101")).thenReturn(Optional.of(new ApartmentRead("A1-101","A1",800_000,"OCCUPIED")));
        when(invoices.existsByApartmentCodeAndPeriod("A1-101","2026-09")).thenReturn(false);
        when(invoices.count()).thenReturn(0L);
        when(invoices.save(any(Invoice.class))).thenAnswer(a -> a.getArgument(0));

        InvoiceResponse r = service.create(validRequest());

        assertThat(r.totalAmount()).isEqualTo(920_000);
        assertThat(r.status()).isEqualTo("UNPAID");
        assertThat(r.items()).hasSize(2);
        verify(outbox).record(any(BillingEvent.class));
    }

    @Test @DisplayName("can ho khong ton tai -> 400")
    void create_unknownApartment_returns400() {
        when(apartments.findById("Z9-999")).thenReturn(Optional.empty());
        CreateInvoiceRequest req = new CreateInvoiceRequest("Z9-999","2026-09", LocalDate.now(),
                List.of(new ItemRequest("Phi", 1000, "OTHER")), null);
        assertThatThrownBy(() -> service.create(req))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test @DisplayName("trung can + ky -> 409")
    void create_duplicatePeriod_returns409() {
        when(apartments.findById("A1-101")).thenReturn(Optional.of(new ApartmentRead("A1-101","A1",800_000,"OCCUPIED")));
        when(invoices.existsByApartmentCodeAndPeriod("A1-101","2026-09")).thenReturn(true);
        assertThatThrownBy(() -> service.create(validRequest()))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test @DisplayName("tao hoa don tu choi ky khong ton tai nhu thang 13")
    void create_invalidMonth_returns400() {
        CreateInvoiceRequest req = new CreateInvoiceRequest("A1-101", "2026-13", LocalDate.now(),
                List.of(new ItemRequest("Phi", 1000, "OTHER")), null);

        assertThatThrownBy(() -> service.create(req))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        verifyNoInteractions(apartments, invoices, outbox);
    }

    @Test @DisplayName("list: RESIDENT khong duoc xem -> 403")
    void list_blocksResident() {
        assertThatThrownBy(() -> service.list("RESIDENT", null, null, null, 0, 20))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test @DisplayName("get: RESIDENT khong duoc xem -> 403")
    void get_blocksResident() {
        UUID id = UUID.randomUUID();
        assertThatThrownBy(() -> service.get("RESIDENT", id))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
        verifyNoInteractions(invoices);
    }

    @Test @DisplayName("bao cao thu phi: tong tien dua tren invoice va payment SUCCEEDED")
    void bao_cao_thu_phi_tinh_tu_du_lieu_that() {
        when(invoices.count()).thenReturn(6L);
        when(invoices.sumGiaTriHoaDonChuaHuy()).thenReturn(10_000_000L);
        when(payments.sumGiaoDichDaThuTrenHoaDonChuaHuy()).thenReturn(7_000_000L);
        when(invoices.countByStatus("PAID")).thenReturn(2L);
        when(invoices.countByStatus("UNPAID")).thenReturn(1L);
        when(invoices.countByStatus("PROCESSING")).thenReturn(1L);
        when(invoices.countByStatus("OVERDUE")).thenReturn(1L);
        when(invoices.countByStatus("CANCELLED")).thenReturn(1L);

        RevenueSummaryResponse r = service.revenueSummary("MANAGER", null);

        assertThat(r.totalInvoices()).isEqualTo(6L);
        assertThat(r.paidInvoices()).isEqualTo(2L);
        assertThat(r.unpaidInvoices()).isEqualTo(1L);
        assertThat(r.processingInvoices()).isEqualTo(1L);
        assertThat(r.overdueInvoices()).isEqualTo(1L);
        assertThat(r.cancelledInvoices()).isEqualTo(1L);
        assertThat(r.billedAmount()).isEqualTo(10_000_000L);
        assertThat(r.collectedAmount()).isEqualTo(7_000_000L);
        assertThat(r.outstandingAmount()).isEqualTo(3_000_000L);
    }

    @Test @DisplayName("bao cao thu phi: RESIDENT khong duoc xem")
    void bao_cao_chan_resident() {
        assertThatThrownBy(() -> service.revenueSummary("RESIDENT", null))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
        verifyNoInteractions(invoices, payments);
    }

    @Test @DisplayName("update: huy hoa don da PAID -> 409")
    void update_cancelPaidInvoice_returns409() {
        UUID id = UUID.randomUUID();
        Invoice inv = new Invoice("INV-2026-0001", "A1-101", "2026-09", "PAID",
                LocalDate.now(), LocalDate.now().plusDays(15), 920_000, null);
        when(invoices.findByIdForUpdate(id)).thenReturn(Optional.of(inv));

        UpdateInvoiceRequest req = new UpdateInvoiceRequest(null, null, null, "CANCELLED");

        assertThatThrownBy(() -> service.update(id, req))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.CONFLICT));
        assertThat(inv.getStatus()).isEqualTo("PAID");
    }

    /**
     * Huy hoa don ma de lai don MoMo dang cho la de nguyen mot cua tra tien: payUrl da phat ra
     * truoc do con song 15 phut o MoMo, cu dan dang mo tab bam tra thi tien VAN ve. Phai vo hieu
     * don ngay trong cung transaction voi viec dat CANCELLED — dung cach recordManual da lam.
     */
    @Test @DisplayName("update CANCELLED: don MoMo dang cho phai bi vo hieu ngay trong cung transaction")
    void update_cancelInvalidatesPendingMomoOrder() {
        Invoice inv = new Invoice("INV-2026-0001", "A1-101", "2026-09", "UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(15), 920_000, null);
        Payment pending = new Payment(inv.getId(), 920_000, "MOMO", "PENDING", "ORD-CHO");
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));
        when(payments.findPendingMoMoForUpdate(inv.getId())).thenReturn(Optional.of(pending));

        service.update(inv.getId(), new UpdateInvoiceRequest(null, null, null, "CANCELLED"));

        assertThat(inv.getStatus()).isEqualTo("CANCELLED");
        assertThat(pending.getStatus())
                .as("payUrl da phat ra truoc do van song o MoMo; khong vo hieu la con thu duoc tien "
                        + "tren mot hoa don da huy")
                .isEqualTo("FAILED");
        verify(outbox).record(argThat(event -> "invoice.cancelled".equals(event.eventType())));
    }

    @Test @DisplayName("generate: moi can OCCUPIED mot hoa don, bo qua can da co ky do")
    void generate_isIdempotent() {
        when(apartments.findByStatus("OCCUPIED")).thenReturn(java.util.List.of(
                new ApartmentRead("A1-101","A1",800_000,"OCCUPIED"),
                new ApartmentRead("A1-102","A1",700_000,"OCCUPIED")));
        when(apartments.findById("A1-101")).thenReturn(java.util.Optional.of(
                new ApartmentRead("A1-101","A1",800_000,"OCCUPIED")));
        when(apartments.findById("A1-102")).thenReturn(java.util.Optional.of(
                new ApartmentRead("A1-102","A1",700_000,"OCCUPIED")));
        when(invoices.existsByApartmentCodeAndPeriod("A1-101","2026-09")).thenReturn(true);   // da co
        when(invoices.existsByApartmentCodeAndPeriod("A1-102","2026-09")).thenReturn(false);
        when(invoices.count()).thenReturn(5L);
        when(invoices.save(any(Invoice.class))).thenAnswer(a -> a.getArgument(0));

        var r = service.generate(new vn.edu.srp.billing.dto.GenerateRequest(
                "2026-09", java.time.LocalDate.now().plusDays(15), null));

        assertThat(r.created()).isEqualTo(1);
        assertThat(r.skipped()).isEqualTo(1);
        assertThat(r.alreadyInvoiced()).isEqualTo(1);
        verify(invoices, times(1)).save(any(Invoice.class));
    }

    @Test @DisplayName("generate: chi tao cho danh sach ma can duoc gui xuong")
    void generate_usesGivenApartmentList() {
        when(apartments.findById("B2-101")).thenReturn(java.util.Optional.of(
                new ApartmentRead("B2-101","B2",900_000,"OCCUPIED")));
        when(invoices.existsByApartmentCodeAndPeriod(any(), any())).thenReturn(false);
        when(invoices.count()).thenReturn(0L);
        when(invoices.save(any(Invoice.class))).thenAnswer(a -> a.getArgument(0));

        var r = service.generate(new vn.edu.srp.billing.dto.GenerateRequest(
                "2026-09", java.time.LocalDate.now().plusDays(15), java.util.List.of("B2-101")));

        assertThat(r.created()).isEqualTo(1);
        // KHONG duoc dung findByStatus khi da co danh sach ma can tuong minh
        verify(apartments, never()).findByStatus(any());
    }

    /**
     * Hoa don 0 dong khong ai tra duoc — {@code reserveOrder} tu choi so tien <= 0 — va cung
     * khong tu mat di. Sinh no ra la tao rac vinh vien, nen bo qua ngay tu dau.
     */
    @Test @DisplayName("generate: bo qua can co monthly_fee = 0, dem rieng")
    void generate_skipsApartmentWithoutFee() {
        when(apartments.findById("A1-302")).thenReturn(java.util.Optional.of(
                new ApartmentRead("A1-302","A1",0,"VACANT")));

        var r = service.generate(new vn.edu.srp.billing.dto.GenerateRequest(
                "2026-09", java.time.LocalDate.now().plusDays(15), java.util.List.of("A1-302")));

        assertThat(r.created()).isZero();
        assertThat(r.noFee()).isEqualTo(1);
        verify(invoices, never()).save(any(Invoice.class));
    }

    @Test @DisplayName("generate: ma can khong co trong danh muc thi dem rieng, khong no")
    void generate_unknownApartmentCode_countsSeparately() {
        when(apartments.findById("ZZ-999")).thenReturn(java.util.Optional.empty());

        var r = service.generate(new vn.edu.srp.billing.dto.GenerateRequest(
                "2026-09", java.time.LocalDate.now().plusDays(15), java.util.List.of("ZZ-999")));

        assertThat(r.created()).isZero();
        assertThat(r.notFound()).isEqualTo(1);
        verify(invoices, never()).save(any(Invoice.class));
    }

    @Test @DisplayName("generate tu choi ky khong ton tai nhu thang 13")
    void generate_invalidMonth_returns400() {
        var req = new vn.edu.srp.billing.dto.GenerateRequest(
                "2026-13", LocalDate.now().plusDays(15), List.of("A1-101"));

        assertThatThrownBy(() -> service.generate(req))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        verifyNoInteractions(apartments, invoices, outbox);
    }

    /**
     * I8 — THU TU KHOA. {@link PaymentRepository#findByOurOrderIdForUpdate} va spec §5b tuyen bo
     * mot bat bien ap dung o MOI duong ghi tien: khoa payment TRUOC, hoa don SAU. Nhanh huy hoa don
     * lay khoa nguoc chieu, nen no bat tay voi settle/recordManual theo hai huong doi nhau va
     * Postgres abort mot ben — kich ban that la quan tri bam huy dung luc IPN cua chinh hoa don do
     * dang ve. Khong hong du lieu, nhung hoac mot IPN bi huy, hoac lenh huy tra 500.
     */
    @Test @DisplayName("I8: huy hoa don khoa payment TRUOC roi moi doc hoa don")
    void cancelInvoice_locksPaymentFirst() {
        Invoice inv = new Invoice("INV-2026-0001", "A1-101", "2026-09", "UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(15), 920_000, null);
        Payment pending = new Payment(inv.getId(), 920_000, "MOMO", "PENDING", "ORD-CHO");
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));
        when(payments.findPendingMoMoForUpdate(inv.getId())).thenReturn(Optional.of(pending));

        service.update(inv.getId(), new UpdateInvoiceRequest(null, null, null, "CANCELLED"));

        var order = inOrder(payments, invoices);
        order.verify(payments).findPendingMoMoForUpdate(inv.getId());
        order.verify(invoices).findByIdForUpdate(inv.getId());
        verify(payments, never()).findPendingMoMo(any());
        verify(invoices, never()).findById(any());
    }

    @Test @DisplayName("I8: sua hoa don khong dung toi trang thai -> khong lay khoa payment vo ich")
    void ordinaryEdit_doesNotLockPayment() {
        Invoice inv = new Invoice("INV-2026-0001", "A1-101", "2026-09", "UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(15), 920_000, null);
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));

        service.update(inv.getId(), new UpdateInvoiceRequest(LocalDate.now().plusDays(30), null, null, null));

        verify(payments, never()).findPendingMoMoForUpdate(any());
    }
}
