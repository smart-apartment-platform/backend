package vn.edu.srp.agent.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.SocketTimeoutException;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.web.client.ResourceAccessException;

class LlmFallbackTest {

    AtomicLong now = new AtomicLong(1_000_000);
    LlmFallback f = new LlmFallback("chinh", List.of("phu1", "chinh", " ", "phu2"), now::get);

    @Test
    void thuTuBoTrungVaUuTienModelDau() {
        assertThat(f.chinh()).isEqualTo("chinh");
        assertThat(f.thuTu(null)).containsExactly("chinh", "phu1", "phu2");
        assertThat(f.thuTu("phu1")).containsExactly("phu1", "chinh", "phu2");
        assertThat(f.thuTu("phanloai")).containsExactly("phanloai", "chinh", "phu1", "phu2");
    }

    @Test
    void modelLoiBiNghiMotPhutRoiQuayLai() {
        f.loi("chinh");
        assertThat(f.thuTu(null)).containsExactly("phu1", "phu2");
        now.addAndGet(LlmFallback.NGHI_MS + 1);
        assertThat(f.thuTu(null)).containsExactly("chinh", "phu1", "phu2");
    }

    @Test
    void caChuoiDangNghiThiVanThuHet() {
        f.loi("chinh"); f.loi("phu1"); f.loi("phu2");
        assertThat(f.thuTu(null)).containsExactly("chinh", "phu1", "phu2");
        f.thanhCong("phu1");
        assertThat(f.thuTu(null)).containsExactly("phu1");
    }

    @Test
    void chiDoiModelKhiLoiPhiaNhaCungCap() {
        assertThat(LlmFallback.nenDoiModel(new NonTransientAiException("HTTP 429 - RESOURCE_EXHAUSTED"))).isTrue();
        assertThat(LlmFallback.nenDoiModel(new NonTransientAiException("HTTP 404 - model not found"))).isTrue();
        assertThat(LlmFallback.nenDoiModel(new TransientAiException("HTTP 503 - overloaded"))).isTrue();
        assertThat(LlmFallback.nenDoiModel(new RuntimeException("boc", new ResourceAccessException("x", new SocketTimeoutException())))).isTrue();
        assertThat(LlmFallback.nenDoiModel(new NonTransientAiException("HTTP 400 - invalid schema"))).isFalse();
        assertThat(LlmFallback.nenDoiModel(new NonTransientAiException("HTTP 401 - bad key"))).isFalse();
        assertThat(LlmFallback.nenDoiModel(new IllegalStateException("bug"))).isFalse();
    }
}
