package vn.edu.srp.billing;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import vn.edu.srp.billing.dto.RecordPaymentRequest;
import vn.edu.srp.billing.payment.PaymentGateway;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MoMoIdempotencyTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);
    PaymentIpnLogWriter nhatKy = mock(PaymentIpnLogWriter.class);
    PaymentGateway momo = mock(PaymentGateway.class);
    PaymentService service = new PaymentService(invoices, payments, outbox, momo, new ObjectMapper(), nhatKy);
    // startMoMo song o bean dieu phoi rieng (xem javadoc MoMoCheckoutService); ngoai container
    // no chi la mot object binh thuong boc lay PaymentService.
    MoMoCheckoutService checkout = new MoMoCheckoutService(service, momo);

    Invoice inv;

    @BeforeEach
    void setUp() {
        inv = new Invoice("INV-2026-0001", "A1-101", "2026-09", "UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(15), 500_000, null);
        when(invoices.findById(inv.getId())).thenReturn(Optional.of(inv));
        // recordManual doc hoa don bang truy van CO KHOA (thu tu payment -> hoa don, xem PaymentService).
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));
        // Gia lap ban ghi da luu de findById tim lai duoc: luuPayUrl() chay o mot transaction
        // MOI (nhip 3), doc lai theo id thay vi dung chung doi tuong Payment cua nhip 1 — day la
        // diem an toan CO Y (tranh de nhip 3 ghi de mat cap nhat cua mot IPN den xen giua nhip 2),
        // nen mock repository can mo phong lai duoc hanh vi luu-roi-tim-lai nay.
        java.util.Map<java.util.UUID, Payment> daLuu = new java.util.HashMap<>();
        when(payments.save(any(Payment.class))).thenAnswer(a -> {
            Payment p = a.getArgument(0);
            daLuu.put(p.getId(), p);
            return p;
        });
        when(payments.findById(any())).thenAnswer(a -> Optional.ofNullable(daLuu.get(a.getArgument(0))));
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenReturn(new PaymentGateway.CreateResult("https://momo.vn/pay/abc", "{}"));
    }

    @Test
    @DisplayName("F5: goi startMoMo lan hai tra lai payUrl cu, KHONG goi MoMo lan hai")
    void goi_lan_hai_tai_dung_don_cu() {
        when(payments.findPendingMoMo(inv.getId())).thenReturn(Optional.empty());
        var lan1 = checkout.startMoMo(inv.getId());

        Payment dangCho = new Payment(inv.getId(), 500_000, "MOMO", "PENDING", "ORD-cu");
        dangCho.setPayUrl("https://momo.vn/pay/abc");
        dangCho.setExpiresAt(Instant.now().plusSeconds(600));
        when(payments.findPendingMoMo(inv.getId())).thenReturn(Optional.of(dangCho));

        var lan2 = checkout.startMoMo(inv.getId());

        assertThat(lan2.payUrl()).isEqualTo(lan1.payUrl());
        verify(momo, times(1)).createPayment(anyString(), anyLong(), anyString());
    }

    @Test
    @DisplayName("don cu HET HAN -> hoi lai trang thai that o MoMo truoc khi tao don moi")
    void don_het_han_hoi_lai_truoc() {
        Payment hetHan = new Payment(inv.getId(), 500_000, "MOMO", "PENDING", "ORD-cu");
        hetHan.setPayUrl("https://momo.vn/pay/cu");
        hetHan.setExpiresAt(Instant.now().minusSeconds(60));
        when(payments.findPendingMoMo(inv.getId())).thenReturn(Optional.of(hetHan));
        when(momo.queryStatus("ORD-cu"))
                .thenReturn(new PaymentGateway.MoMoResult(true, 1006, null, 500_000, "{}"));

        checkout.startMoMo(inv.getId());

        verify(momo).queryStatus("ORD-cu");
        verify(momo).createPayment(anyString(), anyLong(), anyString());
    }

    @Test
    @DisplayName("don cu het han nhung khach DA TRA -> khong tao don moi, khong trong tien hai lan")
    void don_het_han_nhung_da_tra() {
        Payment hetHan = new Payment(inv.getId(), 500_000, "MOMO", "PENDING", "ORD-cu");
        hetHan.setExpiresAt(Instant.now().minusSeconds(60));
        when(payments.findPendingMoMo(inv.getId())).thenReturn(Optional.of(hetHan));
        when(payments.findByOurOrderIdForUpdate("ORD-cu")).thenReturn(Optional.of(hetHan));
        when(momo.queryStatus("ORD-cu"))
                .thenReturn(new PaymentGateway.MoMoResult(true, 0, "TXN-1", 500_000, "{}"));
        when(payments.findByInvoiceIdAndStatus(inv.getId(), "SUCCEEDED"))
                .thenReturn(java.util.List.of(hetHan));

        assertThatThrownByTraDu(() -> checkout.startMoMo(inv.getId()));

        verify(momo, never()).createPayment(anyString(), anyLong(), anyString());
    }

    static void assertThatThrownByTraDu(org.assertj.core.api.ThrowableAssert.ThrowingCallable c) {
        org.assertj.core.api.Assertions.assertThatThrownBy(c)
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus())
                        .isEqualTo(org.springframework.http.HttpStatus.CONFLICT));
    }

    /**
     * C1 — duong nhanh (don PENDING con han) tra payUrl ma KHONG load Invoice, nen no di vong
     * qua guard PAID/CANCELLED cua datChoDon. Kich ban mat tien that: ke toan thu tien mat ->
     * hoa don PAID nhung don MoMo van treo; cu dan F5 tab cu -> nhan lai payUrl con song -> tra
     * -> IPN chot SUCCEEDED -> chotHoaDonNeuDuTien thay da PAID nen khong phat event. Hoa don
     * thu hai lan, khong mot tieng canh bao.
     */
    @ParameterizedTest(name = "hoa don {0}")
    @ValueSource(strings = {"PAID", "CANCELLED"})
    @DisplayName("C1: don con han nhung hoa don khong con tra duoc -> 409, KHONG tra lai payUrl")
    void duong_nhanh_van_phai_guard_hoa_don(String trangThai) {
        Payment dangCho = new Payment(inv.getId(), 500_000, "MOMO", "PENDING", "ORD-cu");
        dangCho.setPayUrl("https://momo.vn/pay/abc");
        dangCho.setExpiresAt(Instant.now().plusSeconds(600));
        when(payments.findPendingMoMo(inv.getId())).thenReturn(Optional.of(dangCho));
        inv.setStatus(trangThai);

        assertThatThrownByTraDu(() -> checkout.startMoMo(inv.getId()));

        verify(momo, never()).createPayment(anyString(), anyLong(), anyString());
    }

    /**
     * C1 (nua thu hai) — thu tien mat khong duoc de lai mot payUrl MoMo con song. Neu de,
     * cu dan van tra duoc va hoa don bi thu hai lan. Vo hieu bang FAILED chu khong bang cach
     * khac vi bang payment co CHECK status IN (PENDING, SUCCEEDED, FAILED) — doi lai, settle()
     * co nhanh log.error cho "tien ve tren don khong con PENDING" (C2) de van con dau vet.
     */
    @Test
    @DisplayName("C1: recordManual phai vo hieu don MoMo dang cho cua chinh hoa don do")
    void recordManual_vo_hieu_don_momo_dang_cho() {
        Payment dangCho = new Payment(inv.getId(), 500_000, "MOMO", "PENDING", "ORD-cu");
        dangCho.setPayUrl("https://momo.vn/pay/abc");
        dangCho.setExpiresAt(Instant.now().plusSeconds(600));
        when(payments.findPendingMoMoForUpdate(inv.getId())).thenReturn(Optional.of(dangCho));

        service.recordManual(inv.getId(), new RecordPaymentRequest(500_000));

        assertThat(dangCho.getStatus()).isEqualTo("FAILED");
    }

    @Test
    @DisplayName("MoMo timeout khi tao don -> ban ghi payment VAN CON de IPN ve sau con khop")
    void momo_timeout_van_giu_payment() {
        when(payments.findPendingMoMo(inv.getId())).thenReturn(Optional.empty());
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenThrow(new RuntimeException("timeout"));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> checkout.startMoMo(inv.getId()))
                .isInstanceOf(ApiException.class);

        // Ban ghi PENDING da duoc luu TRUOC khi goi MoMo — day la diem chong mat tien.
        verify(payments).save(argThat(p -> "PENDING".equals(p.getStatus())
                && p.getOurOrderId() != null));
    }

    @Test
    @DisplayName("hoa don chuyen sang PROCESSING khi tao don MoMo")
    void tao_don_thi_hoa_don_processing() {
        when(payments.findPendingMoMo(inv.getId())).thenReturn(Optional.empty());

        checkout.startMoMo(inv.getId());

        assertThat(inv.getStatus()).isEqualTo("PROCESSING");
    }

    /**
     * C2 — bien an toan phai dat DUNG HUONG. MoMo dong don sau
     * {@link vn.edu.srp.billing.payment.MoMoGateway#HAN_DON_GUI_MOMO}; neu han cua ta NGAN hon thi
     * co mot cua so ta coi don da chet (danh FAILED, mo don moi) trong khi MoMo van nhan tien cho
     * don do — va IPN ve sau roi vao dung nhanh "payment khong con PENDING". Han cua ta phai DAI
     * hon de "het han theo ta" luon xay ra SAU "het han theo MoMo".
     *
     * <p>I3 (vong 2) — moc so sanh doc tu hang so chu KHONG viet cung con so o day: sua mot dau ma
     * quen dau kia thi test nay do, khong phai doi mot kich ban chay dung sai thoi diem.
     *
     * <p>Vong 3 — moc doi tu {@code PaymentService.TTL_MOMO} (mot GIA DINH ve MoMo, va la gia dinh
     * SAI: 15 phut la han URL lien ket vi trong tai lieu tokenization) sang gia tri ta CHU DONG
     * gui cho MoMo qua {@code orderExpireTime}. Bien an toan nay chi con dung mot chieu.
     */
    @Test
    @DisplayName("C2/I3: han don cua ta phai DAI HON han ta bao MoMo (MoMoGateway.HAN_DON_GUI_MOMO)")
    void han_don_phai_dai_hon_han_gui_momo() {
        when(payments.findPendingMoMo(inv.getId())).thenReturn(Optional.empty());
        Instant truocKhiGoi = Instant.now();

        checkout.startMoMo(inv.getId());

        var captor = org.mockito.ArgumentCaptor.forClass(Payment.class);
        verify(payments).save(captor.capture());
        assertThat(captor.getValue().getExpiresAt())
                .as("han cua ta phai vuot qua moc het han cua MoMo")
                .isAfter(truocKhiGoi.plus(vn.edu.srp.billing.payment.MoMoGateway.HAN_DON_GUI_MOMO));
        // Va quan he giua hai hang so, doc tuc thi khong qua mot loi goi nao — de ai rut HAN_DON
        // xuong deu do o day chu khong phai doi mot kich ban chay dung sai thoi diem.
        assertThat(PaymentService.HAN_DON)
                .isGreaterThan(vn.edu.srp.billing.payment.MoMoGateway.HAN_DON_GUI_MOMO);
    }
}
