package vn.edu.srp.identity.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import vn.edu.srp.common.event.Topics;
import vn.edu.srp.common.outbox.OutboxEvent;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.common.outbox.OutboxRepository;
import vn.edu.srp.identity.dto.CreateUserRequest;
import vn.edu.srp.identity.dto.UpdateMeRequest;
import vn.edu.srp.identity.dto.UpdateUserRequest;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.identity.entity.AppUser;
import vn.edu.srp.identity.repository.AppUserRepository;
import vn.edu.srp.identity.config.JwtProperties;
import vn.edu.srp.identity.event.UserEmailChangedEvent;
import vn.edu.srp.identity.repository.UserPermissionRepository;

/**
 * Dong bo email identity -> residence: moi lan email tai khoan doi THAT thi ghi outbox
 * {@code UserEmailChangedEvent}. Dung OutboxRecorder that (repo gia) de kiem dung JSON
 * se len Kafka.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class UserEmailSyncTest {

    @Mock AppUserRepository users;
    @Mock PasswordEncoder passwordEncoder;
    @Mock UserPermissionRepository grants;
    @Mock OutboxRepository outboxRepo;
    @Mock JwtEncoder jwtEncoder;
    @Mock JwtDecoder jwtDecoder;
    @Mock StringRedisTemplate redis;

    final ObjectMapper mapper = new ObjectMapper();
    UserService userService;
    AuthService authService;
    AppUser user;

    @BeforeEach
    void setUp() {
        OutboxRecorder recorder = new OutboxRecorder(outboxRepo, mapper);
        JwtProperties props = new JwtProperties("srp-identity", Duration.ofMinutes(15), Duration.ofDays(7), "", "");
        authService = new AuthService(users, passwordEncoder, jwtEncoder, jwtDecoder, redis, props, recorder, grants,
                false, null);
        userService = new UserService(users, passwordEncoder, recorder, grants, authService);
        user = new AppUser("cudan01", "hash", "Nguyen Van A", "a@srp.local", Set.of("RESIDENT"));
        when(users.findById(user.getId())).thenReturn(Optional.of(user));
        when(users.save(any(AppUser.class))).thenAnswer(i -> i.getArgument(0));
        when(passwordEncoder.encode(anyString())).thenReturn("hash");
    }

    private List<OutboxEvent> emailEvents() {
        ArgumentCaptor<OutboxEvent> cap = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxRepo, atLeast(0)).save(cap.capture());
        return cap.getAllValues().stream()
                .filter(e -> "UserEmailChangedEvent".equals(e.getEventType())).toList();
    }

    @Test
    @DisplayName("admin doi email -> mot outbox UserEmailChangedEvent dung payload (email da trim)")
    void adminChangeEmitsEvent() throws Exception {
        userService.update(user.getId(),
                new UpdateUserRequest(null, "  b@srp.local ", null, null, null), null);

        List<OutboxEvent> events = emailEvents();
        assertThat(events).hasSize(1);
        OutboxEvent e = events.get(0);
        assertThat(e.getTopic()).isEqualTo(Topics.IDENTITY_EVENTS);
        assertThat(e.getAggregateId()).isEqualTo(user.getId().toString());
        JsonNode node = mapper.readTree(e.getPayload());
        assertThat(node.path("eventType").asText()).isEqualTo("UserEmailChangedEvent");
        assertThat(node.path("userId").asText()).isEqualTo(user.getId().toString());
        assertThat(node.path("email").asText()).isEqualTo("b@srp.local");
        assertThat(node.path("schemaVersion").asInt()).isEqualTo(1);
        assertThat(user.getEmail()).isEqualTo("b@srp.local");
    }

    @Test
    @DisplayName("admin xoa email (chuoi rong) -> phat su kien voi email null")
    void adminClearEmitsNull() throws Exception {
        userService.update(user.getId(), new UpdateUserRequest(null, "", null, null, null), null);

        List<OutboxEvent> events = emailEvents();
        assertThat(events).hasSize(1);
        JsonNode node = mapper.readTree(events.get(0).getPayload());
        assertThat(node.path("email").isNull() || node.path("email").isMissingNode()).isTrue();
        assertThat(user.getEmail()).isNull();
    }

    @Test
    @DisplayName("doi chi khac hoa thuong / khoang trang -> khong phat")
    void caseOnlyNoEvent() {
        userService.update(user.getId(), new UpdateUserRequest(null, " A@SRP.local", null, null, null), null);
        assertThat(emailEvents()).isEmpty();
    }

    @Test
    @DisplayName("khong gui truong email -> khong phat")
    void noEmailFieldNoEvent() {
        userService.update(user.getId(), new UpdateUserRequest("Ten Moi", null, null, null, null), null);
        assertThat(emailEvents()).isEmpty();
    }

    @Test
    @DisplayName("tao user moi -> khong phat UserEmailChangedEvent")
    void createNoEmailEvent() {
        when(users.existsByUsername("x")).thenReturn(false);
        userService.create(new CreateUserRequest(
                "x", "MatKhau12345", "X", "x@srp.local", List.of("RESIDENT"), null, null, null, null));
        assertThat(emailEvents()).isEmpty();
    }

    @Test
    @DisplayName("nguoi dung tu doi email qua /auth/me -> phat su kien")
    void selfChangeEmitsEvent() throws Exception {
        authService.updateMe(user.getId().toString(), "RESIDENT",
                new UpdateMeRequest(null, "moi@srp.local", null, null));

        List<OutboxEvent> events = emailEvents();
        assertThat(events).hasSize(1);
        assertThat(mapper.readTree(events.get(0).getPayload()).path("email").asText()).isEqualTo("moi@srp.local");
    }

    @Test
    @DisplayName("/auth/me gui lai email cu khac hoa thuong -> khong phat")
    void selfCaseOnlyNoEvent() {
        authService.updateMe(user.getId().toString(), "RESIDENT",
                new UpdateMeRequest(null, "A@srp.LOCAL", null, null));
        assertThat(emailEvents()).isEmpty();
    }
}
