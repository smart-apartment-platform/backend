package vn.edu.srp.residence.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.residence.client.IdentityClient;
import vn.edu.srp.residence.dto.TaoTaiKhoanRequest;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.event.ResidentEvent;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.repository.ResidentRepository;

class ResidentAccountServiceTest {

    ResidentRepository residents = mock(ResidentRepository.class);
    IdentityClient identity = mock(IdentityClient.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);
    ResidentAccountService service = new ResidentAccountService(residents, identity, outbox);

    UUID id = UUID.randomUUID();
    TaoTaiKhoanRequest req = new TaoTaiKhoanRequest(" khoa.nguyen ", "MatKhau123");

    Resident hoSo(String status) {
        return new Resident("Nguyen Minh Khoa", "A1", "A1-1210", "0336776548", "khoa@srp.local",
                "064205007504", "MALE", status, LocalDate.of(2026, 12, 1), null);
    }

    @Test
    @DisplayName("tao tai khoan o identity (ho ten/email tu ho so), gan userId, phat resident.updated")
    void ganUserIdVaPhatSuKien() {
        Resident r = hoSo("ACTIVE");
        UUID userId = UUID.randomUUID();
        when(residents.findByIdForUpdate(id)).thenReturn(Optional.of(r));
        when(residents.save(any())).thenAnswer(i -> i.getArgument(0));
        when(identity.taoTaiKhoanCuDan("khoa.nguyen", "MatKhau123", "Nguyen Minh Khoa", "khoa@srp.local"))
                .thenReturn(new IdentityClient.TaiKhoan(userId, "khoa.nguyen"));

        var kq = service.taoTaiKhoan(id, req);

        assertThat(kq.userId()).isEqualTo(userId);
        assertThat(r.getUserId()).isEqualTo(userId);
        org.mockito.ArgumentCaptor<ResidentEvent> ev = org.mockito.ArgumentCaptor.forClass(ResidentEvent.class);
        verify(outbox).record(ev.capture());
        assertThat(ev.getValue().eventType()).isEqualTo("resident.updated");
    }

    @Test
    @DisplayName("ho so da co tai khoan -> 409, khong goi identity")
    void daCoTaiKhoan() {
        Resident r = hoSo("ACTIVE");
        r.setUserId(UUID.randomUUID());
        when(residents.findByIdForUpdate(id)).thenReturn(Optional.of(r));

        assertThatThrownBy(() -> service.taoTaiKhoan(id, req))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.CONFLICT));
        verify(identity, never()).taoTaiKhoanCuDan(anyString(), anyString(), anyString(), any());
    }

    @Test
    @DisplayName("cu dan da chuyen di -> 409")
    void daChuyenDi() {
        when(residents.findByIdForUpdate(id)).thenReturn(Optional.of(hoSo("MOVED_OUT")));
        assertThatThrownBy(() -> service.taoTaiKhoan(id, req))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    @DisplayName("identity bao loi -> nem tiep, ho so khong bi gan, khong phat su kien")
    void identityLoi() {
        Resident r = hoSo("ACTIVE");
        when(residents.findByIdForUpdate(id)).thenReturn(Optional.of(r));
        when(identity.taoTaiKhoanCuDan(anyString(), anyString(), anyString(), any()))
                .thenThrow(new ApiException(HttpStatus.CONFLICT, "username da ton tai"));

        assertThatThrownBy(() -> service.taoTaiKhoan(id, req)).hasMessage("username da ton tai");
        assertThat(r.getUserId()).isNull();
        verify(outbox, never()).record(any());
    }

    @Test
    @DisplayName("khong co ho so -> 404")
    void khongCoHoSo() {
        when(residents.findByIdForUpdate(id)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.taoTaiKhoan(id, req))
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }
}
