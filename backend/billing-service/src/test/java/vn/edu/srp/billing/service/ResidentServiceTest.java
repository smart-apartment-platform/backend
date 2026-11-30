package vn.edu.srp.billing.service;

import org.junit.jupiter.api.*;
import org.springframework.http.HttpStatus;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.event.ResidentEventListener;
import vn.edu.srp.billing.entity.ResidentRead;
import vn.edu.srp.billing.repository.ResidentReadRepository;

class ResidentServiceTest {

    ResidentReadRepository repo = mock(ResidentReadRepository.class);
    ResidentService service = new ResidentService(repo);

    @Test
    @DisplayName("co ban ghi -> tra ma can ho")
    void hasRecord_returnsApartmentCode() {
        UUID userId = UUID.randomUUID();
        when(repo.findById(userId)).thenReturn(Optional.of(
                new ResidentRead(userId, UUID.randomUUID(), "A1-101", "Nguyen Van A", "ACTIVE")));

        assertThat(service.myApartment(userId.toString())).isEqualTo("A1-101");
    }

    @Test
    @DisplayName("chua co ho so cu dan -> 403 kem thong bao ro rang")
    void noProfile_returns403WithMessage() {
        when(repo.findById(any(UUID.class))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.myApartment(UUID.randomUUID().toString()))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    @DisplayName("header X-User-Id rong -> 403, khong ne UUID parse loi")
    void emptyHeader_returns403() {
        assertThatThrownBy(() -> service.myApartment(null))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    @DisplayName("header X-User-Id khong phai UUID hop le -> 403, khong ne UUID parse loi")
    void invalidUuidHeader_returns403() {
        assertThatThrownBy(() -> service.myApartment("abc"))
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
    void movedOut_returns403() {
        UUID userId = UUID.randomUUID();
        when(repo.findById(userId)).thenReturn(Optional.of(
                new ResidentRead(userId, UUID.randomUUID(), "A1-101", "Nguyen Van A", "MOVED_OUT")));

        assertThatThrownBy(() -> service.myApartment(userId.toString()))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    @DisplayName("thong diep cua 'da chuyen di' phai phan biet duoc voi 'chua co ho so'")
    void twoMessages_areDifferent() {
        UUID movedOutId = UUID.randomUUID();
        when(repo.findById(movedOutId)).thenReturn(Optional.of(
                new ResidentRead(movedOutId, UUID.randomUUID(), "A1-101", "Nguyen Van A", "MOVED_OUT")));
        UUID noProfileId = UUID.randomUUID();
        when(repo.findById(noProfileId)).thenReturn(Optional.empty());

        String movedOutMessage = captureError(movedOutId);
        String noProfileMessage = captureError(noProfileId);

        assertThat(movedOutMessage)
                .as("giao dien phai xu ly hai tinh huong nay khac nhau: mot cai la thieu thiet lap, "
                        + "cai kia la khong con quyen")
                .isNotEqualTo(noProfileMessage);
    }

    private String captureError(UUID userId) {
        try {
            service.myApartment(userId.toString());
            throw new AssertionError("phai nem ApiException");
        } catch (ApiException e) {
            return e.getMessage();
        }
    }
}
