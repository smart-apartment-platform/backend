package vn.edu.srp.billing;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import vn.edu.srp.billing.payment.PaymentGateway;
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

/**
 * Cay 3.2 / 3.3 va loi 4: cu dan tra hoa don CUA CHINH MINH, xem lich su giao dich cua chinh
 * can ho minh, va xac nhan duoc ket qua thanh toan khi MoMo da ve /billing/return.
 *
 * <p>Tinh chat duoc bao ve o day la CACH LY DU LIEU: cu dan A khong duoc thay bat ky thu gi cua
 * can B, KE CA khi biet dung UUID/orderId. Moi truong hop "cua can khac" phai tra 404 voi thong
 * diep TRUNG KHIT voi 404 that, neu khong client do duoc su ton tai cua ban ghi.
 */
class CuDanThanhToanTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    PaymentIpnLogWriter nhatKy = mock(PaymentIpnLogWriter.class);
    ResidentReadRepository residents = mock(ResidentReadRepository.class);
    IdempotencyKeyRepository idemRepo = mock(IdempotencyKeyRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);
    PaymentGateway momo = mock(PaymentGateway.class);

    ObjectMapper json = new ObjectMapper();
    CuDanService cuDan = new CuDanService(residents);
    IdempotencyService idem = new IdempotencyService(idemRepo, json);
    PaymentService paymentService =
            new PaymentService(invoices, payments, outbox, momo, json, nhatKy);
    MoMoCheckoutService checkout = new MoMoCheckoutService(paymentService, momo);
    CuDanPaymentService service =
            new CuDanPaymentService(cuDan, idem, checkout, payments, invoices);

    UUID userId = UUID.randomUUID();
    Invoice cuaToi;

    @BeforeEach
    void setUp() {
        when(residents.findById(userId)).thenReturn(Optional.of(
                new ResidentRead(userId, UUID.randomUUID(), "A1-101", "Nguyen Van A", "ACTIVE")));
        // claim-first: mac dinh chiem duoc khoa (khong co ai giu truoc).
        when(idemRepo.chiemKhoa(anyString(), anyString(), anyString())).thenReturn(1);
        cuaToi = new Invoice("INV-2026-0001", "A1-101", "2026-09", "UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(15), 500_000, null);
        when(invoices.findById(cuaToi.getId())).thenReturn(Optional.of(cuaToi));
        when(invoices.findByIdForUpdate(cuaToi.getId())).thenReturn(Optional.of(cuaToi));
        when(payments.findPendingMoMo(any())).thenReturn(Optional.empty());
        // Nhip 3 cua startMoMo doc LAI ban ghi theo id (transaction moi), nen mock phai mo phong
        // duoc hanh vi luu-roi-tim-lai chu khong chi tra ve doi tuong da truyen vao.
        Map<UUID, Payment> daLuu = new HashMap<>();
        when(payments.save(any(Payment.class))).thenAnswer(a -> {
            Payment p = a.getArgument(0);
            daLuu.put(p.getId(), p);
            return p;
        });
        when(payments.findById(any())).thenAnswer(a -> Optional.ofNullable(daLuu.get(a.getArgument(0))));
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenReturn(new PaymentGateway.CreateResult("https://momo.vn/pay/abc", "{}"));
    }

    // --- cay 3.2: tra tien hoa don cua chinh minh ---

    @Test
    @DisplayName("cu dan tra hoa don cua CAN KHAC -> 404, khong cham toi MoMo va khong chiem khoa")
    void tra_hoa_don_can_khac_thi_404() {
        Invoice cuaNguoiKhac = new Invoice("INV-2026-0002", "B2-202", "2026-09", "UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(15), 500_000, null);
        when(invoices.findById(cuaNguoiKhac.getId())).thenReturn(Optional.of(cuaNguoiKhac));

        ApiException loi = catchThrowableOfType(ApiException.class,
                () -> service.traTienCuaToi(userId.toString(), cuaNguoiKhac.getId(), "k1"));

        assertThat(loi.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(loi.getMessage())
                .as("404 cua 'can khac' phai TRUNG KHIT 404 that, khong lo du lieu cua B")
                .isEqualTo("khong tim thay hoa don")
                .doesNotContain("B2-202");
        verify(momo, never()).createPayment(anyString(), anyLong(), anyString());
        verify(idemRepo, never()).chiemKhoa(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("hoa don khong ton tai -> 404 y het truong hop can khac")
    void hoa_don_khong_ton_tai_thi_404_giong_het() {
        UUID la = UUID.randomUUID();
        when(invoices.findById(la)).thenReturn(Optional.empty());

        ApiException loi = catchThrowableOfType(ApiException.class,
                () -> service.traTienCuaToi(userId.toString(), la, "k1"));

        assertThat(loi.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(loi.getMessage()).isEqualTo("khong tim thay hoa don");
    }

    @Test
    @DisplayName("thieu Idempotency-Key -> 400, khong goi MoMo")
    void thieu_idempotency_key_thi_400() {
        assertThatThrownBy(() -> service.traTienCuaToi(userId.toString(), cuaToi.getId(), null))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

        verify(momo, never()).createPayment(anyString(), anyLong(), anyString());
    }

    @Test
    @DisplayName("tra hoa don cua minh -> di qua idempotency roi tao don MoMo, tra payUrl")
    void tra_hoa_don_cua_minh() {
        var res = service.traTienCuaToi(userId.toString(), cuaToi.getId(), "k1");

        assertThat(res.payUrl()).isEqualTo("https://momo.vn/pay/abc");
        verify(idemRepo).chiemKhoa(eq("k1"), anyString(), anyString());
        verify(idemRepo).ghiKetQua(eq("k1"), anyString(), eq(200));
        verify(momo).createPayment(anyString(), anyLong(), anyString());
    }

    @Test
    @DisplayName("gui lai dung Idempotency-Key -> tra ket qua cu, KHONG tao don MoMo lan hai")
    void gui_lai_cung_khoa_khong_tao_don_lan_hai() {
        when(idemRepo.chiemKhoa(anyString(), anyString(), anyString())).thenReturn(0);
        when(idemRepo.findById("k1")).thenReturn(Optional.of(new IdempotencyKey("k1",
                "POST /invoices/toi/" + cuaToi.getId() + "/pay/momo",
                IdempotencyService.bam(cuaToi.getId().toString()), 200,
                "{\"payUrl\":\"https://momo.vn/pay/abc\"}")));

        var res = service.traTienCuaToi(userId.toString(), cuaToi.getId(), "k1");

        assertThat(res.payUrl()).isEqualTo("https://momo.vn/pay/abc");
        verify(momo, never()).createPayment(anyString(), anyLong(), anyString());
    }

    // --- cay 3.3: lich su giao dich ---

    @Test
    @DisplayName("lich su giao dich chi hoi DB theo dung can ho cua minh, kem ma hoa don")
    void lich_su_chi_cua_minh() {
        Payment p = new Payment(cuaToi.getId(), 500_000, "MOMO", "SUCCEEDED", "ORD-1");
        when(payments.lichSuCuaCanHo(eq("A1-101"), any(), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(p)));
        when(invoices.findAllById(any())).thenReturn(List.of(cuaToi));

        var trang = service.lichSuCuaToi(userId.toString(), null, null, null, null);

        assertThat(trang.items()).hasSize(1);
        assertThat(trang.items().get(0).invoiceCode()).isEqualTo("INV-2026-0001");
        assertThat(trang.items().get(0).orderId()).isEqualTo("ORD-1");
        verify(payments).lichSuCuaCanHo(eq("A1-101"), any(), any(), any(Pageable.class));
    }

    @Test
    @DisplayName("loc from/to duoc quy ve khoang thoi gian, 'to' tinh het ngay do")
    void loc_theo_khoang_ngay() {
        when(payments.lichSuCuaCanHo(anyString(), any(), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        service.lichSuCuaToi(userId.toString(), LocalDate.of(2026, 9, 1),
                LocalDate.of(2026, 9, 30), null, null);

        var tu = org.mockito.ArgumentCaptor.forClass(Instant.class);
        var den = org.mockito.ArgumentCaptor.forClass(Instant.class);
        verify(payments).lichSuCuaCanHo(eq("A1-101"), tu.capture(), den.capture(), any(Pageable.class));
        assertThat(tu.getValue()).isEqualTo(CuDanPaymentService.dauNgay(LocalDate.of(2026, 9, 1)));
        assertThat(den.getValue())
                .as("moc tren la MO, nen phai la dau ngay 1/10 thi 30/9 moi duoc tinh du")
                .isEqualTo(CuDanPaymentService.dauNgay(LocalDate.of(2026, 10, 1)));
    }

    /**
     * {@code DateTimeFormatter.ISO_DATE} nhan ca nam mo rong, nen {@code ?to=%2B999999999-12-31}
     * la mot URL hop le va cham toi duoc {@code to.plusDays(1)} — no nem DateTimeException va
     * endpoint tra 500 cho mot loi cua THAM SO. Tham so vo ly phai la 400.
     */
    @Test
    @DisplayName("'to' voi nam mo rong (LocalDate.MAX) -> 400 co thong diep, khong phai 500")
    void to_ngoai_bien_thi_400() {
        ApiException loi = catchThrowableOfType(ApiException.class,
                () -> service.lichSuCuaToi(userId.toString(), null, LocalDate.MAX, null, null));

        assertThat(loi.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(loi.getMessage()).contains("to");
        verify(payments, never()).lichSuCuaCanHo(anyString(), any(), any(), any(Pageable.class));
    }

    @Test
    @DisplayName("'from' voi nam mo rong (LocalDate.MIN) -> 400, khong ban mot Instant vo nghia xuong DB")
    void from_ngoai_bien_thi_400() {
        ApiException loi = catchThrowableOfType(ApiException.class,
                () -> service.lichSuCuaToi(userId.toString(), LocalDate.MIN, null, null, null));

        assertThat(loi.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(loi.getMessage()).contains("from");
        verify(payments, never()).lichSuCuaCanHo(anyString(), any(), any(), any(Pageable.class));
    }

    @Test
    @DisplayName("chi tiet giao dich cua CAN KHAC -> 404 trung khit voi giao dich khong ton tai")
    void chi_tiet_giao_dich_can_khac_thi_404() {
        UUID la = UUID.randomUUID();
        // Truy van da mang dieu kien can ho: 'cua can khac' va 'khong ton tai' deu ra rong.
        when(payments.timTheoIdVaCanHo(la, "A1-101")).thenReturn(Optional.empty());

        ApiException loi = catchThrowableOfType(ApiException.class,
                () -> service.chiTietCuaToi(userId.toString(), la));

        assertThat(loi.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(loi.getMessage()).isEqualTo("khong tim thay giao dich");
    }

    @Test
    @DisplayName("chi tiet giao dich cua chinh minh -> tra day du thong tin doi soat")
    void chi_tiet_giao_dich_cua_minh() {
        Payment p = new Payment(cuaToi.getId(), 500_000, "MOMO", "SUCCEEDED", "ORD-1");
        when(payments.timTheoIdVaCanHo(p.getId(), "A1-101")).thenReturn(Optional.of(p));
        when(invoices.findAllById(any())).thenReturn(List.of(cuaToi));

        var res = service.chiTietCuaToi(userId.toString(), p.getId());

        assertThat(res.id()).isEqualTo(p.getId());
        assertThat(res.invoiceCode()).isEqualTo("INV-2026-0001");
        assertThat(res.amount()).isEqualTo(500_000);
        assertThat(res.status()).isEqualTo("SUCCEEDED");
    }

    // --- loi 4: confirm khong duoc 403 voi cu dan ---

    @Test
    @DisplayName("confirm: cu dan xac nhan giao dich cua chinh minh -> khong con 403")
    void cu_dan_confirm_duoc() {
        Payment p = new Payment(cuaToi.getId(), 500_000, "MOMO", "PENDING", "ORD-1");
        when(payments.maCanHoTheoOrderId("ORD-1")).thenReturn(Optional.of("A1-101"));
        when(payments.existsByOurOrderId("ORD-1")).thenReturn(true);
        when(payments.findByOurOrderIdForUpdate("ORD-1")).thenReturn(Optional.of(p));
        when(invoices.findByIdForUpdate(cuaToi.getId())).thenReturn(Optional.of(cuaToi));
        when(payments.findByInvoiceIdAndStatus(cuaToi.getId(), "SUCCEEDED")).thenReturn(List.of(p));
        when(momo.queryStatus("ORD-1"))
                .thenReturn(new PaymentGateway.MoMoResult(true, 0, "TXN-1", 500_000, "{}"));

        var res = service.xacNhanChoCuDan("RESIDENT", userId.toString(), "ORD-1");

        assertThat(res.status()).isEqualTo("SUCCEEDED");
    }

    @Test
    @DisplayName("confirm: cu dan xac nhan giao dich cua CAN KHAC -> 404, khong hoi MoMo")
    void cu_dan_confirm_giao_dich_la_thi_404() {
        when(payments.maCanHoTheoOrderId("ORD-la")).thenReturn(Optional.of("B2-202"));

        ApiException loi = catchThrowableOfType(ApiException.class,
                () -> service.xacNhanChoCuDan("RESIDENT", userId.toString(), "ORD-la"));

        assertThat(loi.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(loi.getMessage())
                .as("phai trung khit voi 404 cua confirm() de khong do duoc su ton tai cua don")
                .isEqualTo("khong tim thay giao dich")
                .doesNotContain("B2-202");
        verify(momo, never()).queryStatus(anyString());
        verify(payments, never()).findByOurOrderIdForUpdate(anyString());
    }

    @Test
    @DisplayName("confirm: orderId khong ton tai -> 404 y het truong hop can khac")
    void cu_dan_confirm_order_khong_ton_tai() {
        when(payments.maCanHoTheoOrderId("ORD-ma")).thenReturn(Optional.empty());

        ApiException loi = catchThrowableOfType(ApiException.class,
                () -> service.xacNhanChoCuDan("RESIDENT", userId.toString(), "ORD-ma"));

        assertThat(loi.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(loi.getMessage()).isEqualTo("khong tim thay giao dich");
    }

    @Test
    @DisplayName("confirm: ADMIN xac nhan bat ky giao dich nao, khong can ho so cu dan")
    void admin_confirm_duoc_moi_giao_dich() {
        Payment p = new Payment(cuaToi.getId(), 500_000, "MOMO", "PENDING", "ORD-1");
        when(payments.existsByOurOrderId("ORD-1")).thenReturn(true);
        when(payments.findByOurOrderIdForUpdate("ORD-1")).thenReturn(Optional.of(p));
        when(invoices.findByIdForUpdate(cuaToi.getId())).thenReturn(Optional.of(cuaToi));
        when(payments.findByInvoiceIdAndStatus(cuaToi.getId(), "SUCCEEDED")).thenReturn(List.of(p));
        when(momo.queryStatus("ORD-1"))
                .thenReturn(new PaymentGateway.MoMoResult(true, 0, "TXN-1", 500_000, "{}"));

        var res = service.xacNhanChoCuDan("ADMIN", "khong-phai-uuid", "ORD-1");

        assertThat(res.status()).isEqualTo("SUCCEEDED");
        verify(payments, never()).maCanHoTheoOrderId(anyString());
    }

    @Test
    @DisplayName("confirm: tai khoan RESIDENT chua co ho so cu dan -> 403, khong cham giao dich")
    void resident_chua_co_ho_so_thi_403() {
        UUID la = UUID.randomUUID();
        when(residents.findById(la)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.xacNhanChoCuDan("RESIDENT", la.toString(), "ORD-1"))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
        verify(payments, never()).findByOurOrderIdForUpdate(anyString());
    }
}
