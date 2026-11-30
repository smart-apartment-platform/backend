package vn.edu.srp.identity.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.identity.event.AccountMailEvents;
import vn.edu.srp.identity.exception.ApiException;
import vn.edu.srp.identity.entity.AppUser;
import vn.edu.srp.identity.repository.AppUserRepository;
import vn.edu.srp.identity.MutableClock;
import vn.edu.srp.identity.entity.PasswordResetToken;
import vn.edu.srp.identity.repository.PasswordResetTokenRepository;

/** #1: quen / dat lai mat khau. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PasswordResetServiceTest {

    @Mock AppUserRepository users;
    @Mock PasswordResetTokenRepository tokens;
    @Mock PasswordEncoder passwordEncoder;
    @Mock AuthService authService;
    @Mock ApplicationEventPublisher events;

    MutableClock clock = new MutableClock(Instant.parse("2026-10-26T01:00:00Z"));
    PasswordResetService service;
    AppUser user;

    @BeforeEach
    void setUp() {
        service = new PasswordResetService(users, tokens, passwordEncoder, authService, events, clock);
        user = new AppUser("cudan01", "$2a$hashCu", "Nguyễn Văn A", "a@srp.local", Set.of("RESIDENT"));
        when(users.findByUsername("cudan01")).thenReturn(Optional.of(user));
        when(users.findFirstByEmailIgnoreCase("a@srp.local")).thenReturn(Optional.of(user));
        when(users.findById(user.getId())).thenReturn(Optional.of(user));
        when(tokens.save(any(PasswordResetToken.class))).thenAnswer(i -> i.getArgument(0));
        when(passwordEncoder.encode("MatKhauMoi9")).thenReturn("$2a$hashMoi");
    }

    private static String sha256(String raw) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
    }

    /** Goi forgot va tra ve token that nam trong su kien email. */
    private String requestToken() {
        service.forgot("cudan01");
        ArgumentCaptor<AccountMailEvents.PasswordResetRequested> c =
                ArgumentCaptor.forClass(AccountMailEvents.PasswordResetRequested.class);
        verify(events).publishEvent(c.capture());
        return c.getValue().token();
    }

    @Test
    @DisplayName("forgot: luu SHA-256 cua token, han 30 phut, huy token cu, phat su kien email co token that")
    void forgotStoresHashOnly() throws Exception {
        String raw = requestToken();

        ArgumentCaptor<PasswordResetToken> saved = ArgumentCaptor.forClass(PasswordResetToken.class);
        verify(tokens).save(saved.capture());
        assertThat(raw).matches("[A-Za-z0-9_-]{43}");                // 32 byte base64url, khong padding
        assertThat(saved.getValue().getTokenHash()).isEqualTo(sha256(raw)).hasSize(64);
        assertThat(saved.getValue().getExpiresAt()).isEqualTo(Instant.parse("2026-10-26T01:30:00Z"));
        assertThat(saved.getValue().getUserId()).isEqualTo(user.getId());
        verify(tokens).invalidateUnused(user.getId(), clock.instant());
    }

    @Test
    @DisplayName("forgot bang email (khong phan biet hoa thuong) cung chay")
    void forgotByEmail() {
        when(users.findByUsername("A@SRP.LOCAL")).thenReturn(Optional.empty());
        when(users.findFirstByEmailIgnoreCase("A@SRP.LOCAL")).thenReturn(Optional.of(user));

        service.forgot("A@SRP.LOCAL");

        verify(events).publishEvent(any(AccountMailEvents.PasswordResetRequested.class));
    }

    @Test
    @DisplayName("forgot: user khong ton tai / khong email / bi khoa -> im lang, khong ghi, khong gui")
    void forgotSilentCases() {
        when(users.findByUsername(anyString())).thenReturn(Optional.empty());
        when(users.findFirstByEmailIgnoreCase(anyString())).thenReturn(Optional.empty());
        service.forgot("khongco");
        service.forgot("   ");
        service.forgot(null);

        AppUser noEmail = new AppUser("baove01", "h", "Bao Ve", null, Set.of("SECURITY"));
        when(users.findByUsername("baove01")).thenReturn(Optional.of(noEmail));
        service.forgot("baove01");

        AppUser disabled = new AppUser("cu", "h", "Cu", "cu@srp.local", Set.of("RESIDENT"));
        disabled.setEnabled(false);
        when(users.findByUsername("cu")).thenReturn(Optional.of(disabled));
        service.forgot("cu");

        verify(tokens, never()).save(any());
        verify(events, never()).publishEvent(any());
    }

    @Test
    @DisplayName("forgot: da 3 yeu cau trong 1 gio -> khong tao token, khong gui")
    void forgotRateLimited() {
        when(tokens.countByUserIdAndCreatedAtAfter(user.getId(), Instant.parse("2026-10-26T00:00:00Z")))
                .thenReturn(3L);

        service.forgot("cudan01");

        verify(tokens, never()).save(any());
        verify(events, never()).publishEvent(any());
    }

    @Test
    @DisplayName("reset: token dung -> doi mat khau, danh dau da dung, thu hoi refresh token, bao email")
    void resetSucceeds() throws Exception {
        String raw = requestToken();
        PasswordResetToken stored = new PasswordResetToken(user.getId(), sha256(raw),
                clock.instant().plus(Duration.ofMinutes(30)), clock.instant());
        when(tokens.findByTokenHash(sha256(raw))).thenReturn(Optional.of(stored));
        clock.advance(Duration.ofMinutes(10));

        service.reset(raw, "MatKhauMoi9");

        assertThat(user.getPasswordHash()).isEqualTo("$2a$hashMoi");
        assertThat(stored.getUsedAt()).isEqualTo(clock.instant());
        verify(authService).revokeAllRefreshTokens(user.getId());
        verify(events).publishEvent(any(AccountMailEvents.PasswordChanged.class));
    }

    @Test
    @DisplayName("reset: token sai / het han / da dung -> 400 cung mot thong diep")
    void resetInvalidToken() throws Exception {
        String msg = "Liên kết đặt lại mật khẩu không hợp lệ hoặc đã hết hạn";
        when(tokens.findByTokenHash(anyString())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.reset("bia", "MatKhauMoi9"))
                .isInstanceOf(ApiException.class).hasMessage(msg)
                .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);

        PasswordResetToken expired = new PasswordResetToken(user.getId(), sha256("cu"),
                clock.instant().plus(Duration.ofMinutes(30)), clock.instant());
        when(tokens.findByTokenHash(sha256("cu"))).thenReturn(Optional.of(expired));
        clock.advance(Duration.ofMinutes(31));
        assertThatThrownBy(() -> service.reset("cu", "MatKhauMoi9")).hasMessage(msg);

        PasswordResetToken used = new PasswordResetToken(user.getId(), sha256("da-dung"),
                clock.instant().plus(Duration.ofMinutes(30)), clock.instant());
        used.markUsed(clock.instant());
        when(tokens.findByTokenHash(sha256("da-dung"))).thenReturn(Optional.of(used));
        assertThatThrownBy(() -> service.reset("da-dung", "MatKhauMoi9")).hasMessage(msg);

        assertThat(user.getPasswordHash()).isEqualTo("$2a$hashCu");
        verify(authService, never()).revokeAllRefreshTokens(any());
    }

    @Test
    @DisplayName("reset: dung mot lan — lan thu hai bi tu choi")
    void resetOnlyOnce() throws Exception {
        PasswordResetToken stored = new PasswordResetToken(user.getId(), sha256("mot-lan"),
                clock.instant().plus(Duration.ofMinutes(30)), clock.instant());
        when(tokens.findByTokenHash(sha256("mot-lan"))).thenReturn(Optional.of(stored));

        service.reset("mot-lan", "MatKhauMoi9");

        assertThatThrownBy(() -> service.reset("mot-lan", "MatKhauKhac9"))
                .isInstanceOf(ApiException.class)
                .hasMessage("Liên kết đặt lại mật khẩu không hợp lệ hoặc đã hết hạn");
    }

    @Test
    @DisplayName("reset: mat khau moi vi pham chinh sach -> 400 ly do, token van con dung duoc")
    void resetPolicy() throws Exception {
        PasswordResetToken stored = new PasswordResetToken(user.getId(), sha256("t"),
                clock.instant().plus(Duration.ofMinutes(30)), clock.instant());
        when(tokens.findByTokenHash(sha256("t"))).thenReturn(Optional.of(stored));

        assertThatThrownBy(() -> service.reset("t", "chiCoChuThoi"))
                .isInstanceOf(ApiException.class).hasMessage("Mật khẩu phải có cả chữ và số");

        assertThat(stored.getUsedAt()).isNull();
        assertThat(user.getPasswordHash()).isEqualTo("$2a$hashCu");
    }
}
