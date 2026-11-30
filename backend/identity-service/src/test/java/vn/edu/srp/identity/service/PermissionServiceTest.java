package vn.edu.srp.identity.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import vn.edu.srp.identity.dto.PermissionInfo;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.identity.exception.ApiException;
import vn.edu.srp.identity.entity.AppUser;
import vn.edu.srp.identity.repository.AppUserRepository;
import vn.edu.srp.identity.entity.Permission;
import vn.edu.srp.identity.entity.UserPermission;
import vn.edu.srp.identity.repository.UserPermissionRepository;

/**
 * Phan quyen chi tiet: ADMIN cap them quyen cho bao ve / ban quan ly.
 *
 * <p>Trong tam: chi cap duoc quyen ma vai tro hien tai cua tai khoan duoc phep nhan, va
 * quyen da cap nhung khong con hop le (do doi vai tro) bi loai khi doc.
 */
@ExtendWith(MockitoExtension.class)
class PermissionServiceTest {

    @Mock AppUserRepository users;
    @Mock UserPermissionRepository grants;
    @InjectMocks PermissionService service;

    private static final UUID ADMIN_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Test
    @DisplayName("danh muc tra du 7 quyen, kem nhan, mo ta va vai tro duoc nhan")
    void catalog() {
        List<PermissionInfo> catalog = service.catalog();

        assertThat(catalog).extracting(PermissionInfo::code).containsExactly(
                "REQUEST_MANAGE", "NOTIFICATION_SEND", "PATROL_CONFIG", "DOOR_CONTROL",
                "CAMERA_MANAGE", "INCIDENT_HANDLE", "PARCEL_HANDLE");
        assertThat(catalog).allSatisfy(p -> {
            assertThat(p.label()).isNotBlank();
            assertThat(p.description()).isNotBlank();
        });
        PermissionInfo door = catalog.stream().filter(p -> p.code().equals("DOOR_CONTROL")).findFirst().orElseThrow();
        assertThat(door.label()).isEqualTo("Mở cửa từ xa");
        assertThat(door.grantableTo()).containsExactly("MANAGER");
        PermissionInfo patrol = catalog.stream().filter(p -> p.code().equals("PATROL_CONFIG")).findFirst().orElseThrow();
        assertThat(patrol.grantableTo()).containsExactly("MANAGER", "SECURITY");
    }

    @Test
    @DisplayName("GET quyen cua user -> chi quyen con hieu luc voi vai tro hien tai")
    void getFiltersByCurrentRole() {
        AppUser baoVe = new AppUser("baove01", "h", "Bao Ve", null, Set.of("SECURITY"));
        when(users.findById(baoVe.getId())).thenReturn(Optional.of(baoVe));
        // DOOR_CONTROL chi cap cho MANAGER — ban ghi con sot lai tu luc user con la MANAGER.
        when(grants.findByUserId(baoVe.getId())).thenReturn(List.of(
                new UserPermission(baoVe.getId(), "DOOR_CONTROL", ADMIN_ID),
                new UserPermission(baoVe.getId(), "REQUEST_MANAGE", ADMIN_ID)));

        var r = service.get(baoVe.getId());

        assertThat(r.userId()).isEqualTo(baoVe.getId());
        assertThat(r.roles()).containsExactly("SECURITY");
        assertThat(r.permissions()).containsExactly("REQUEST_MANAGE");
    }

    @Test
    @DisplayName("PUT thay toan bo tap quyen: xoa quyen bo di, them quyen moi, ghi granted_by")
    @SuppressWarnings("unchecked")
    void replace() {
        AppUser baoVe = new AppUser("baove01", "h", "Bao Ve", null, Set.of("SECURITY"));
        UserPermission cu = new UserPermission(baoVe.getId(), "PATROL_CONFIG", ADMIN_ID);
        UserPermission giuLai = new UserPermission(baoVe.getId(), "REQUEST_MANAGE", ADMIN_ID);
        when(users.findById(baoVe.getId())).thenReturn(Optional.of(baoVe));
        when(grants.findByUserId(baoVe.getId())).thenReturn(List.of(cu, giuLai));

        UUID caller = UUID.randomUUID();
        var r = service.replace(baoVe.getId(), List.of("REQUEST_MANAGE", "NOTIFICATION_SEND"), caller);

        ArgumentCaptor<Collection<UserPermission>> removed = ArgumentCaptor.forClass(Collection.class);
        verify(grants).deleteAll(removed.capture());
        assertThat(removed.getValue()).containsExactly(cu);

        ArgumentCaptor<Collection<UserPermission>> added = ArgumentCaptor.forClass(Collection.class);
        verify(grants).saveAll(added.capture());
        assertThat(added.getValue()).singleElement().satisfies(p -> {
            assertThat(p.getPermissionCode()).isEqualTo("NOTIFICATION_SEND");
            assertThat(p.getUserId()).isEqualTo(baoVe.getId());
            assertThat(p.getGrantedBy()).isEqualTo(caller);
        });
        assertThat(r.permissions()).containsExactly("REQUEST_MANAGE", "NOTIFICATION_SEND");
    }

    @Test
    @DisplayName("PUT danh sach rong -> xoa het quyen bo sung")
    @SuppressWarnings("unchecked")
    void replaceWithEmpty() {
        AppUser baoVe = new AppUser("baove01", "h", "Bao Ve", null, Set.of("SECURITY"));
        UserPermission cu = new UserPermission(baoVe.getId(), "REQUEST_MANAGE", ADMIN_ID);
        when(users.findById(baoVe.getId())).thenReturn(Optional.of(baoVe));
        when(grants.findByUserId(baoVe.getId())).thenReturn(List.of(cu));

        var r = service.replace(baoVe.getId(), List.of(), ADMIN_ID);

        ArgumentCaptor<Collection<UserPermission>> removed = ArgumentCaptor.forClass(Collection.class);
        verify(grants).deleteAll(removed.capture());
        assertThat(removed.getValue()).containsExactly(cu);
        assertThat(r.permissions()).isEmpty();
    }

    @Test
    @DisplayName("ma quyen la -> 400, khong ghi gi")
    void unknownCode() {
        AppUser baoVe = new AppUser("baove01", "h", "Bao Ve", null, Set.of("SECURITY"));
        when(users.findById(baoVe.getId())).thenReturn(Optional.of(baoVe));

        assertThatThrownBy(() -> service.replace(baoVe.getId(), List.of("SIEU_QUYEN"), ADMIN_ID))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("SIEU_QUYEN")
                .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        verify(grants, never()).saveAll(any());
        verify(grants, never()).deleteAll(any());
    }

    @Test
    @DisplayName("cap DOOR_CONTROL cho bao ve (chi cap cho MANAGER) -> 400")
    void notGrantableToSecurity() {
        AppUser baoVe = new AppUser("baove01", "h", "Bao Ve", null, Set.of("SECURITY"));
        when(users.findById(baoVe.getId())).thenReturn(Optional.of(baoVe));

        assertThatThrownBy(() -> service.replace(baoVe.getId(), List.of("DOOR_CONTROL"), ADMIN_ID))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("DOOR_CONTROL")
                .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        verify(grants, never()).saveAll(any());
    }

    @Test
    @DisplayName("cu dan khong nhan duoc quyen nao -> 400 voi moi ma")
    void residentGetsNothing() {
        AppUser cuDan = new AppUser("cudan01", "h", "Cu Dan", null, Set.of("RESIDENT"));
        when(users.findById(cuDan.getId())).thenReturn(Optional.of(cuDan));

        for (Permission p : Permission.values()) {
            assertThatThrownBy(() -> service.replace(cuDan.getId(), List.of(p.name()), ADMIN_ID))
                    .isInstanceOf(ApiException.class)
                    .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        }
        verify(grants, never()).saveAll(any());
    }

    @Test
    @DisplayName("user co hai vai tro MANAGER+SECURITY -> nhan duoc quyen cua ca hai phia")
    void multiRole() {
        AppUser u = new AppUser("kiemnhiem", "h", "Kiem Nhiem", null, Set.of("MANAGER", "SECURITY"));
        when(users.findById(u.getId())).thenReturn(Optional.of(u));
        when(grants.findByUserId(u.getId())).thenReturn(List.of());

        var r = service.replace(u.getId(), List.of("DOOR_CONTROL", "REQUEST_MANAGE"), ADMIN_ID);

        assertThat(r.permissions()).containsExactly("REQUEST_MANAGE", "DOOR_CONTROL");
    }

    @Test
    @DisplayName("user khong ton tai -> 404")
    void notFound() {
        UUID id = UUID.randomUUID();
        when(users.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.replace(id, List.of(), ADMIN_ID))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThatThrownBy(() -> service.get(id))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
