package vn.edu.srp.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import vn.edu.srp.identity.dto.UpdateUserRequest;
import vn.edu.srp.identity.dto.UserResponse;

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

    private static UpdateUserRequest capNhat(Boolean ai) {
        return new UpdateUserRequest(null, null, null, null, null, ai);
    }

    @Test
    @DisplayName("tai khoan moi mac dinh duoc dung tro ly AI")
    void macDinhBat() {
        AppUser u = nguoiDung();
        assertThat(u.isAiAgentEnabled()).isTrue();
        UserResponse r = userService.update(u.getId(), capNhat(null), null);
        assertThat(r.aiAgentEnabled()).isTrue();
    }

    @Test
    @DisplayName("PATCH aiAgentEnabled=false khoa, null giu nguyen")
    void patchKhoaVaGiuNguyen() {
        AppUser u = nguoiDung();
        assertThat(userService.update(u.getId(), capNhat(false), null).aiAgentEnabled()).isFalse();
        assertThat(u.isAiAgentEnabled()).isFalse();
        assertThat(userService.update(u.getId(), capNhat(null), null).aiAgentEnabled()).isFalse();
        assertThat(u.isAiAgentEnabled()).isFalse();
        assertThat(userService.update(u.getId(), capNhat(true), null).aiAgentEnabled()).isTrue();
    }
}
