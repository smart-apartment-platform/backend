package vn.edu.srp.identity.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import vn.edu.srp.identity.entity.AppUser;
import vn.edu.srp.identity.repository.AppUserRepository;

/** Dong bo email residence -> identity qua su kien {@code resident.email_changed}. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ResidentEventListenerTest {

    @Mock AppUserRepository users;
    @Mock OutboxRecorder outbox;

    ResidentEventListener listener;
    AppUser user;

    @BeforeEach
    void setUp() {
        listener = new ResidentEventListener(new ObjectMapper(), users, outbox);
        user = new AppUser("cudan01", "hash", "Nguyen Van A", "a@srp.local", Set.of("RESIDENT"));
        when(users.findById(user.getId())).thenReturn(Optional.of(user));
    }

    /** Dung y JSON ma OutboxRecorder cua residence ghi cho ResidentEvent. */
    private static String event(String eventType, String userId, String emailJson) {
        return "{\"aggregateId\":\"r-1\",\"eventType\":\"" + eventType + "\",\"data\":{"
                + "\"residentId\":\"r-1\",\"userId\":" + (userId == null ? "null" : "\"" + userId + "\"")
                + ",\"email\":" + emailJson + "},\"schemaVersion\":1}";
    }

    @Test
    @DisplayName("email moi -> cap nhat tai khoan va phat UserEmailChangedEvent")
    void updatesEmail() {
        when(users.findFirstByEmailIgnoreCase("moi@srp.local")).thenReturn(Optional.empty());

        listener.handle(event("resident.email_changed", user.getId().toString(), "\" moi@srp.local \""));

        assertThat(user.getEmail()).isEqualTo("moi@srp.local");
        verify(outbox).record(argThat(e -> e instanceof UserEmailChangedEvent ev
                && ev.userId().equals(user.getId().toString()) && "moi@srp.local".equals(ev.email())));
    }

    @Test
    @DisplayName("email null -> xoa email tai khoan")
    void clearsEmail() {
        listener.handle(event("resident.email_changed", user.getId().toString(), "null"));

        assertThat(user.getEmail()).isNull();
        verify(outbox).record(argThat(e -> e instanceof UserEmailChangedEvent ev && ev.email() == null));
    }

    @Test
    @DisplayName("email da thuoc user khac -> khong doi, khong nem loi")
    void conflictSkipped() {
        AppUser other = new AppUser("khac", "hash", "Khac", "trung@srp.local", Set.of("RESIDENT"));
        when(users.findFirstByEmailIgnoreCase(argThat(s -> "trung@srp.local".equalsIgnoreCase(s)))).thenReturn(Optional.of(other));

        assertThatCode(() -> listener.handle(
                event("resident.email_changed", user.getId().toString(), "\"TRUNG@srp.local\"")))
                .doesNotThrowAnyException();

        assertThat(user.getEmail()).isEqualTo("a@srp.local");
        verify(outbox, never()).record(any());
    }

    @Test
    @DisplayName("email giong (khac hoa thuong) -> khong ghi gi, chan vong lap")
    void sameEmailNoop() {
        listener.handle(event("resident.email_changed", user.getId().toString(), "\"A@SRP.local\""));

        assertThat(user.getEmail()).isEqualTo("a@srp.local");
        verify(outbox, never()).record(any());
    }

    @Test
    @DisplayName("eventType khac -> bo qua")
    void otherEventTypeIgnored() {
        listener.handle(event("resident.updated", user.getId().toString(), "\"moi@srp.local\""));

        verifyNoInteractions(users, outbox);
    }

    @Test
    @DisplayName("userId null hoac khong co user -> bo qua")
    void unknownUserIgnored() {
        listener.handle(event("resident.email_changed", null, "\"moi@srp.local\""));
        listener.handle(event("resident.email_changed", UUID.randomUUID().toString(), "\"moi@srp.local\""));
        listener.handle(event("resident.email_changed", "khong-phai-uuid", "\"moi@srp.local\""));

        verify(outbox, never()).record(any());
    }

    @Test
    @DisplayName("JSON hong -> log va bo qua, khong nem")
    void brokenJsonIgnored() {
        assertThatCode(() -> listener.handle("{khong phai json")).doesNotThrowAnyException();
        verifyNoInteractions(users, outbox);
    }
}
