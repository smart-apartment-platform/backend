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
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.entity.IdempotencyKey;
import vn.edu.srp.billing.repository.IdempotencyKeyRepository;
import vn.edu.srp.billing.service.IdempotencyService;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.entity.Payment;
import vn.edu.srp.billing.controller.PaymentController;
import vn.edu.srp.billing.service.PaymentIpnLogWriter;
import vn.edu.srp.billing.repository.PaymentRepository;
import vn.edu.srp.billing.service.PaymentService;

/**
 * Loi 3 cua spec 1.3: ke toan bam "ghi nhan da thu" hai lan (double-click, hoac retry mang cua
 * trinh duyet) truoc day tao HAI payment SUCCEEDED tren cung mot hoa don — thu thua tien that.
 *
 * <p>Test o muc CONTROLLER vi do la noi Idempotency-Key duoc doc, VA vi cho boc idempotency
 * BAT BUOC phai nam ngoai PaymentService: {@code idem.run(..., () -> recordManual(...))} viet
 * ben trong PaymentService la mot loi goi self-invocation, khong di qua AOP proxy, nen
 * {@code @Transactional} cua recordManual im lang bien mat.
 */
class RecordManualIdempotentTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    PaymentIpnLogWriter ipnLogWriter = mock(PaymentIpnLogWriter.class);
    IdempotencyKeyRepository idemRepo = mock(IdempotencyKeyRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);

    ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule());
    IdempotencyService idem = new IdempotencyService(idemRepo, json);
    PaymentService service = new PaymentService(invoices, payments, outbox, null, json, ipnLogWriter);
    PaymentController controller = new PaymentController(service, idem);

    Invoice inv;
    List<Payment> saved = new ArrayList<>();

    /** Ban ghi khoa in-memory, mo phong dung ngu nghia claim-first cua Postgres. */
    Map<String, IdempotencyKey> store = new HashMap<>();

    @BeforeEach
    void setUp() {
        inv = new Invoice("INV-2026-0001", "A1-101", "2026-09", "UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(15), 500_000, null);
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));
        when(payments.findPendingMoMoForUpdate(inv.getId())).thenReturn(Optional.empty());
        when(payments.save(any(Payment.class))).thenAnswer(a -> {
            Payment p = a.getArgument(0);
            saved.add(p);
            return p;
        });
        when(payments.findByInvoiceIdAndStatus(eq(inv.getId()), eq("SUCCEEDED")))
                .thenAnswer(a -> saved.stream().filter(p -> "SUCCEEDED".equals(p.getStatus())).toList());

        when(idemRepo.acquireLock(anyString(), anyString(), anyString())).thenAnswer(a -> {
            String key = a.getArgument(0);
            if (store.containsKey(key)) return 0;
            store.put(key, new IdempotencyKey(key, a.getArgument(1), a.getArgument(2), 0, null));
            return 1;
        });
        when(idemRepo.recordResult(anyString(), anyString(), anyInt())).thenAnswer(a -> {
            String key = a.getArgument(0);
            IdempotencyKey existing = store.get(key);
            store.put(key, new IdempotencyKey(key, existing.getEndpoint(), existing.getRequestHash(),
                    a.getArgument(2), a.getArgument(1)));
            return 1;
        });
        when(idemRepo.findById(anyString())).thenAnswer(a -> Optional.ofNullable(store.get(a.getArgument(0))));
    }

    @Test
    @DisplayName("bam 'ghi nhan da thu' hai lan cung Idempotency-Key -> CHI mot payment SUCCEEDED")
    void doubleClick_createsOnlyOnePayment() {
        var req = new RecordPaymentRequest(500_000);

        PaymentResponse attempt1 = controller.record("ADMIN", "IDEM-1", inv.getId(), req);
        PaymentResponse attempt2 = controller.record("ADMIN", "IDEM-1", inv.getId(), req);

        assertThat(saved).as("hai lan bam chi duoc tao DUNG mot khoan thu").hasSize(1);
        assertThat(attempt2.id()).isEqualTo(attempt1.id());
        assertThat(attempt2.status()).isEqualTo("SUCCEEDED");
        assertThat(attempt2.amount()).isEqualTo(500_000);
        assertThat(attempt2.paidAt()).isEqualTo(attempt1.paidAt());
    }

    @Test
    @DisplayName("ma trang thai luu lai phai la 201 cua endpoint nay, khong phai 200 dong cung")
    void recordsStatusCode201() {
        controller.record("ADMIN", "IDEM-1", inv.getId(), new RecordPaymentRequest(500_000));

        verify(idemRepo).recordResult(eq("IDEM-1"), anyString(), eq(HttpStatus.CREATED.value()));
    }

    @Test
    @DisplayName("thieu Idempotency-Key -> 400, khong ghi nhan khoan thu nao")
    void missingKey_returns400() {
        assertThatThrownBy(() -> controller.record("ADMIN", null, inv.getId(),
                new RecordPaymentRequest(500_000)))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

        assertThat(saved).isEmpty();
    }

    @Test
    @DisplayName("chan quyen chay TRUOC idempotency: RESIDENT khong the chiem khoa")
    void residentBlockedBeforeAcquiringLock() {
        assertThatThrownBy(() -> controller.record("RESIDENT", "IDEM-1", inv.getId(),
                new RecordPaymentRequest(500_000)))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        verify(idemRepo, never()).acquireLock(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("cung khoa nhung SO TIEN khac -> 422, khong ghi nhan lan hai")
    void sameKeyDifferentAmount_returns422() {
        controller.record("ADMIN", "IDEM-1", inv.getId(), new RecordPaymentRequest(500_000));

        assertThatThrownBy(() -> controller.record("ADMIN", "IDEM-1", inv.getId(),
                new RecordPaymentRequest(200_000)))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus())
                        .isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY));

        assertThat(saved).hasSize(1);
    }
}
