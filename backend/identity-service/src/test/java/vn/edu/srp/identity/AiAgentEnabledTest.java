package vn.edu.srp.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import vn.edu.srp.identity.dto.AiQuotaRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import vn.edu.srp.identity.dto.UpdateUserRequest;
import vn.edu.srp.identity.dto.UserResponse;
import vn.edu.srp.identity.exception.ApiException;
import vn.edu.srp.identity.entity.AppUser;
import vn.edu.srp.identity.repository.AppUserRepository;
import vn.edu.srp.identity.repository.UserPermissionRepository;
import vn.edu.srp.identity.service.UserService;

@ExtendWith(MockitoExtension.class)
class AiAgentEnabledTest {

    @Mock AppUserRepository users;
    @Mock PasswordEncoder passwordEncoder;
    @Mock vn.edu.srp.common.outbox.OutboxRecorder outbox;
    @Mock UserPermissionRepository grants;
    @InjectMocks UserService userService;

    private AppUser nguoiDung() {
        AppUser u = new AppUser("cudan01", "hash", "Nguyen Van A", "a@srp.local", Set.of("RESIDENT"));
        when(users.findById(u.getId())).thenReturn(Optional.of(u));
        return u;
    }

    private static UpdateUserRequest capNhat() {
        return new UpdateUserRequest(null, null, null, null, null);
    }

    @Test
    @DisplayName("tai khoan moi mac dinh duoc dung tro ly AI, khong co han muc ghi de")
    void macDinhBat() {
        AppUser u = nguoiDung();
        assertThat(u.isAiAgentEnabled()).isTrue();
        UserResponse r = userService.update(u.getId(), capNhat(), null);
        assertThat(r.aiAgentEnabled()).isTrue();
        assertThat(r.aiDailyMessageLimit()).isNull();
        assertThat(r.aiDailyTokenLimit()).isNull();
    }

    @Test
    @DisplayName("lock/unlock doi co aiAgentEnabled")
    void khoaVaMo() {
        AppUser u = nguoiDung();
        userService.setAiEnabled(u.getId(), false);
        assertThat(u.isAiAgentEnabled()).isFalse();
        userService.setAiEnabled(u.getId(), true);
        assertThat(u.isAiAgentEnabled()).isTrue();
    }

    @Test
    @DisplayName("PATCH khong con doi co aiAgentEnabled")
    void patchKhongDoiCo() {
        AppUser u = nguoiDung();
        userService.setAiEnabled(u.getId(), false);
        assertThat(userService.update(u.getId(), capNhat(), null).aiAgentEnabled()).isFalse();
    }

    @Test
    @DisplayName("dat va xoa (null) han muc")
    void datVaXoaHanMuc() {
        AppUser u = nguoiDung();
        UserResponse r = userService.setAiQuota(u.getId(), new AiQuotaRequest(30, 80000));
        assertThat(r.aiDailyMessageLimit()).isEqualTo(30);
        assertThat(r.aiDailyTokenLimit()).isEqualTo(80000);
        r = userService.setAiQuota(u.getId(), new AiQuotaRequest(null, null));
        assertThat(r.aiDailyMessageLimit()).isNull();
        assertThat(u.getAiDailyTokenLimit()).isNull();
    }

    @Test
    @DisplayName("han muc < 1 hoac > 1 ty tra 400 va khong ghi")
    void hanMucKhongHopLe() {
        AppUser u = nguoiDung();
        for (AiQuotaRequest bad : new AiQuotaRequest[] {
                new AiQuotaRequest(0, null), new AiQuotaRequest(null, -5), new AiQuotaRequest(10, 0),
                new AiQuotaRequest(1_000_000_001, null), new AiQuotaRequest(null, 2_000_000_000)}) {
            assertThatThrownBy(() -> userService.setAiQuota(u.getId(), bad))
                    .isInstanceOfSatisfying(ApiException.class,
                            e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        }
        assertThat(u.getAiDailyMessageLimit()).isNull();
    }

    @Test
    @DisplayName("GET /users/{id} tra ban ghi, khong co thi 404")
    void layMotTaiKhoan() {
        AppUser u = nguoiDung();
        assertThat(userService.get(u.getId()).username()).isEqualTo("cudan01");
        UUID none = UUID.randomUUID();
        when(users.findById(none)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> userService.get(none))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> userService.setAiEnabled(none, false)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> userService.setAiQuota(none, new AiQuotaRequest(1, 1)))
                .isInstanceOf(ApiException.class);
    }
}
