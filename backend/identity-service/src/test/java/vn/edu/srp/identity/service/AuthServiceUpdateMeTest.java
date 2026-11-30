package vn.edu.srp.identity.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import vn.edu.srp.identity.dto.UpdateMeRequest;

import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.identity.exception.ApiException;
import vn.edu.srp.identity.entity.AppUser;
import vn.edu.srp.identity.repository.AppUserRepository;
import vn.edu.srp.identity.config.JwtProperties;
import vn.edu.srp.identity.repository.UserPermissionRepository;

/**
 * Kiem thu {@code PATCH /auth/me} — nguoi dung tu sua ho so cua chinh minh.
 *
 * <p>Hai dieu quan trong nhat o day deu la lo hong neu lam sai: doi mat khau ma khong
 * hoi mat khau cu, va cho phep tu doi vai tro cua chinh minh.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AuthServiceUpdateMeTest {

    @Mock AppUserRepository users;
    @Mock PasswordEncoder passwordEncoder;
    @Mock UserPermissionRepository grants;
    @Mock JwtEncoder jwtEncoder;
    @Mock JwtDecoder jwtDecoder;
    @Mock StringRedisTemplate redis;
    @Mock vn.edu.srp.common.outbox.OutboxRecorder outbox;

    AuthService authService;
    AppUser user;

    @BeforeEach
    void setUp() {
        JwtProperties props = new JwtProperties("srp-identity", Duration.ofMinutes(15), Duration.ofDays(7), "", "");
        authService = new AuthService(users, passwordEncoder, jwtEncoder, jwtDecoder, redis, props, outbox, grants,
                false, null);
        user = new AppUser("cudan01", "$2a$10$hashCu", "Nguyen Van A", "a@srp.local", Set.of("RESIDENT"));
        when(users.findById(user.getId())).thenReturn(Optional.of(user));
    }

    private String id() {
        return user.getId().toString();
    }

    @Test
    @DisplayName("sua ho ten va email -> luu lai, tra ve ho so moi")
    void updatesProfile() {
        var result = authService.updateMe(id(), "RESIDENT",
                new UpdateMeRequest("Nguyen Van B", "b@srp.local", null, null));

        assertThat(result.fullName()).isEqualTo("Nguyen Van B");
        assertThat(result.email()).isEqualTo("b@srp.local");
        assertThat(result.username()).isEqualTo("cudan01");
        assertThat(result.roles()).containsExactly("RESIDENT");
    }

    @Test
    @DisplayName("/auth/me tra co AI va han muc ghi de (null neu theo vai tro)")
    void meCoHanMucAi() {
        var r = authService.me(id(), "RESIDENT");
        assertThat(r.aiAgentEnabled()).isTrue();
        assertThat(r.aiDailyMessageLimit()).isNull();
        user.setAiQuota(30, 90000);
        r = authService.me(id(), "RESIDENT");
        assertThat(r.aiDailyMessageLimit()).isEqualTo(30);
        assertThat(r.aiDailyTokenLimit()).isEqualTo(90000);
    }

    @Test
    @DisplayName("doi mat khau MA KHONG gui mat khau hien tai -> 401, khong ghi gi")
    void changePasswordMissingConfirm() {
        assertThatThrownBy(() -> authService.updateMe(id(), "RESIDENT",
                new UpdateMeRequest(null, null, null, "MatKhauMoi123")))
                .isInstanceOf(ApiException.class)
                .hasMessage("mat khau hien tai khong dung");

        verify(passwordEncoder, never()).encode(anyString());
        assertThat(user.getPasswordHash()).isEqualTo("$2a$10$hashCu");
    }

    @Test
    @DisplayName("mat khau hien tai SAI -> 401, khong ghi gi")
    void currentPasswordWrong() {
        when(passwordEncoder.matches("doanBua", "$2a$10$hashCu")).thenReturn(false);

        assertThatThrownBy(() -> authService.updateMe(id(), "RESIDENT",
                new UpdateMeRequest(null, null, "doanBua", "MatKhauMoi123")))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.UNAUTHORIZED);

        assertThat(user.getPasswordHash()).isEqualTo("$2a$10$hashCu");
    }

    @Test
    @DisplayName("mat khau hien tai DUNG -> bam va thay hash moi")
    void changePasswordSucceeds() {
        when(passwordEncoder.matches("MatKhauCu123", "$2a$10$hashCu")).thenReturn(true);
        when(passwordEncoder.encode("MatKhauMoi123")).thenReturn("$2a$10$hashMoi");

        authService.updateMe(id(), "RESIDENT",
                new UpdateMeRequest(null, null, "MatKhauCu123", "MatKhauMoi123"));

        assertThat(user.getPasswordHash()).isEqualTo("$2a$10$hashMoi");
    }

    @Test
    @DisplayName("email da thuoc ve nguoi khac -> 409")
    void duplicateEmail() {
        when(users.existsByEmail("daco@srp.local")).thenReturn(true);

        assertThatThrownBy(() -> authService.updateMe(id(), "RESIDENT",
                new UpdateMeRequest(null, "daco@srp.local", null, null)))
                .isInstanceOf(ApiException.class)
                .hasMessage("email da ton tai");
    }

    @Test
    @DisplayName("giu nguyen email cua chinh minh -> khong bao trung")
    void keepsOwnEmail() {
        var result = authService.updateMe(id(), "RESIDENT",
                new UpdateMeRequest(null, "a@srp.local", null, null));

        assertThat(result.email()).isEqualTo("a@srp.local");
    }

    @Test
    @DisplayName("vai tro lay tu header do gateway ghi, KHONG lay tu body")
    void roleCannotBeChangedHere() {
        // UpdateMeRequest co y khong co truong roles/enabled — khong co duong nao tu nang quyen.
        var result = authService.updateMe(id(), "RESIDENT", new UpdateMeRequest("X", null, null, null));

        assertThat(result.roles()).containsExactly("RESIDENT");
        assertThat(user.getRoles()).containsExactly("RESIDENT");
    }

    @Test
    @DisplayName("mat khau moi vi pham chinh sach -> 400, khong ghi")
    void newPasswordPolicy() {
        when(passwordEncoder.matches("MatKhauCu123", "$2a$10$hashCu")).thenReturn(true);

        assertThatThrownBy(() -> authService.updateMe(id(), "RESIDENT",
                new UpdateMeRequest(null, null, "MatKhauCu123", "12345678")))
                .isInstanceOf(ApiException.class)
                .hasMessage("Mật khẩu phải có cả chữ và số");
        assertThat(user.getPasswordHash()).isEqualTo("$2a$10$hashCu");
    }
}
