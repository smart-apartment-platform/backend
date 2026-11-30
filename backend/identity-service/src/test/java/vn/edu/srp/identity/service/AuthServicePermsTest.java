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
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import vn.edu.srp.identity.dto.LoginRequest;
import vn.edu.srp.identity.dto.RefreshRequest;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.identity.entity.AppUser;
import vn.edu.srp.identity.repository.AppUserRepository;
import vn.edu.srp.identity.config.JwtProperties;
import vn.edu.srp.identity.entity.UserPermission;
import vn.edu.srp.identity.repository.UserPermissionRepository;

/** Claim `perms` trong access token va truong `permissions` cua /auth/me. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AuthServicePermsTest {

    @Mock AppUserRepository users;
    @Mock UserPermissionRepository grants;
    @Mock PasswordEncoder passwordEncoder;
    @Mock JwtEncoder jwtEncoder;
    @Mock JwtDecoder jwtDecoder;
    @Mock StringRedisTemplate redis;
    @Mock ValueOperations<String, String> values;
    @Mock vn.edu.srp.common.outbox.OutboxRecorder outbox;

    AuthService authService;
    AppUser baoVe;

    private static final UUID ADMIN_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @BeforeEach
    void setUp() {
        JwtProperties props = new JwtProperties("srp-identity", Duration.ofMinutes(15), Duration.ofDays(7), "", "");
        authService = new AuthService(users, passwordEncoder, jwtEncoder, jwtDecoder, redis, props, outbox, grants,
                false, null);
        baoVe = new AppUser("baove01", "$2a$hash", "Bao Ve", null, Set.of("SECURITY"));
        when(users.findByUsername("baove01")).thenReturn(Optional.of(baoVe));
        when(users.findById(baoVe.getId())).thenReturn(Optional.of(baoVe));
        when(passwordEncoder.matches("matkhau123", "$2a$hash")).thenReturn(true);
        when(redis.opsForValue()).thenReturn(values);
        when(jwtEncoder.encode(any())).thenReturn(Jwt.withTokenValue("token")
                .header("alg", "RS256").claim("sub", "x").build());
    }

    private Object permsClaim() {
        ArgumentCaptor<JwtEncoderParameters> c = ArgumentCaptor.forClass(JwtEncoderParameters.class);
        verify(jwtEncoder).encode(c.capture());
        return c.getValue().getClaims().getClaims().get("perms");
    }

    @Test
    @DisplayName("dang nhap -> claim perms chi gom quyen con hop le voi vai tro hien tai")
    void loginPermsFiltered() {
        // DOOR_CONTROL chi cap cho MANAGER — sot lai sau khi user bi doi sang SECURITY.
        when(grants.findByUserId(baoVe.getId())).thenReturn(List.of(
                new UserPermission(baoVe.getId(), "DOOR_CONTROL", ADMIN_ID),
                new UserPermission(baoVe.getId(), "REQUEST_MANAGE", ADMIN_ID),
                new UserPermission(baoVe.getId(), "MA_DA_BO", ADMIN_ID)));

        authService.login(new LoginRequest("baove01", "matkhau123"));

        assertThat(permsClaim()).isEqualTo(List.of("REQUEST_MANAGE"));
    }

    @Test
    @DisplayName("khong co quyen bo sung -> claim perms la mang rong (khong vang mat)")
    void loginNoPerms() {
        when(grants.findByUserId(baoVe.getId())).thenReturn(List.of());

        authService.login(new LoginRequest("baove01", "matkhau123"));

        assertThat(permsClaim()).isEqualTo(List.of());
    }

    @Test
    @DisplayName("refresh -> claim perms doc lai tu DB (quyen moi cap co hieu luc)")
    void refreshPerms() {
        when(values.getAndDelete("refresh:rt")).thenReturn(baoVe.getId().toString());
        when(grants.findByUserId(baoVe.getId())).thenReturn(List.of(
                new UserPermission(baoVe.getId(), "NOTIFICATION_SEND", ADMIN_ID)));

        authService.refresh(new RefreshRequest("rt"));

        assertThat(permsClaim()).isEqualTo(List.of("NOTIFICATION_SEND"));
    }

    @Test
    @DisplayName("/auth/me -> permissions doc tu DB, loc theo vai tro hien tai")
    void mePermissions() {
        when(grants.findByUserId(baoVe.getId())).thenReturn(List.of(
                new UserPermission(baoVe.getId(), "DOOR_CONTROL", ADMIN_ID),
                new UserPermission(baoVe.getId(), "PATROL_CONFIG", ADMIN_ID)));

        var me = authService.me(baoVe.getId().toString(), "SECURITY");

        assertThat(me.permissions()).containsExactly("PATROL_CONFIG");
        assertThat(me.roles()).containsExactly("SECURITY");
    }
}
