package vn.edu.srp.residence;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class IdentityEventListenerTest {

    ResidentService residentService = mock(ResidentService.class);
    IdentityEventDlqRepository dlq = mock(IdentityEventDlqRepository.class);
    IdentityEventListener listener =
            new IdentityEventListener(new ObjectMapper(), residentService, dlq);

    String suKien(String userId, String idCard, String gender, String apartmentCode) {
        return """
               {"eventType":"UserRegisteredEvent","userId":"%s","fullName":"Nguyen Van A",
                "idCard":%s,"apartmentCode":%s,"block":"A1","gender":%s,"email":"a@srp.local"}
               """.formatted(userId, trichDan(idCard), trichDan(apartmentCode), trichDan(gender));
    }

    static String trichDan(String v) { return v == null ? "null" : "\"" + v + "\""; }

    @Test
    @DisplayName("su kien du truong -> tao ho so cu dan kem userId")
    void su_kien_du_truong() {
        UUID userId = UUID.randomUUID();

        listener.handle(suKien(userId.toString(), "012345678901", "MALE", "A1-101"));

        verify(residentService).taoTuTaiKhoan(any(), eq(userId));
        verify(dlq, never()).save(any());
    }

    @Test
    @DisplayName("thieu CCCD -> khong tao ho so, ghi dead-letter thay vi vut im lang")
    void thieu_cccd_ghi_dlq() {
        listener.handle(suKien(UUID.randomUUID().toString(), null, "MALE", "A1-101"));

        verify(residentService, never()).taoTuTaiKhoan(any(), any());
        ArgumentCaptor<IdentityEventDlq> captor = ArgumentCaptor.forClass(IdentityEventDlq.class);
        verify(dlq).save(captor.capture());
        assertThat(captor.getValue().getLyDo()).contains("CCCD");
    }

    @Test
    @DisplayName("thieu ma can ho -> ghi dead-letter")
    void thieu_can_ho_ghi_dlq() {
        listener.handle(suKien(UUID.randomUUID().toString(), "012345678901", "MALE", null));

        verify(residentService, never()).taoTuTaiKhoan(any(), any());
        verify(dlq).save(any(IdentityEventDlq.class));
    }

    @Test
    @DisplayName("userId khong phai UUID -> ghi dead-letter, khong nem ra ngoai consumer")
    void userId_hong_ghi_dlq() {
        listener.handle(suKien("khong-phai-uuid", "012345678901", "MALE", "A1-101"));

        verify(residentService, never()).taoTuTaiKhoan(any(), any());
        verify(dlq).save(any(IdentityEventDlq.class));
    }

    @Test
    @DisplayName("dlq.save that bai -> handle() van khong nem ra ngoai va khong goi boQua hai lan")
    void dlq_save_that_bai_khong_nem_ra_ngoai() {
        when(dlq.save(any())).thenThrow(new RuntimeException("DB down"));

        assertThatCode(() ->
                listener.handle(suKien(UUID.randomUUID().toString(), null, "MALE", "A1-101"))
        ).doesNotThrowAnyException();

        verify(residentService, never()).taoTuTaiKhoan(any(), any());
        verify(dlq, times(1)).save(any());
    }
}
