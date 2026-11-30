package vn.edu.srp.billing.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import vn.edu.srp.billing.dto.PayResponse;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.entity.IdempotencyKey;
import vn.edu.srp.billing.repository.IdempotencyKeyRepository;

class IdempotencyServiceTest {

    IdempotencyKeyRepository repo = mock(IdempotencyKeyRepository.class);
    IdempotencyService service = new IdempotencyService(repo, new ObjectMapper());

    @Test
    @DisplayName("chiem duoc khoa -> chay viec dung mot lan va ghi ket qua")
    void acquiresLock_runsAction() {
        when(repo.acquireLock(eq("k1"), anyString(), anyString())).thenReturn(1);
        AtomicInteger callCount = new AtomicInteger();

        Object r = service.run("k1", "/pay/momo", "{\"a\":1}", HttpStatus.OK, Object.class,
                () -> { callCount.incrementAndGet(); return new PayResponse("https://momo.vn/x"); });

        assertThat(callCount.get()).isEqualTo(1);
        assertThat(((PayResponse) r).payUrl()).isEqualTo("https://momo.vn/x");
        verify(repo).recordResult(eq("k1"), anyString(), eq(200));
    }

    @Test
    @DisplayName("chiem TRUOT + body giong + da co ket qua -> tra ket qua cu, KHONG chay lai")
    void loseRace_returnsPreviousResult() {
        when(repo.acquireLock(eq("k1"), anyString(), anyString())).thenReturn(0);
        when(repo.findById("k1")).thenReturn(Optional.of(new IdempotencyKey("k1", "/pay/momo",
                IdempotencyService.sha256Hex("{\"a\":1}"), 200, "{\"payUrl\":\"https://momo.vn/x\"}")));
        AtomicInteger callCount = new AtomicInteger();

        service.run("k1", "/pay/momo", "{\"a\":1}", HttpStatus.OK, Object.class,
                () -> { callCount.incrementAndGet(); return new PayResponse("khac"); });

        assertThat(callCount.get()).isZero();
    }

    @Test
    @DisplayName("chiem TRUOT nhung yeu cau truoc CHUA xong -> 409, khong chay song song")
    void loseRaceNotFinished_returns409() {
        when(repo.acquireLock(eq("k1"), anyString(), anyString())).thenReturn(0);
        when(repo.findById("k1")).thenReturn(Optional.of(new IdempotencyKey("k1", "/pay/momo",
                IdempotencyService.sha256Hex("{\"a\":1}"), 0, null)));
        AtomicInteger callCount = new AtomicInteger();

        assertThatThrownBy(() -> service.run("k1", "/pay/momo", "{\"a\":1}", HttpStatus.OK, Object.class,
                () -> { callCount.incrementAndGet(); return null; }))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.CONFLICT));
        assertThat(callCount.get()).isZero();
    }

    @Test
    @DisplayName("chiem truot + body KHAC -> 422, client dung lai khoa cho yeu cau khac")
    void sameKeyDifferentBody_returns422() {
        when(repo.acquireLock(eq("k1"), anyString(), anyString())).thenReturn(0);
        when(repo.findById("k1")).thenReturn(Optional.of(new IdempotencyKey("k1", "/pay/momo",
                IdempotencyService.sha256Hex("{\"a\":1}"), 200, "{}")));

        assertThatThrownBy(() -> service.run("k1", "/pay/momo", "{\"a\":2}", HttpStatus.OK, Object.class, () -> null))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus())
                        .isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY));
    }

    @Test
    @DisplayName("viec NEM LOI -> nha khoa de lan sau con thu lai duoc")
    void actionThrows_releasesLock() {
        when(repo.acquireLock(eq("k1"), anyString(), anyString())).thenReturn(1);

        assertThatThrownBy(() -> service.run("k1", "/pay/momo", "{\"a\":1}", HttpStatus.OK, Object.class,
                () -> { throw new IllegalStateException("MoMo chet"); }))
                .isInstanceOf(IllegalStateException.class);

        verify(repo).releaseLock("k1");
        verify(repo, never()).recordResult(anyString(), anyString(), anyInt());
    }

    @Test
    @DisplayName("khong gui Idempotency-Key -> 400, khong chay viec")
    void missingKey_returns400() {
        AtomicInteger callCount = new AtomicInteger();

        assertThatThrownBy(() -> service.run(null, "/pay/momo", "{}", HttpStatus.OK, Object.class,
                () -> { callCount.incrementAndGet(); return null; }))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThat(callCount.get()).isZero();
    }

    @Test
    @DisplayName("viec nem ERROR (khong phai Exception) -> VAN nha khoa, khong ket vinh vien o 409")
    void actionThrowsError_stillReleasesLock() {
        when(repo.acquireLock(eq("k1"), anyString(), anyString())).thenReturn(1);

        // catch (Exception e) khong bat duoc Error: khoa da COMMIT o acquireLock se nam lai vinh vien
        // voi response_body NULL, va MOI lan thu lai sau do deu nhan 409 — endpoint chet han voi
        // khoa do. Phai la catch (Throwable).
        assertThatThrownBy(() -> service.run("k1", "/pay/momo", "{\"a\":1}", HttpStatus.OK, Object.class,
                () -> { throw new StackOverflowError("het stack"); }))
                .isInstanceOf(StackOverflowError.class);

        verify(repo).releaseLock("k1");
    }

    @Test
    @DisplayName("ma trang thai cua endpoint duoc ghi dung, khong dong cung 200")
    void recordsCorrectStatusCode() {
        when(repo.acquireLock(eq("k1"), anyString(), anyString())).thenReturn(1);

        service.run("k1", "POST /invoices/x/payments", "{}", HttpStatus.CREATED, PayResponse.class,
                () -> new PayResponse("https://momo.vn/x"));

        verify(repo).recordResult(eq("k1"), anyString(), eq(201));
    }

    @Test
    @DisplayName("ket qua cu doc lai duoc ve dung kieu DTO, khong con la JsonNode tho")
    void ket_qua_cu_tra_ve_dung_kieu() {
        when(repo.acquireLock(eq("k1"), anyString(), anyString())).thenReturn(0);
        when(repo.findById("k1")).thenReturn(Optional.of(new IdempotencyKey("k1", "/pay/momo",
                IdempotencyService.sha256Hex("{}"), 200, "{\"payUrl\":\"https://momo.vn/x\"}")));

        PayResponse r = service.run("k1", "/pay/momo", "{}", HttpStatus.OK, PayResponse.class,
                () -> new PayResponse("khong duoc chay"));

        assertThat(r.payUrl()).isEqualTo("https://momo.vn/x");
    }

    /**
     * Day la duong THU TIEN HAI LAN, khong phai mot chi tiet ky thuat: {@code viec} la
     * {@code recordManual} — mot bean KHAC, @Transactional, nen no da COMMIT xong moi tra ve.
     * Neu buoc ghi ket qua that bai ma ta nha khoa, ke toan thay 500, thu lai voi CUNG
     * Idempotency-Key, chiem duoc khoa moi va {@code recordManual} ghi KHOAN THU THU HAI tren
     * cung hoa don — dung cai ma lop idempotency sinh ra de chan.
     */
    @Test
    @DisplayName("viec DA CHAY XONG ma recordResult nem -> KHONG nha khoa (nha la mo duong thu tien lan hai)")
    void recordResultThrows_doesNotReleaseLock() {
        when(repo.acquireLock(eq("k1"), anyString(), anyString())).thenReturn(1);
        when(repo.recordResult(eq("k1"), anyString(), anyInt()))
                .thenThrow(new DataAccessResourceFailureException("mat ket noi DB"));
        AtomicInteger callCount = new AtomicInteger();

        assertThatThrownBy(() -> service.run("k1", "POST /invoices/x/payments", "{}",
                HttpStatus.CREATED, PayResponse.class,
                () -> { callCount.incrementAndGet(); return new PayResponse("https://momo.vn/x"); }))
                .isInstanceOf(DataAccessResourceFailureException.class);

        assertThat(callCount.get()).as("viec da chay va da commit").isEqualTo(1);
        verify(repo, never()).releaseLock(anyString());
    }

    /** Cung khoi try do, nhung diem hong la {@code writeValueAsString} chu khong phai DB. */
    @Test
    @DisplayName("viec DA CHAY XONG ma khong serialize duoc ket qua -> van KHONG nha khoa")
    void serializeError_doesNotReleaseLock() {
        when(repo.acquireLock(eq("k1"), anyString(), anyString())).thenReturn(1);
        AtomicInteger callCount = new AtomicInteger();

        assertThatThrownBy(() -> service.run("k1", "POST /invoices/x/payments", "{}",
                HttpStatus.CREATED, Object.class,
                () -> { callCount.incrementAndGet(); return new Object(); }))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus())
                        .isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThat(callCount.get()).isEqualTo(1);
        verify(repo, never()).releaseLock(anyString());
    }
}
