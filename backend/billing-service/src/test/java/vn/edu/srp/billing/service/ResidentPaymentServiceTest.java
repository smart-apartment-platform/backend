package vn.edu.srp.billing.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import vn.edu.srp.billing.client.PaymentGateway;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.entity.IdempotencyKey;
import vn.edu.srp.billing.repository.IdempotencyKeyRepository;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.entity.Payment;
import vn.edu.srp.billing.repository.PaymentRepository;
import vn.edu.srp.billing.entity.ResidentRead;
import vn.edu.srp.billing.repository.ResidentReadRepository;

/**
 * Cay 3.2 / 3.3 va loi 4: cu dan tra hoa don CUA CHINH MINH, xem lich su giao dich cua chinh
 * can ho minh, va xac nhan duoc ket qua thanh toan khi MoMo da ve /billing/return.
 *
 * <p>Tinh chat duoc bao ve o day la CACH LY DU LIEU: cu dan A khong duoc thay bat ky thu gi cua
 * can B, KE CA khi biet dung UUID/orderId. Moi truong hop "cua can khac" phai tra 404 voi thong
 * diep TRUNG KHIT voi 404 that, neu khong client do duoc su ton tai cua ban ghi.
 */
class ResidentPaymentServiceTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    PaymentIpnLogWriter ipnLogWriter = mock(PaymentIpnLogWriter.class);
    ResidentReadRepository residents = mock(ResidentReadRepository.class);
    IdempotencyKeyRepository idemRepo = mock(IdempotencyKeyRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);
    PaymentGateway momo = mock(PaymentGateway.class);

    ObjectMapper json = new ObjectMapper();
    ResidentService residentService = new ResidentService(residents);
    IdempotencyService idem = new IdempotencyService(idemRepo, json);
    PaymentService paymentService =
            new PaymentService(invoices, payments, outbox, momo, json, ipnLogWriter);
    MoMoCheckoutService checkout = new MoMoCheckoutService(paymentService, momo);
    ResidentPaymentService service =
            new ResidentPaymentService(residentService, idem, checkout, payments, invoices);

    UUID userId = UUID.randomUUID();
    Invoice myInvoice;

    @BeforeEach
    void setUp() {
        when(residents.findById(userId)).thenReturn(Optional.of(
                new ResidentRead(userId, UUID.randomUUID(), "A1-101", "Nguyen Van A", "ACTIVE")));
        // claim-first: mac dinh chiem duoc khoa (khong co ai giu truoc).
        when(idemRepo.acquireLock(anyString(), anyString(), anyString())).thenReturn(1);
        myInvoice = new Invoice("INV-2026-0001", "A1-101", "2026-09", "UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(15), 500_000, null);
        when(invoices.findById(myInvoice.getId())).thenReturn(Optional.of(myInvoice));
        when(invoices.findByIdForUpdate(myInvoice.getId())).thenReturn(Optional.of(myInvoice));
        when(payments.findPendingMoMo(any())).thenReturn(Optional.empty());
        // Nhip 3 cua startMoMo doc LAI ban ghi theo id (transaction moi), nen mock phai mo phong
        // duoc hanh vi luu-roi-tim-lai chu khong chi tra ve doi tuong da truyen vao.
        Map<UUID, Payment> saved = new HashMap<>();
        when(payments.save(any(Payment.class))).thenAnswer(a -> {
            Payment p = a.getArgument(0);
            saved.put(p.getId(), p);
            return p;
        });
        when(payments.findById(any())).thenAnswer(a -> Optional.ofNullable(saved.get(a.getArgument(0))));
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenReturn(new PaymentGateway.CreateResult("https://momo.vn/pay/abc", "{}"));
    }

    // --- cay 3.2: tra tien hoa don cua chinh minh ---

    @Test
    @DisplayName("cu dan tra hoa don cua CAN KHAC -> 404, khong cham toi MoMo va khong chiem khoa")
    void payOtherApartmentInvoice_returns404() {
        Invoice othersInvoice = new Invoice("INV-2026-0002", "B2-202", "2026-09", "UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(15), 500_000, null);
        when(invoices.findById(othersInvoice.getId())).thenReturn(Optional.of(othersInvoice));

        ApiException error = catchThrowableOfType(ApiException.class,
                () -> service.payMyInvoice(userId.toString(), othersInvoice.getId(), "k1"));

        assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(error.getMessage())
                .as("404 cua 'can khac' phai TRUNG KHIT 404 that, khong lo du lieu cua B")
                .isEqualTo("khong tim thay hoa don")
                .doesNotContain("B2-202");
        verify(momo, never()).createPayment(anyString(), anyLong(), anyString());
        verify(idemRepo, never()).acquireLock(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("hoa don khong ton tai -> 404 y het truong hop can khac")
    void nonexistentInvoice_returns404Identically() {
        UUID unknownId = UUID.randomUUID();
        when(invoices.findById(unknownId)).thenReturn(Optional.empty());

        ApiException error = catchThrowableOfType(ApiException.class,
                () -> service.payMyInvoice(userId.toString(), unknownId, "k1"));

        assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(error.getMessage()).isEqualTo("khong tim thay hoa don");
    }

    @Test
    @DisplayName("thieu Idempotency-Key -> 400, khong goi MoMo")
    void missingIdempotencyKey_returns400() {
        assertThatThrownBy(() -> service.payMyInvoice(userId.toString(), myInvoice.getId(), null))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

        verify(momo, never()).createPayment(anyString(), anyLong(), anyString());
    }

    @Test
    @DisplayName("tra hoa don cua minh -> di qua idempotency roi tao don MoMo, tra payUrl")
    void payMyInvoice_succeeds() {
        var res = service.payMyInvoice(userId.toString(), myInvoice.getId(), "k1");

        assertThat(res.payUrl()).isEqualTo("https://momo.vn/pay/abc");
        verify(idemRepo).acquireLock(eq("k1"), anyString(), anyString());
        verify(idemRepo).recordResult(eq("k1"), anyString(), eq(200));
        verify(momo).createPayment(anyString(), anyLong(), anyString());
    }

    @Test
    @DisplayName("gui lai dung Idempotency-Key -> tra ket qua cu, KHONG tao don MoMo lan hai")
    void resendSameKey_doesNotCreateSecondOrder() {
        when(idemRepo.acquireLock(anyString(), anyString(), anyString())).thenReturn(0);
        when(idemRepo.findById("k1")).thenReturn(Optional.of(new IdempotencyKey("k1",
                "POST /invoices/toi/" + myInvoice.getId() + "/pay/momo",
                IdempotencyService.sha256Hex(myInvoice.getId().toString()), 200,
                "{\"payUrl\":\"https://momo.vn/pay/abc\"}")));

        var res = service.payMyInvoice(userId.toString(), myInvoice.getId(), "k1");

        assertThat(res.payUrl()).isEqualTo("https://momo.vn/pay/abc");
        verify(momo, never()).createPayment(anyString(), anyLong(), anyString());
    }

    // --- cay 3.3: lich su giao dich ---

    @Test
    @DisplayName("lich su giao dich chi hoi DB theo dung can ho cua minh, kem ma hoa don")
    void history_onlyMine() {
        Payment p = new Payment(myInvoice.getId(), 500_000, "MOMO", "SUCCEEDED", "ORD-1");
        when(payments.apartmentHistory(eq("A1-101"), any(), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(p)));
        when(invoices.findAllById(any())).thenReturn(List.of(myInvoice));

        var trang = service.myPaymentHistory(userId.toString(), null, null, null, null);

        assertThat(trang.items()).hasSize(1);
        assertThat(trang.items().get(0).invoiceCode()).isEqualTo("INV-2026-0001");
        assertThat(trang.items().get(0).orderId()).isEqualTo("ORD-1");
        verify(payments).apartmentHistory(eq("A1-101"), any(), any(), any(Pageable.class));
    }

    @Test
    @DisplayName("loc from/to duoc quy ve khoang thoi gian, 'to' tinh het ngay do")
    void filtersByDateRange() {
        when(payments.apartmentHistory(anyString(), any(), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        service.myPaymentHistory(userId.toString(), LocalDate.of(2026, 9, 1),
                LocalDate.of(2026, 9, 30), null, null);

        var fromCaptor = org.mockito.ArgumentCaptor.forClass(Instant.class);
        var toCaptor = org.mockito.ArgumentCaptor.forClass(Instant.class);
        verify(payments).apartmentHistory(eq("A1-101"), fromCaptor.capture(), toCaptor.capture(), any(Pageable.class));
        assertThat(fromCaptor.getValue()).isEqualTo(ResidentPaymentService.startOfDay(LocalDate.of(2026, 9, 1)));
        assertThat(toCaptor.getValue())
                .as("moc tren la MO, nen phai la dau ngay 1/10 thi 30/9 moi duoc tinh du")
                .isEqualTo(ResidentPaymentService.startOfDay(LocalDate.of(2026, 10, 1)));
    }

    /**
     * {@code DateTimeFormatter.ISO_DATE} nhan ca nam mo rong, nen {@code ?to=%2B999999999-12-31}
     * la mot URL hop le va cham toi duoc {@code to.plusDays(1)} — no nem DateTimeException va
     * endpoint tra 500 cho mot loi cua THAM SO. Tham so vo ly phai la 400.
     */
    @Test
    @DisplayName("'to' voi nam mo rong (LocalDate.MAX) -> 400 co thong diep, khong phai 500")
    void toOutOfRange_returns400() {
        ApiException error = catchThrowableOfType(ApiException.class,
                () -> service.myPaymentHistory(userId.toString(), null, LocalDate.MAX, null, null));

        assertThat(error.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(error.getMessage()).contains("to");
        verify(payments, never()).apartmentHistory(anyString(), any(), any(), any(Pageable.class));
    }

    @Test
    @DisplayName("'from' voi nam mo rong (LocalDate.MIN) -> 400, khong ban mot Instant vo nghia xuong DB")
    void fromOutOfRange_returns400() {
        ApiException error = catchThrowableOfType(ApiException.class,
                () -> service.myPaymentHistory(userId.toString(), LocalDate.MIN, null, null, null));

        assertThat(error.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(error.getMessage()).contains("from");
        verify(payments, never()).apartmentHistory(anyString(), any(), any(), any(Pageable.class));
    }

    @Test
    @DisplayName("chi tiet giao dich cua CAN KHAC -> 404 trung khit voi giao dich khong ton tai")
    void otherApartmentTransactionDetail_returns404() {
        UUID unknownId = UUID.randomUUID();
        // Truy van da mang dieu kien can ho: 'cua can khac' va 'khong ton tai' deu ra rong.
        when(payments.findByIdAndApartmentCode(unknownId, "A1-101")).thenReturn(Optional.empty());

        ApiException error = catchThrowableOfType(ApiException.class,
                () -> service.myTransactionDetail(userId.toString(), unknownId));

        assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(error.getMessage()).isEqualTo("khong tim thay giao dich");
    }

    @Test
    @DisplayName("chi tiet giao dich cua chinh minh -> tra day du thong tin doi soat")
    void myTransactionDetail_returnsFullInfo() {
        Payment p = new Payment(myInvoice.getId(), 500_000, "MOMO", "SUCCEEDED", "ORD-1");
        when(payments.findByIdAndApartmentCode(p.getId(), "A1-101")).thenReturn(Optional.of(p));
        when(invoices.findAllById(any())).thenReturn(List.of(myInvoice));

        var res = service.myTransactionDetail(userId.toString(), p.getId());

        assertThat(res.id()).isEqualTo(p.getId());
        assertThat(res.invoiceCode()).isEqualTo("INV-2026-0001");
        assertThat(res.amount()).isEqualTo(500_000);
        assertThat(res.status()).isEqualTo("SUCCEEDED");
    }

    // --- loi 4: confirm khong duoc 403 voi cu dan ---

    @Test
    @DisplayName("confirm: cu dan xac nhan giao dich cua chinh minh -> khong con 403")
    void residentCanConfirm() {
        Payment p = new Payment(myInvoice.getId(), 500_000, "MOMO", "PENDING", "ORD-1");
        when(payments.apartmentCodeByOrderId("ORD-1")).thenReturn(Optional.of("A1-101"));
        when(payments.existsByOurOrderId("ORD-1")).thenReturn(true);
        when(payments.findByOurOrderIdForUpdate("ORD-1")).thenReturn(Optional.of(p));
        when(invoices.findByIdForUpdate(myInvoice.getId())).thenReturn(Optional.of(myInvoice));
        when(payments.findByInvoiceIdAndStatus(myInvoice.getId(), "SUCCEEDED")).thenReturn(List.of(p));
        when(momo.queryStatus("ORD-1"))
                .thenReturn(new PaymentGateway.MoMoResult(true, 0, "TXN-1", 500_000, "{}"));

        var res = service.confirmForResident("RESIDENT", userId.toString(), "ORD-1");

        assertThat(res.status()).isEqualTo("SUCCEEDED");
    }

    @Test
    @DisplayName("confirm: cu dan xac nhan giao dich cua CAN KHAC -> 404, khong hoi MoMo")
    void residentConfirmUnknownTransaction_returns404() {
        when(payments.apartmentCodeByOrderId("ORD-la")).thenReturn(Optional.of("B2-202"));

        ApiException error = catchThrowableOfType(ApiException.class,
                () -> service.confirmForResident("RESIDENT", userId.toString(), "ORD-la"));

        assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(error.getMessage())
                .as("phai trung khit voi 404 cua confirm() de khong do duoc su ton tai cua don")
                .isEqualTo("khong tim thay giao dich")
                .doesNotContain("B2-202");
        verify(momo, never()).queryStatus(anyString());
        verify(payments, never()).findByOurOrderIdForUpdate(anyString());
    }

    @Test
    @DisplayName("confirm: orderId khong ton tai -> 404 y het truong hop can khac")
    void confirmNonexistentOrder_returns404() {
        when(payments.apartmentCodeByOrderId("ORD-ma")).thenReturn(Optional.empty());

        ApiException error = catchThrowableOfType(ApiException.class,
                () -> service.confirmForResident("RESIDENT", userId.toString(), "ORD-ma"));

        assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(error.getMessage()).isEqualTo("khong tim thay giao dich");
    }

    @Test
    @DisplayName("confirm: ADMIN xac nhan bat ky giao dich nao, khong can ho so cu dan")
    void adminCanConfirmAnyTransaction() {
        Payment p = new Payment(myInvoice.getId(), 500_000, "MOMO", "PENDING", "ORD-1");
        when(payments.existsByOurOrderId("ORD-1")).thenReturn(true);
        when(payments.findByOurOrderIdForUpdate("ORD-1")).thenReturn(Optional.of(p));
        when(invoices.findByIdForUpdate(myInvoice.getId())).thenReturn(Optional.of(myInvoice));
        when(payments.findByInvoiceIdAndStatus(myInvoice.getId(), "SUCCEEDED")).thenReturn(List.of(p));
        when(momo.queryStatus("ORD-1"))
                .thenReturn(new PaymentGateway.MoMoResult(true, 0, "TXN-1", 500_000, "{}"));

        var res = service.confirmForResident("ADMIN", "khong-phai-uuid", "ORD-1");

        assertThat(res.status()).isEqualTo("SUCCEEDED");
        verify(payments, never()).apartmentCodeByOrderId(anyString());
    }

    @Test
    @DisplayName("confirm: tai khoan RESIDENT chua co ho so cu dan -> 403, khong cham giao dich")
    void residentWithoutProfile_returns403() {
        UUID unknownId = UUID.randomUUID();
        when(residents.findById(unknownId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.confirmForResident("RESIDENT", unknownId.toString(), "ORD-1"))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
        verify(payments, never()).findByOurOrderIdForUpdate(anyString());
    }
}
