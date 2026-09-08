package vn.edu.srp.billing;

import org.junit.jupiter.api.*;
import org.springframework.http.HttpStatus;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class CuDanServiceTest {

    ResidentReadRepository repo = mock(ResidentReadRepository.class);
    CuDanService service = new CuDanService(repo);

    @Test
    @DisplayName("co ban ghi -> tra ma can ho")
    void co_ban_ghi() {
        UUID userId = UUID.randomUUID();
        when(repo.findById(userId)).thenReturn(Optional.of(
                new ResidentRead(userId, UUID.randomUUID(), "A1-101", "Nguyen Van A", "ACTIVE")));

        assertThat(service.canHoCuaToi(userId.toString())).isEqualTo("A1-101");
    }

    @Test
    @DisplayName("chua co ho so cu dan -> 403 kem thong bao ro rang")
    void chua_co_ho_so() {
        when(repo.findById(any(UUID.class))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.canHoCuaToi(UUID.randomUUID().toString()))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    @DisplayName("header X-User-Id rong -> 403, khong ne UUID parse loi")
    void header_rong() {
        assertThatThrownBy(() -> service.canHoCuaToi(null))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    @DisplayName("header X-User-Id khong phai UUID hop le -> 403, khong ne UUID parse loi")
    void header_khong_phai_uuid() {
        assertThatThrownBy(() -> service.canHoCuaToi("abc"))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }
}
