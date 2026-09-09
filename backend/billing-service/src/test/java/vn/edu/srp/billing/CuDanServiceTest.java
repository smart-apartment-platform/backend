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

    /**
     * Su kien {@code resident.deactivated} chi doi status thanh MOVED_OUT, ban ghi VAN CON
     * ({@link ResidentEventListener}). Doc no ma khong xet trang thai la de nguoi o cu tiep tuc
     * thay hoa don cua can ho do — ke ca hoa don phat cho nguoi DANG o. Co che da dung xong tu
     * truoc, chi thieu doan noi vao day.
     */
    @Test
    @DisplayName("cu dan da chuyen di (MOVED_OUT) -> 403, khong doc duoc hoa don cua can ho cu")
    void da_chuyen_di() {
        UUID userId = UUID.randomUUID();
        when(repo.findById(userId)).thenReturn(Optional.of(
                new ResidentRead(userId, UUID.randomUUID(), "A1-101", "Nguyen Van A", "MOVED_OUT")));

        assertThatThrownBy(() -> service.canHoCuaToi(userId.toString()))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    @DisplayName("thong diep cua 'da chuyen di' phai phan biet duoc voi 'chua co ho so'")
    void hai_thong_diep_khac_nhau() {
        UUID daChuyenDi = UUID.randomUUID();
        when(repo.findById(daChuyenDi)).thenReturn(Optional.of(
                new ResidentRead(daChuyenDi, UUID.randomUUID(), "A1-101", "Nguyen Van A", "MOVED_OUT")));
        UUID chuaCo = UUID.randomUUID();
        when(repo.findById(chuaCo)).thenReturn(Optional.empty());

        String cuaNguoiChuyenDi = batLoi(daChuyenDi);
        String cuaNguoiChuaCoHoSo = batLoi(chuaCo);

        assertThat(cuaNguoiChuyenDi)
                .as("giao dien phai xu ly hai tinh huong nay khac nhau: mot cai la thieu thiet lap, "
                        + "cai kia la khong con quyen")
                .isNotEqualTo(cuaNguoiChuaCoHoSo);
    }

    private String batLoi(UUID userId) {
        try {
            service.canHoCuaToi(userId.toString());
            throw new AssertionError("phai nem ApiException");
        } catch (ApiException e) {
            return e.getMessage();
        }
    }
}
