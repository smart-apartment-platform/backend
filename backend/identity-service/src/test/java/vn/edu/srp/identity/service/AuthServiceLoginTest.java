package vn.edu.srp.identity.service;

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
import vn.edu.srp.identity.dto.RefreshRequest;

import java.time.Duration;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.identity.exception.ApiException;
import vn.edu.srp.identity.entity.AppUser;
import vn.edu.srp.identity.repository.AppUserRepository;
import vn.edu.srp.identity.config.JwtProperties;
import vn.edu.srp.identity.repository.UserPermissionRepository;

/** Đăng nhập sai không khóa tài khoản; giới hạn tần suất được thực hiện tại API gateway. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AuthServiceLoginTest {

    @Mock AppUserRepository users;
    @Mock UserPermissionRepository grants;
    @Mock PasswordEncoder passwordEncoder;
    @Mock JwtEncoder jwtEncoder;
    @Mock JwtDecoder jwtDecoder;
    @Mock StringRedisTemplate redis;
    @Mock ValueOperations<String, String> values;
    @Mock vn.edu.srp.common.outbox.OutboxRecorder outbox;

    AuthService authService;
    AppUser user;

    @BeforeEach
    void setUp() {
        JwtProperties props = new JwtProperties("srp-identity", Duration.ofMinutes(15), Duration.ofDays(7), "", "");
        authService = new AuthService(users, passwordEncoder, jwtEncoder, jwtDecoder, redis, props, outbox, grants, false, null);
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
    @DisplayName("nhap sai nhieu lan van chi tra 401, khong khoa hay ghi dem vao tai khoan")
    void repeatedWrongPasswordsDoNotLockAccount() {
        for (int i = 0; i < 20; i++) {
            ApiException error = loginFails("sai");
            assertThat(error.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
            assertThat(error.getMessage()).isEqualTo("sai tai khoan hoac mat khau");
            assertThat(error.getProperties()).isEmpty();
        }

        verify(users, never()).save(any(AppUser.class));
        verify(jwtEncoder, never()).encode(any());
    }

    @Test
    @DisplayName("mat khau dung van dang nhap duoc sau nhieu lan nhap sai")
    void correctPasswordWorksAfterRepeatedFailures() {
        for (int i = 0; i < 20; i++) {
            loginFails("sai");
        }

        var tokens = authService.login(new LoginRequest("cudan01", "dung12345"));

        assertThat(tokens.accessToken()).isEqualTo("token");
        verify(jwtEncoder).encode(any());
    }

    @Test
    @DisplayName("sai username -> 401 nhu cu, khong lo thong tin tai khoan")
    void unknownUsername() {
        when(users.findByUsername("khongco")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(new LoginRequest("khongco", "sai")))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> {
                    assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(((ApiException) e).getProperties()).isEmpty();
                });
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

    @Test
    @DisplayName("thu hoi phien con ghi moc jwt:revoked-before:<user> song bang TTL access token, ke ca khi khong co refresh token")
    @SuppressWarnings("unchecked")
    void revokeAllGhiMocThuHoiAccessToken() {
        Cursor<String> cursor = mock(Cursor.class);
        when(cursor.hasNext()).thenReturn(false);
        when(redis.scan(any())).thenReturn(cursor);
        long truoc = java.time.Instant.now().getEpochSecond();

        authService.revokeAllRefreshTokens(user.getId());

        org.mockito.ArgumentCaptor<String> moc = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(values).set(org.mockito.ArgumentMatchers.eq("jwt:revoked-before:" + user.getId()),
                moc.capture(), org.mockito.ArgumentMatchers.eq(Duration.ofMinutes(15)));
        assertThat(Long.parseLong(moc.getValue())).isBetween(truoc, truoc + 5);
    }

    @Test
    @DisplayName("refresh lay va xoa token trong MOT lenh (GETDEL) de hai request dong thoi khong dung chung duoc")
    void refreshDungGetAndDelete() {
        when(values.getAndDelete("refresh:abc")).thenReturn(user.getId().toString());
        when(users.findById(user.getId())).thenReturn(Optional.of(user));

        assertThat(authService.refresh(new RefreshRequest("abc")).accessToken()).isEqualTo("token");
        verify(values, never()).get("refresh:abc");
    }

    @Test
    @DisplayName("tai khoan da bi khoa thi refresh bi tu choi 401, khong cap token moi")
    void refreshTaiKhoanBiKhoa() {
        user.setEnabled(false);
        when(values.getAndDelete("refresh:abc")).thenReturn(user.getId().toString());
        when(users.findById(user.getId())).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> authService.refresh(new RefreshRequest("abc")))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));
        verify(jwtEncoder, never()).encode(any());
    }
}
