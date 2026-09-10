package vn.edu.srp.billing;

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

class IdempotencyServiceTest {

    IdempotencyKeyRepository repo = mock(IdempotencyKeyRepository.class);
    IdempotencyService service = new IdempotencyService(repo, new ObjectMapper());

    @Test
    @DisplayName("chiem duoc khoa -> chay viec dung mot lan va ghi ket qua")
    void chiem_duoc_khoa_thi_chay() {
        when(repo.chiemKhoa(eq("k1"), anyString(), anyString())).thenReturn(1);
        AtomicInteger soLan = new AtomicInteger();

        Object r = service.chay("k1", "/pay/momo", "{\"a\":1}",
                () -> { soLan.incrementAndGet(); return new PayResponse("https://momo.vn/x"); });

        assertThat(soLan.get()).isEqualTo(1);
        assertThat(((PayResponse) r).payUrl()).isEqualTo("https://momo.vn/x");
        verify(repo).ghiKetQua(eq("k1"), anyString(), eq(200));
    }

    @Test
    @DisplayName("chiem TRUOT + body giong + da co ket qua -> tra ket qua cu, KHONG chay lai")
    void chiem_truot_thi_tra_ket_qua_cu() {
        when(repo.chiemKhoa(eq("k1"), anyString(), anyString())).thenReturn(0);
        when(repo.findById("k1")).thenReturn(Optional.of(new IdempotencyKey("k1", "/pay/momo",
                IdempotencyService.bam("{\"a\":1}"), 200, "{\"payUrl\":\"https://momo.vn/x\"}")));
        AtomicInteger soLan = new AtomicInteger();

        service.chay("k1", "/pay/momo", "{\"a\":1}",
                () -> { soLan.incrementAndGet(); return new PayResponse("khac"); });

        assertThat(soLan.get()).isZero();
    }

    @Test
    @DisplayName("chiem TRUOT nhung yeu cau truoc CHUA xong -> 409, khong chay song song")
    void chiem_truot_va_chua_xong_thi_409() {
        when(repo.chiemKhoa(eq("k1"), anyString(), anyString())).thenReturn(0);
        when(repo.findById("k1")).thenReturn(Optional.of(new IdempotencyKey("k1", "/pay/momo",
                IdempotencyService.bam("{\"a\":1}"), 0, null)));
        AtomicInteger soLan = new AtomicInteger();

        assertThatThrownBy(() -> service.chay("k1", "/pay/momo", "{\"a\":1}",
                () -> { soLan.incrementAndGet(); return null; }))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.CONFLICT));
        assertThat(soLan.get()).isZero();
    }

    @Test
    @DisplayName("chiem truot + body KHAC -> 422, client dung lai khoa cho yeu cau khac")
    void khoa_cu_body_khac_thi_422() {
        when(repo.chiemKhoa(eq("k1"), anyString(), anyString())).thenReturn(0);
        when(repo.findById("k1")).thenReturn(Optional.of(new IdempotencyKey("k1", "/pay/momo",
                IdempotencyService.bam("{\"a\":1}"), 200, "{}")));

        assertThatThrownBy(() -> service.chay("k1", "/pay/momo", "{\"a\":2}", () -> null))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus())
                        .isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY));
    }

    @Test
    @DisplayName("viec NEM LOI -> nha khoa de lan sau con thu lai duoc")
    void viec_nem_loi_thi_nha_khoa() {
        when(repo.chiemKhoa(eq("k1"), anyString(), anyString())).thenReturn(1);

        assertThatThrownBy(() -> service.chay("k1", "/pay/momo", "{\"a\":1}",
                () -> { throw new IllegalStateException("MoMo chet"); }))
                .isInstanceOf(IllegalStateException.class);

        verify(repo).nhaKhoa("k1");
        verify(repo, never()).ghiKetQua(anyString(), anyString(), anyInt());
    }

    @Test
    @DisplayName("khong gui Idempotency-Key -> 400, khong chay viec")
    void thieu_khoa_thi_400() {
        AtomicInteger soLan = new AtomicInteger();

        assertThatThrownBy(() -> service.chay(null, "/pay/momo", "{}",
                () -> { soLan.incrementAndGet(); return null; }))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThat(soLan.get()).isZero();
    }

    @Test
    @DisplayName("viec nem ERROR (khong phai Exception) -> VAN nha khoa, khong ket vinh vien o 409")
    void viec_nem_error_thi_van_nha_khoa() {
        when(repo.chiemKhoa(eq("k1"), anyString(), anyString())).thenReturn(1);

        // catch (Exception e) khong bat duoc Error: khoa da COMMIT o chiemKhoa se nam lai vinh vien
        // voi response_body NULL, va MOI lan thu lai sau do deu nhan 409 — endpoint chet han voi
        // khoa do. Phai la catch (Throwable).
        assertThatThrownBy(() -> service.chay("k1", "/pay/momo", "{\"a\":1}",
                () -> { throw new StackOverflowError("het stack"); }))
                .isInstanceOf(StackOverflowError.class);

        verify(repo).nhaKhoa("k1");
    }

    @Test
    @DisplayName("ma trang thai cua endpoint duoc ghi dung, khong dong cung 200")
    void ghi_dung_ma_trang_thai_cua_endpoint() {
        when(repo.chiemKhoa(eq("k1"), anyString(), anyString())).thenReturn(1);

        service.chay("k1", "POST /invoices/x/payments", "{}", HttpStatus.CREATED, PayResponse.class,
                () -> new PayResponse("https://momo.vn/x"));

        verify(repo).ghiKetQua(eq("k1"), anyString(), eq(201));
    }

    @Test
    @DisplayName("ket qua cu doc lai duoc ve dung kieu DTO, khong con la JsonNode tho")
    void ket_qua_cu_tra_ve_dung_kieu() {
        when(repo.chiemKhoa(eq("k1"), anyString(), anyString())).thenReturn(0);
        when(repo.findById("k1")).thenReturn(Optional.of(new IdempotencyKey("k1", "/pay/momo",
                IdempotencyService.bam("{}"), 200, "{\"payUrl\":\"https://momo.vn/x\"}")));

        PayResponse r = service.chay("k1", "/pay/momo", "{}", HttpStatus.OK, PayResponse.class,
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
    @DisplayName("viec DA CHAY XONG ma ghiKetQua nem -> KHONG nha khoa (nha la mo duong thu tien lan hai)")
    void ghi_ket_qua_nem_thi_khong_nha_khoa() {
        when(repo.chiemKhoa(eq("k1"), anyString(), anyString())).thenReturn(1);
        when(repo.ghiKetQua(eq("k1"), anyString(), anyInt()))
                .thenThrow(new DataAccessResourceFailureException("mat ket noi DB"));
        AtomicInteger soLan = new AtomicInteger();

        assertThatThrownBy(() -> service.chay("k1", "POST /invoices/x/payments", "{}",
                HttpStatus.CREATED, PayResponse.class,
                () -> { soLan.incrementAndGet(); return new PayResponse("https://momo.vn/x"); }))
                .isInstanceOf(DataAccessResourceFailureException.class);

        assertThat(soLan.get()).as("viec da chay va da commit").isEqualTo(1);
        verify(repo, never()).nhaKhoa(anyString());
    }

    /** Cung khoi try do, nhung diem hong la {@code writeValueAsString} chu khong phai DB. */
    @Test
    @DisplayName("viec DA CHAY XONG ma khong serialize duoc ket qua -> van KHONG nha khoa")
    void loi_serialize_ket_qua_thi_khong_nha_khoa() {
        when(repo.chiemKhoa(eq("k1"), anyString(), anyString())).thenReturn(1);
        AtomicInteger soLan = new AtomicInteger();

        assertThatThrownBy(() -> service.chay("k1", "POST /invoices/x/payments", "{}",
                HttpStatus.CREATED, Object.class,
                () -> { soLan.incrementAndGet(); return new Object(); }))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus())
                        .isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThat(soLan.get()).isEqualTo(1);
        verify(repo, never()).nhaKhoa(anyString());
    }
}
