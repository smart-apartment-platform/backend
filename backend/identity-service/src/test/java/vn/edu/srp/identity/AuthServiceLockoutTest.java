package vn.edu.srp.identity;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import vn.edu.srp.identity.dto.LoginRequest;

import java.time.Duration;
import java.time.Instant;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** #7: khoa dang nhap sau 5 lan sai lien tiep, tu mo sau 15 phut. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AuthServiceLockoutTest {

    @Mock AppUserRepository users;
    @Mock UserPermissionRepository grants;
    @Mock PasswordEncoder passwordEncoder;
    @Mock JwtEncoder jwtEncoder;
    @Mock JwtDecoder jwtDecoder;
    @Mock StringRedisTemplate redis;
    @Mock ValueOperations<String, String> values;
    @Mock vn.edu.srp.common.outbox.OutboxRecorder outbox;

    // 01:00 UTC = 08:00 gio Viet Nam -> khoa toi 08:15.
    MutableClock clock = new MutableClock(Instant.parse("2026-10-26T01:00:00Z"));
    AuthService authService;
    AppUser user;

    @BeforeEach
    void setUp() {
        JwtProperties props = new JwtProperties("srp-identity", Duration.ofMinutes(15), Duration.ofDays(7), "", "");
        authService = new AuthService(users, passwordEncoder, jwtEncoder, jwtDecoder, redis, props, outbox, grants,
                false, clock);
        user = new AppUser("cudan01", "$2a$hash", "Nguyen Van A", "a@srp.local", Set.of("RESIDENT"));
        when(users.findByUsername("cudan01")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("dung12345", "$2a$hash")).thenReturn(true);
        when(passwordEncoder.matches("sai", "$2a$hash")).thenReturn(false);
        when(redis.opsForValue()).thenReturn(values);
        when(jwtEncoder.encode(any())).thenReturn(Jwt.withTokenValue("token")
                .header("alg", "RS256").claim("sub", "x").build());
    }

    private ApiException loginFails(String password) {
        try {
            authService.login(new LoginRequest("cudan01", password));
        } catch (ApiException e) {
            return e;
        }
        throw new AssertionError("dang nhap le ra phai that bai");
    }

    @Test
    @DisplayName("sai mat khau -> 401 kem remainingAttempts giam dan, ghi dem xuong DB")
    void wrongPasswordCountsDown() {
        ApiException first = loginFails("sai");
        assertThat(first.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(first.getProperties()).containsEntry("remainingAttempts", 4);

        assertThat(loginFails("sai").getProperties()).containsEntry("remainingAttempts", 3);
        verify(users).updateLoginState(user.getId(), 2, null);
    }

    @Test
    @DisplayName("lan sai thu 5 -> 423, khoa 15 phut, dem ve 0; mat khau dung cung bi 423")
    void fifthFailureLocks() {
        for (int i = 0; i < 4; i++) {
            loginFails("sai");
        }
        ApiException fifth = loginFails("sai");

        Instant until = Instant.parse("2026-10-26T01:15:00Z");
        assertThat(fifth.getStatus()).isEqualTo(HttpStatus.LOCKED);
        assertThat(fifth.getMessage()).isEqualTo(
                "Tài khoản tạm khóa do đăng nhập sai nhiều lần. Thử lại sau 08:15 hoặc dùng Quên mật khẩu.");
        assertThat(fifth.getProperties()).containsEntry("lockedUntil", until.toString());
        assertThat(user.getFailedLoginCount()).isZero();
        assertThat(user.getLockedUntil()).isEqualTo(until);
        verify(users).updateLoginState(user.getId(), 0, until);

        ApiException correctButLocked = loginFails("dung12345");
        assertThat(correctButLocked.getStatus()).isEqualTo(HttpStatus.LOCKED);
        verify(jwtEncoder, never()).encode(any());
    }

    @Test
    @DisplayName("het 15 phut -> dang nhap dung duoc, xoa khoa")
    void unlocksAfterDuration() {
        for (int i = 0; i < 5; i++) {
            loginFails("sai");
        }
        clock.advance(Duration.ofMinutes(15));

        var tokens = authService.login(new LoginRequest("cudan01", "dung12345"));

        assertThat(tokens.accessToken()).isEqualTo("token");
        assertThat(user.getLockedUntil()).isNull();
        verify(users).updateLoginState(user.getId(), 0, null);
    }

    @Test
    @DisplayName("dang nhap dung -> dem ve 0")
    void successResetsCounter() {
        loginFails("sai");
        loginFails("sai");

        authService.login(new LoginRequest("cudan01", "dung12345"));

        assertThat(user.getFailedLoginCount()).isZero();
        assertThat(loginFails("sai").getProperties()).containsEntry("remainingAttempts", 4);
    }

    @Test
    @DisplayName("sai username -> 401 nhu cu, khong co remainingAttempts")
    void unknownUsername() {
        when(users.findByUsername("khongco")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(new LoginRequest("khongco", "sai")))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> {
                    assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(((ApiException) e).getProperties()).isEmpty();
                });
        verify(users, never()).updateLoginState(any(), org.mockito.ArgumentMatchers.anyInt(), any());
    }

    @Test
    @DisplayName("thu hoi moi refresh token cua mot user, khong dung token cua nguoi khac")
    @SuppressWarnings("unchecked")
    void revokeAllRefreshTokens() {
        Cursor<String> cursor = mock(Cursor.class);
        Iterator<String> it = List.of("refresh:aaa", "refresh:bbb", "refresh:ccc").iterator();
        when(cursor.hasNext()).thenAnswer(i -> it.hasNext());
        when(cursor.next()).thenAnswer(i -> it.next());
        when(redis.scan(any())).thenReturn(cursor);
        String uid = user.getId().toString();
        when(values.multiGet(List.of("refresh:aaa", "refresh:bbb", "refresh:ccc")))
                .thenReturn(List.of(uid, "nguoi-khac", uid));

        authService.revokeAllRefreshTokens(user.getId());

        verify(redis).delete(List.of("refresh:aaa", "refresh:ccc"));
        verify(cursor).close();
    }
}
