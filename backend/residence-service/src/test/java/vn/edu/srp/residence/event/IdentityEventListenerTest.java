package vn.edu.srp.residence.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import vn.edu.srp.residence.service.HouseholdInviteService;
import vn.edu.srp.residence.entity.IdentityEventDlq;
import vn.edu.srp.residence.repository.IdentityEventDlqRepository;
import vn.edu.srp.residence.service.ResidentService;

class IdentityEventListenerTest {

    ResidentService residentService = mock(ResidentService.class);
    IdentityEventDlqRepository dlq = mock(IdentityEventDlqRepository.class);
    HouseholdInviteService invites = mock(HouseholdInviteService.class);
    IdentityEventListener listener =
            new IdentityEventListener(new ObjectMapper(), residentService, dlq, invites);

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

    String eventMoi(UUID userId, String inviteCode) {
        return """
               {"eventType":"UserRegisteredEvent","userId":"%s","fullName":"Nguyen Van Be",
                "idCard":null,"apartmentCode":null,"block":null,"gender":null,"email":null,"inviteCode":"%s",
                "ngaySinh":"2010-01-01"}
               """.formatted(userId, inviteCode);
    }

    @Test
    @DisplayName("co ma moi hop le -> lien ket ho so cu, KHONG tao ho so moi")
    void invite_code_links_existing_resident() {
        UUID userId = UUID.randomUUID();
        when(invites.lienKet("ABCD2345EF", userId, java.time.LocalDate.of(2010, 1, 1))).thenReturn(null);

        listener.handle(eventMoi(userId, "ABCD2345EF"));

        verify(invites).lienKet("ABCD2345EF", userId, java.time.LocalDate.of(2010, 1, 1));
        verify(residentService, never()).createFromAccount(any(), any());
        verify(dlq, never()).save(any());
    }

    @Test
    @DisplayName("ma moi khong hop le -> dead-letter, khong tao ho so moi")
    void invalid_invite_code_writes_dlq() {
        UUID userId = UUID.randomUUID();
        when(invites.lienKet("ABCD2345EF", userId, java.time.LocalDate.of(2010, 1, 1))).thenReturn("ma moi da het han");

        listener.handle(eventMoi(userId, "ABCD2345EF"));

        verify(residentService, never()).createFromAccount(any(), any());
        ArgumentCaptor<IdentityEventDlq> captor = ArgumentCaptor.forClass(IdentityEventDlq.class);
        verify(dlq).save(captor.capture());
        assertThat(captor.getValue().getReason()).contains("het han");
    }

    @Test
    @DisplayName("su kien cu khong co inviteCode -> giu hanh vi tao ho so")
    void event_without_invite_code_keeps_old_behavior() {
        UUID userId = UUID.randomUUID();

        listener.handle(event(userId.toString(), "012345678901", "MALE", "A1-101"));

        verify(invites, never()).lienKet(any(), any(), any());
        verify(residentService).createFromAccount(any(), eq(userId));
    }

    // ---------------------------------------------------------------- dong bo email tu tai khoan

    static String emailDoi(String userId, String email) {
        return """
               {"eventType":"UserEmailChangedEvent","userId":"%s","email":%s,"schemaVersion":1}
               """.formatted(userId, quote(email));
    }

    @Test
    @DisplayName("UserEmailChangedEvent -> dong bo email ho so theo userId, khong tao ho so")
    void email_changed_syncs_profile() {
        UUID userId = UUID.randomUUID();

        listener.handle(emailDoi(userId.toString(), "moi@srp.local"));

        verify(residentService).syncEmailFromAccount(userId, "moi@srp.local");
        verify(residentService, never()).createFromAccount(any(), any());
        verify(dlq, never()).save(any());
    }

    @Test
    @DisplayName("UserEmailChangedEvent email null/rong -> dong bo voi null (xoa email)")
    void email_changed_null_clears() {
        UUID userId = UUID.randomUUID();

        listener.handle(emailDoi(userId.toString(), null));
        listener.handle(emailDoi(userId.toString(), "  "));

        verify(residentService, times(2)).syncEmailFromAccount(userId, null);
    }

    @Test
    @DisplayName("UserEmailChangedEvent userId hong -> dead-letter, khong nem ra consumer")
    void email_changed_invalid_user_writes_dlq() {
        listener.handle(emailDoi("khong-phai-uuid", "a@srp.local"));

        verify(residentService, never()).syncEmailFromAccount(any(), any());
        verify(dlq).save(any(IdentityEventDlq.class));
    }
}
