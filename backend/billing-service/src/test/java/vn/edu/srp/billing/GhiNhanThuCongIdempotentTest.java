package vn.edu.srp.billing;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.*;
import org.springframework.http.HttpStatus;
import vn.edu.srp.billing.dto.PaymentResponse;
import vn.edu.srp.billing.dto.RecordPaymentRequest;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Loi 3 cua spec 1.3: ke toan bam "ghi nhan da thu" hai lan (double-click, hoac retry mang cua
 * trinh duyet) truoc day tao HAI payment SUCCEEDED tren cung mot hoa don — thu thua tien that.
 *
 * <p>Test o muc CONTROLLER vi do la noi Idempotency-Key duoc doc, VA vi cho boc idempotency
 * BAT BUOC phai nam ngoai PaymentService: {@code idem.chay(..., () -> recordManual(...))} viet
 * ben trong PaymentService la mot loi goi self-invocation, khong di qua AOP proxy, nen
 * {@code @Transactional} cua recordManual im lang bien mat.
 */
class GhiNhanThuCongIdempotentTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    PaymentIpnLogWriter nhatKy = mock(PaymentIpnLogWriter.class);
    IdempotencyKeyRepository idemRepo = mock(IdempotencyKeyRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);

    ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule());
    IdempotencyService idem = new IdempotencyService(idemRepo, json);
    PaymentService service = new PaymentService(invoices, payments, outbox, null, json, nhatKy);
    PaymentController controller = new PaymentController(service, idem);

    Invoice inv;
    List<Payment> daLuu = new ArrayList<>();

    /** Ban ghi khoa in-memory, mo phong dung ngu nghia claim-first cua Postgres. */
    Map<String, IdempotencyKey> kho = new HashMap<>();

    @BeforeEach
    void setUp() {
        inv = new Invoice("INV-2026-0001", "A1-101", "2026-09", "UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(15), 500_000, null);
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));
        when(payments.findPendingMoMoForUpdate(inv.getId())).thenReturn(Optional.empty());
        when(payments.save(any(Payment.class))).thenAnswer(a -> {
            Payment p = a.getArgument(0);
            daLuu.add(p);
            return p;
        });
        when(payments.findByInvoiceIdAndStatus(eq(inv.getId()), eq("SUCCEEDED")))
                .thenAnswer(a -> daLuu.stream().filter(p -> "SUCCEEDED".equals(p.getStatus())).toList());

        when(idemRepo.chiemKhoa(anyString(), anyString(), anyString())).thenAnswer(a -> {
            String key = a.getArgument(0);
            if (kho.containsKey(key)) return 0;
            kho.put(key, new IdempotencyKey(key, a.getArgument(1), a.getArgument(2), 0, null));
            return 1;
        });
        when(idemRepo.ghiKetQua(anyString(), anyString(), anyInt())).thenAnswer(a -> {
            String key = a.getArgument(0);
            IdempotencyKey cu = kho.get(key);
            kho.put(key, new IdempotencyKey(key, cu.getEndpoint(), cu.getRequestHash(),
                    a.getArgument(2), a.getArgument(1)));
            return 1;
        });
        when(idemRepo.findById(anyString())).thenAnswer(a -> Optional.ofNullable(kho.get(a.getArgument(0))));
    }

    @Test
    @DisplayName("bam 'ghi nhan da thu' hai lan cung Idempotency-Key -> CHI mot payment SUCCEEDED")
    void bam_hai_lan_chi_mot_payment() {
        var req = new RecordPaymentRequest(500_000);

        PaymentResponse lan1 = controller.record("ADMIN", "IDEM-1", inv.getId(), req);
        PaymentResponse lan2 = controller.record("ADMIN", "IDEM-1", inv.getId(), req);

        assertThat(daLuu).as("hai lan bam chi duoc tao DUNG mot khoan thu").hasSize(1);
        assertThat(lan2.id()).isEqualTo(lan1.id());
        assertThat(lan2.status()).isEqualTo("SUCCEEDED");
        assertThat(lan2.amount()).isEqualTo(500_000);
        assertThat(lan2.paidAt()).isEqualTo(lan1.paidAt());
    }

    @Test
    @DisplayName("ma trang thai luu lai phai la 201 cua endpoint nay, khong phai 200 dong cung")
    void ghi_dung_ma_trang_thai_201() {
        controller.record("ADMIN", "IDEM-1", inv.getId(), new RecordPaymentRequest(500_000));

        verify(idemRepo).ghiKetQua(eq("IDEM-1"), anyString(), eq(HttpStatus.CREATED.value()));
    }

    @Test
    @DisplayName("thieu Idempotency-Key -> 400, khong ghi nhan khoan thu nao")
    void thieu_khoa_thi_400() {
        assertThatThrownBy(() -> controller.record("ADMIN", null, inv.getId(),
                new RecordPaymentRequest(500_000)))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

        assertThat(daLuu).isEmpty();
    }

    @Test
    @DisplayName("chan quyen chay TRUOC idempotency: RESIDENT khong the chiem khoa")
    void resident_bi_chan_truoc_khi_chiem_khoa() {
        assertThatThrownBy(() -> controller.record("RESIDENT", "IDEM-1", inv.getId(),
                new RecordPaymentRequest(500_000)))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        verify(idemRepo, never()).chiemKhoa(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("cung khoa nhung SO TIEN khac -> 422, khong ghi nhan lan hai")
    void cung_khoa_khac_so_tien_thi_422() {
        controller.record("ADMIN", "IDEM-1", inv.getId(), new RecordPaymentRequest(500_000));

        assertThatThrownBy(() -> controller.record("ADMIN", "IDEM-1", inv.getId(),
                new RecordPaymentRequest(200_000)))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus())
                        .isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY));

        assertThat(daLuu).hasSize(1);
    }
}
