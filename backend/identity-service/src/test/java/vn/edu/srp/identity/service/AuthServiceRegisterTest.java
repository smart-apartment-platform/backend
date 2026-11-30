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
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import vn.edu.srp.common.event.UserRegisteredEvent;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.identity.dto.RegisterRequest;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.identity.exception.ApiException;
import vn.edu.srp.identity.entity.AppUser;
import vn.edu.srp.identity.repository.AppUserRepository;
import vn.edu.srp.identity.config.JwtProperties;
import vn.edu.srp.identity.repository.UserPermissionRepository;

/** Tu dang ky tai khoan: co ma moi thi khong bat cac truong ho so cu dan. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AuthServiceRegisterTest {

    @Mock AppUserRepository users;
    @Mock PasswordEncoder passwordEncoder;
    @Mock UserPermissionRepository grants;
    @Mock JwtEncoder jwtEncoder;
    @Mock JwtDecoder jwtDecoder;
    @Mock StringRedisTemplate redis;
    @Mock OutboxRecorder outbox;
    @Mock MaMoiClient maMoi;

    AuthService authService;
    /** Cung dich vu nhung bat identity.open-registration. */
    AuthService moTuDo;

    @BeforeEach
    void setUp() {
        JwtProperties props = new JwtProperties("srp-identity", Duration.ofMinutes(15), Duration.ofDays(7), "", "");
        authService = new AuthService(users, passwordEncoder, jwtEncoder, jwtDecoder, redis, props, outbox, grants, false, maMoi);
        moTuDo = new AuthService(users, passwordEncoder, jwtEncoder, jwtDecoder, redis, props, outbox, grants, true, maMoi);
        when(passwordEncoder.encode(any())).thenReturn("$2a$hash");
        when(users.save(any(AppUser.class))).thenAnswer(i -> i.getArgument(0));
    }

    private UserRegisteredEvent suKien() {
        ArgumentCaptor<UserRegisteredEvent> c = ArgumentCaptor.forClass(UserRegisteredEvent.class);
        verify(outbox).record(c.capture());
        return c.getValue();
    }

    private static final java.time.LocalDate DOB = java.time.LocalDate.of(2010, 1, 1);

    @Test
    @DisplayName("co ma moi -> khong can CCCD/can ho/gioi tinh, event mang inviteCode + ngaySinh")
    void registerWithInviteCode() {
        authService.register(new RegisterRequest("be01", "matkhau123", "Nguyen Van Be", null,
                null, null, null, null, "ABCD2345EF", DOB));

        UserRegisteredEvent e = suKien();
        assertThat(e.inviteCode()).isEqualTo("ABCD2345EF");
        assertThat(e.ngaySinh()).isEqualTo("2010-01-01");
        assertThat(e.idCard()).isNull();
    }

    @Test
    @DisplayName("co ma moi ma van gui CCCD/can ho -> event KHONG mang cac truong ho so")
    void inviteDropsProfileFields() {
        authService.register(new RegisterRequest("be01", "matkhau123", "Nguyen Van Be", null,
                "012345678901", "A1-999", "A1", "MALE", "ABCD2345EF", DOB));

        UserRegisteredEvent e = suKien();
        assertThat(e.idCard()).isNull();
        assertThat(e.apartmentCode()).isNull();
        assertThat(e.block()).isNull();
        assertThat(e.gender()).isNull();
    }

    @Test
    @DisplayName("co ma moi ma thieu ngay sinh -> 400")
    void inviteRequiresDob() {
        assertThatThrownBy(() -> authService.register(new RegisterRequest("be01", "matkhau123", "Nguyen Van Be", null,
                null, null, null, null, "ABCD2345EF", null)))
                .isInstanceOf(ApiException.class)
                .extracting(t -> ((ApiException) t).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        verify(users, never()).save(any());
    }

    @Test
    @DisplayName("khong ma moi, co dang ky tu do tat (mac dinh) -> 403")
    void registerWithoutInviteForbiddenByDefault() {
        assertThatThrownBy(() -> authService.register(new RegisterRequest("cudan01", "matkhau123", "Nguyen Van A", null,
                "012345678901", "A1-101", "A1", "MALE", null, null)))
                .isInstanceOf(ApiException.class)
                .extracting(t -> ((ApiException) t).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(users, never()).save(any());
    }

    @Test
    @DisplayName("dang ky tu do bat, khong ma moi va thieu CCCD -> 400 nhu luat cu")
    void registerWithoutInviteRequiresProfile() {
        assertThatThrownBy(() -> moTuDo.register(new RegisterRequest("be01", "matkhau123", "Nguyen Van Be", null,
                null, "A1-101", "A1", "MALE", null, null)))
                .isInstanceOf(ApiException.class)
                .extracting(t -> ((ApiException) t).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        verify(users, never()).save(any());
    }

    @Test
    @DisplayName("dang ky tu do bat, khong ma moi, du truong -> event cu, inviteCode null")
    void registerWithoutInviteKeepsOldEvent() {
        moTuDo.register(new RegisterRequest("cudan01", "matkhau123", "Nguyen Van A", "a@srp.local",
                "012345678901", "A1-101", "A1", "MALE", null, null));

        UserRegisteredEvent e = suKien();
        assertThat(e.inviteCode()).isNull();
        assertThat(e.ngaySinh()).isNull();
        assertThat(e.idCard()).isEqualTo("012345678901");
        assertThat(e.apartmentCode()).isEqualTo("A1-101");
    }

    @Test
    @DisplayName("dang ky voi mat khau trung username -> 400, khong luu")
    void registerPolicy() {
        assertThatThrownBy(() -> authService.register(new RegisterRequest("be012345", "BE012345", "Nguyen Van Be", null,
                null, null, null, null, "ABCD2345EF", DOB)))
                .isInstanceOf(ApiException.class)
                .hasMessage("Mật khẩu không được trùng tên đăng nhập");
        verify(users, org.mockito.Mockito.never()).save(any());
    }

    @Test
    @DisplayName("ma moi/ngay sinh sai -> loi ngay, KHONG luu tai khoan, KHONG phat event")
    void inviteRejectedDoesNotSaveAccount() {
        org.mockito.Mockito.doThrow(new ApiException(HttpStatus.BAD_REQUEST, "ma moi hoac ngay sinh khong dung"))
                .when(maMoi).kiemTra("ABCD2345EF", DOB);

        assertThatThrownBy(() -> authService.register(new RegisterRequest("be01", "matkhau123", "Nguyen Van Be", null,
                null, null, null, null, "ABCD2345EF", DOB)))
                .isInstanceOf(ApiException.class)
                .hasMessage("ma moi hoac ngay sinh khong dung");
        verify(users, never()).save(any());
        verify(outbox, never()).record(any());
    }

    @Test
    @DisplayName("co ma moi -> hoi residence truoc khi luu; khong ma moi -> khong hoi")
    void inviteCheckedBeforeSave() {
        authService.register(new RegisterRequest("be01", "matkhau123", "Nguyen Van Be", null,
                null, null, null, null, "ABCD2345EF", DOB));
        org.mockito.InOrder thuTu = org.mockito.Mockito.inOrder(maMoi, users);
        thuTu.verify(maMoi).kiemTra("ABCD2345EF", DOB);
        thuTu.verify(users).save(any());

        moTuDo.register(new RegisterRequest("cudan01", "matkhau123", "Nguyen Van A", null,
                "012345678901", "A1-101", "A1", "MALE", null, null));
        org.mockito.Mockito.verifyNoMoreInteractions(maMoi);
    }
}
