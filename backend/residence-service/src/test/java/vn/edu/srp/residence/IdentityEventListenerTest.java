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

    String event(String userId, String idCard, String gender, String apartmentCode) {
        return """
               {"eventType":"UserRegisteredEvent","userId":"%s","fullName":"Nguyen Van A",
                "idCard":%s,"apartmentCode":%s,"block":"A1","gender":%s,"email":"a@srp.local"}
               """.formatted(userId, quote(idCard), quote(apartmentCode), quote(gender));
    }

    static String quote(String v) { return v == null ? "null" : "\"" + v + "\""; }

    @Test
    @DisplayName("su kien du truong -> tao ho so cu dan kem userId")
    void event_has_all_fields() {
        UUID userId = UUID.randomUUID();

        listener.handle(event(userId.toString(), "012345678901", "MALE", "A1-101"));

        verify(residentService).createFromAccount(any(), eq(userId));
        verify(dlq, never()).save(any());
    }

    @Test
    @DisplayName("thieu CCCD -> khong tao ho so, ghi dead-letter thay vi vut im lang")
    void missing_idCard_writes_dlq() {
        listener.handle(event(UUID.randomUUID().toString(), null, "MALE", "A1-101"));

        verify(residentService, never()).createFromAccount(any(), any());
        ArgumentCaptor<IdentityEventDlq> captor = ArgumentCaptor.forClass(IdentityEventDlq.class);
        verify(dlq).save(captor.capture());
        assertThat(captor.getValue().getReason()).contains("CCCD");
    }

    @Test
    @DisplayName("thieu ma can ho -> ghi dead-letter")
    void missing_apartmentCode_writes_dlq() {
        listener.handle(event(UUID.randomUUID().toString(), "012345678901", "MALE", null));

        verify(residentService, never()).createFromAccount(any(), any());
        verify(dlq).save(any(IdentityEventDlq.class));
    }

    @Test
    @DisplayName("userId khong phai UUID -> ghi dead-letter, khong nem ra ngoai consumer")
    void invalid_userId_writes_dlq() {
        listener.handle(event("khong-phai-uuid", "012345678901", "MALE", "A1-101"));

        verify(residentService, never()).createFromAccount(any(), any());
        verify(dlq).save(any(IdentityEventDlq.class));
    }

    @Test
    @DisplayName("dlq.save that bai -> handle() van khong nem ra ngoai va khong goi boQua hai lan")
    void dlq_save_failure_does_not_throw() {
        when(dlq.save(any())).thenThrow(new RuntimeException("DB down"));

        assertThatCode(() ->
                listener.handle(event(UUID.randomUUID().toString(), null, "MALE", "A1-101"))
        ).doesNotThrowAnyException();

        verify(residentService, never()).createFromAccount(any(), any());
        verify(dlq, times(1)).save(any());
    }
}
