package vn.edu.srp.identity.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import vn.edu.srp.identity.dto.CreateUserRequest;
import vn.edu.srp.identity.dto.UpdateUserRequest;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.identity.exception.ApiException;
import vn.edu.srp.identity.entity.AppUser;
import vn.edu.srp.identity.repository.AppUserRepository;
import vn.edu.srp.identity.dto.StaffMember;
import vn.edu.srp.identity.entity.UserPermission;
import vn.edu.srp.identity.repository.UserPermissionRepository;

/**
 * Kiem thu phan NGHIEP VU cua quan tri tai khoan.
 *
 * <p>Trong tam la nhung rang buoc khong the suy ra tu kieu du lieu: khong ai duoc tu khoa
 * chinh minh, va he thong khong bao gio duoc phep het sach quan tri vien — hai loi nay
 * neu lot ra ban chinh thuc thi phai vao sua thang database moi cuu duoc.
 */
@ExtendWith(MockitoExtension.class)
public class UserServiceTest {

    @Mock
    AppUserRepository users;

    @Mock
    PasswordEncoder passwordEncoder;

    @Mock
    vn.edu.srp.common.outbox.OutboxRecorder outbox;

    @Mock
    UserPermissionRepository grants;

    @Mock
    AuthService authService;

    @InjectMocks
    UserService userService;

    private AppUser admin;
    private AppUser resident;

    @BeforeEach
    void setUp() {
        admin = new AppUser("admin", "hash", "Quan tri", "admin@srp.local", Set.of("ADMIN"));
        resident = new AppUser("cudan01", "hash", "Nguyen Van A", "a@srp.local", Set.of("RESIDENT"));
    }

    @Nested
    @DisplayName("Tao tai khoan")
    class CreateAccount {

        @Test
        @DisplayName("bam mat khau truoc khi luu, khong bao gio luu ban ro")
        void hashPassword() {
            when(users.existsByUsername("letan")).thenReturn(false);
            when(passwordEncoder.encode("MatKhau12345")).thenReturn("$2a$10$daBam");
            when(users.save(any(AppUser.class))).thenAnswer(i -> i.getArgument(0));

            userService.create(new CreateUserRequest(
                    "letan", "MatKhau12345", "Le Tan", "letan@srp.local", List.of("MANAGER"), null, null, null, null));

            verify(passwordEncoder).encode("MatKhau12345");
        }

        @Test
        @DisplayName("username da ton tai -> 409")
        void duplicateUsername() {
            when(users.existsByUsername("admin")).thenReturn(true);

            assertThatThrownBy(() -> userService.create(new CreateUserRequest(
                    "admin", "MatKhau12345", "Ke gia mao", null, List.of("ADMIN"), null, null, null, null)))
                    .isInstanceOf(ApiException.class)
                    .hasMessage("username da ton tai");

            verify(users, never()).save(any());
        }

        @Test
        @DisplayName("vai tro ngoai bon ma da chot -> 400, chan truoc khi cham database")
        void invalidRole() {
            assertThatThrownBy(() -> userService.create(new CreateUserRequest(
                    "x", "MatKhau12345", "X", null, List.of("SIEU_NHAN"), null, null, null, null)))
                    .isInstanceOf(ApiException.class)
                    .hasMessageContaining("vai tro khong hop le");

            verify(users, never()).existsByUsername(anyString());
        }

        @Test
        @DisplayName("email rong luu thanh null de khong dung rang buoc UNIQUE")
        void emailBlankToNull() {
            when(users.existsByUsername("x")).thenReturn(false);
            when(passwordEncoder.encode(anyString())).thenReturn("hash");
            when(users.save(any(AppUser.class))).thenAnswer(i -> i.getArgument(0));

            var result = userService.create(new CreateUserRequest(
                    "x", "MatKhau12345", "X", "   ", List.of("RESIDENT"), null, null, null, null));

            assertThat(result.email()).isNull();
        }
    }

    @Nested
    @DisplayName("Chan tu khoa minh ra ngoai he thong")
    class BlockSelfLockout {

        @Test
        @DisplayName("quan tri vien tu khoa chinh minh -> 409")
        void selfDisable() {
            when(users.findById(admin.getId())).thenReturn(Optional.of(admin));
            when(users.countActiveAdmins(admin.getId())).thenReturn(1L); // con admin khac

            assertThatThrownBy(() -> userService.update(
                    admin.getId(), disableRequest(), admin.getId()))
                    .isInstanceOf(ApiException.class)
                    .hasMessage("khong the tu khoa tai khoan cua chinh minh");

            assertThat(admin.isEnabled()).isTrue();
        }

        @Test
        @DisplayName("quan tri vien tu xoa chinh minh -> 409")
        void selfDelete() {
            when(users.findById(admin.getId())).thenReturn(Optional.of(admin));

            assertThatThrownBy(() -> userService.delete(admin.getId(), admin.getId()))
                    .isInstanceOf(ApiException.class)
                    .hasMessage("khong the tu xoa tai khoan cua chinh minh");

            verify(users, never()).delete(any());
        }
    }

    @Nested
    @DisplayName("Chan lam he thong het sach quan tri vien")
    class PreventLastAdminRemoval {

        @Test
        @DisplayName("khoa quan tri vien cuoi cung -> 409")
        void disableLastAdmin() {
            when(users.findById(admin.getId())).thenReturn(Optional.of(admin));
            when(users.countActiveAdmins(admin.getId())).thenReturn(0L);

            assertThatThrownBy(() -> userService.update(admin.getId(), disableRequest(), UUID.randomUUID()))
                    .isInstanceOf(ApiException.class)
                    .hasMessageContaining("quan tri vien duy nhat");
        }

        @Test
        @DisplayName("ha vai tro quan tri vien cuoi cung xuong MANAGER -> 409")
        void demoteLastAdmin() {
            when(users.findById(admin.getId())).thenReturn(Optional.of(admin));
            when(users.countActiveAdmins(admin.getId())).thenReturn(0L);

            assertThatThrownBy(() -> userService.update(admin.getId(),
                    new UpdateUserRequest(null, null, List.of("MANAGER"), null, null), UUID.randomUUID()))
                    .isInstanceOf(ApiException.class)
                    .hasMessageContaining("quan tri vien duy nhat");

            assertThat(admin.getRoles()).containsExactly("ADMIN");
        }

        @Test
        @DisplayName("xoa quan tri vien cuoi cung -> 409")
        void deleteLastAdmin() {
            when(users.findById(admin.getId())).thenReturn(Optional.of(admin));
            when(users.countActiveAdmins(admin.getId())).thenReturn(0L);

            assertThatThrownBy(() -> userService.delete(admin.getId(), UUID.randomUUID()))
                    .isInstanceOf(ApiException.class)
                    .hasMessageContaining("quan tri vien duy nhat");

            verify(users, never()).delete(any());
        }

        @Test
        @DisplayName("con quan tri vien khac dang hoat dong -> cho ha vai tro")
        void allowedWhenOtherAdminRemains() {
            when(users.findById(admin.getId())).thenReturn(Optional.of(admin));
            when(users.countActiveAdmins(admin.getId())).thenReturn(1L);

            var result = userService.update(admin.getId(),
                    new UpdateUserRequest(null, null, List.of("MANAGER"), null, null), UUID.randomUUID());

            assertThat(result.roles()).containsExactly("MANAGER");
        }

        @Test
        @DisplayName("nguoi bi thao tac khong phai admin -> khong dem lam gi")
        void nonAdminNotCounted() {
            when(users.findById(resident.getId())).thenReturn(Optional.of(resident));

            userService.delete(resident.getId(), UUID.randomUUID());

            verify(users, never()).countActiveAdmins(any());
            verify(users).delete(resident);
        }
    }

    @Test
    @DisplayName("khong tim thay tai khoan -> 404")
    void notFound() {
        UUID id = UUID.randomUUID();
        when(users.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.delete(id, UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    private static UpdateUserRequest disableRequest() {
        return new UpdateUserRequest(null, null, null, false, null);
    }

    @Nested
    @DisplayName("Danh sach nhan vien (P0-1b)")
    class ListStaff {

        @Test
        @DisplayName("chi hoi nguoi dung dang bat co MANAGER/SECURITY, sap theo ho ten roi username")
        void filtersAndSorts() {
            AppUser baoVeB = new AppUser("baove02", "h", "Trần Văn B", null, Set.of("SECURITY"));
            AppUser baoVeA = new AppUser("baove01", "h", "Đỗ Văn A", null, Set.of("SECURITY"));
            AppUser quanLy = new AppUser("quanly", "h", "Lê Thị C", null, Set.of("MANAGER"));
            when(users.findStaff(Set.of("MANAGER", "SECURITY"))).thenReturn(List.of(baoVeB, quanLy, baoVeA));

            var staff = userService.listStaff();

            // Collator tieng Viet: Đ dung sau D, truoc E -> "Đỗ" < "Lê" < "Trần".
            assertThat(staff).extracting(vn.edu.srp.identity.dto.StaffMember::username)
                    .containsExactly("baove01", "quanly", "baove02");
            assertThat(staff.get(0).fullName()).isEqualTo("Đỗ Văn A");
            assertThat(staff.get(0).roles()).containsExactly("SECURITY");
        }

        @Test
        @DisplayName("ho ten rong -> sap theo username")
        void blankNameFallsBackToUsername() {
            AppUser x = new AppUser("zeta", "h", "", null, Set.of("SECURITY"));
            AppUser y = new AppUser("alpha", "h", " ", null, Set.of("MANAGER"));
            when(users.findStaff(Set.of("MANAGER", "SECURITY"))).thenReturn(List.of(x, y));

            assertThat(userService.listStaff()).extracting(vn.edu.srp.identity.dto.StaffMember::username)
                    .containsExactly("alpha", "zeta");
        }
    }

    @Nested
    @DisplayName("Quyen bo sung trong UserResponse")
    class Permissions {

        private final UUID adminId = UUID.fromString("00000000-0000-0000-0000-000000000001");

        @Test
        @DisplayName("danh sach -> moi user mang quyen con hieu luc, nap quyen MOT lan cho ca trang")
        void listCarriesEffectivePermissions() {
            AppUser baoVe = new AppUser("baove01", "h", "Bao Ve", null, Set.of("SECURITY"));
            when(users.findAllBy(any())).thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(baoVe, resident)));
            when(grants.findByUserIdIn(any())).thenReturn(List.of(
                    new UserPermission(baoVe.getId(), "REQUEST_MANAGE", adminId),
                    new UserPermission(baoVe.getId(), "DOOR_CONTROL", adminId)));

            var page = userService.list(null, null);

            assertThat(page.items().get(0).permissions()).containsExactly("REQUEST_MANAGE");
            assertThat(page.items().get(1).permissions()).isEmpty();
            verify(grants, org.mockito.Mockito.times(1)).findByUserIdIn(any());
        }

        @Test
        @DisplayName("doi vai tro -> quyen khong con hop le bi loai khoi response (ban ghi giu nguyen)")
        void roleChangeFiltersPermissions() {
            AppUser quanLy = new AppUser("quanly", "h", "Quan Ly", null, Set.of("MANAGER"));
            when(users.findById(quanLy.getId())).thenReturn(Optional.of(quanLy));
            when(grants.findByUserId(quanLy.getId())).thenReturn(List.of(
                    new UserPermission(quanLy.getId(), "DOOR_CONTROL", adminId),
                    new UserPermission(quanLy.getId(), "PATROL_CONFIG", adminId)));

            var result = userService.update(quanLy.getId(),
                    new UpdateUserRequest(null, null, List.of("SECURITY"), null, null), UUID.randomUUID());

            assertThat(result.permissions()).containsExactly("PATROL_CONFIG");
            verify(grants, never()).deleteAll(any());
        }
    }

    @Nested
    @DisplayName("Chinh sach mat khau")
    class PasswordPolicyChecks {

        @Test
        @DisplayName("tao tai khoan voi mat khau khong co so -> 400, khong luu")
        void createPolicy() {
            assertThatThrownBy(() -> userService.create(new CreateUserRequest(
                    "letan", "chiCoChuThoi", "Le Tan", null, List.of("MANAGER"), null, null, null, null)))
                    .isInstanceOf(ApiException.class)
                    .hasMessage("Mật khẩu phải có cả chữ và số");
            verify(users, never()).save(any());
        }

        @Test
        @DisplayName("admin dat lai mat khau trung username -> 400")
        void updatePolicy() {
            AppUser u = new AppUser("cudan0123", "hash", "Nguyen Van B", null, Set.of("RESIDENT"));
            when(users.findById(u.getId())).thenReturn(Optional.of(u));
            assertThatThrownBy(() -> userService.update(u.getId(),
                    new UpdateUserRequest(null, null, null, null, "CuDan0123"), UUID.randomUUID()))
                    .isInstanceOf(ApiException.class)
                    .hasMessage("Mật khẩu không được trùng tên đăng nhập");
            assertThat(u.getPasswordHash()).isEqualTo("hash");
        }
    }

    @Nested
    @DisplayName("Thu hoi phien dang nhap")
    class ThuHoiPhien {

        @Test
        @DisplayName("khoa tai khoan -> thu hoi moi refresh token cua tai khoan do")
        void khoaTaiKhoan() {
            when(users.findById(resident.getId())).thenReturn(Optional.of(resident));

            userService.update(resident.getId(), new UpdateUserRequest(null, null, null, false, null), admin.getId());

            assertThat(resident.isEnabled()).isFalse();
            verify(authService).revokeAllRefreshTokens(resident.getId());
        }

        @Test
        @DisplayName("quan tri dat lai mat khau -> thu hoi moi refresh token")
        void datLaiMatKhau() {
            when(users.findById(resident.getId())).thenReturn(Optional.of(resident));
            when(passwordEncoder.encode("MatKhauMoi@2026")).thenReturn("hash-moi");

            userService.update(resident.getId(), new UpdateUserRequest(null, null, null, null, "MatKhauMoi@2026"), admin.getId());

            verify(authService).revokeAllRefreshTokens(resident.getId());
        }

        @Test
        @DisplayName("chi doi ten hien thi -> khong dong phien dang nhap")
        void doiTenKhongThuHoi() {
            when(users.findById(resident.getId())).thenReturn(Optional.of(resident));

            userService.update(resident.getId(), new UpdateUserRequest("Ten Moi", null, null, null, null), admin.getId());

            verify(authService, never()).revokeAllRefreshTokens(any());
        }
    }

    @Nested
    @DisplayName("Ban quan ly tao tai khoan cho ho so cu dan (qua residence)")
    class TaoTaiKhoanCuDan {

        vn.edu.srp.identity.dto.TaoTaiKhoanCuDanRequest req(String email) {
            return new vn.edu.srp.identity.dto.TaoTaiKhoanCuDanRequest("khoa.nguyen", "MatKhau123", "Nguyen Minh Khoa", email);
        }

        @Test
        @DisplayName("tao tai khoan RESIDENT, KHONG phat UserRegisteredEvent (residence tu gan ho so)")
        void taoRoleResidentKhongPhatSuKien() {
            when(passwordEncoder.encode("MatKhau123")).thenReturn("hash");
            when(users.save(any(AppUser.class))).thenAnswer(i -> i.getArgument(0));

            var kq = userService.taoTaiKhoanCuDan(req("khoa@srp.local"));

            assertThat(kq.username()).isEqualTo("khoa.nguyen");
            org.mockito.ArgumentCaptor<AppUser> u = org.mockito.ArgumentCaptor.forClass(AppUser.class);
            verify(users).save(u.capture());
            assertThat(u.getValue().getRoles()).containsExactly("RESIDENT");
            assertThat(u.getValue().getEmail()).isEqualTo("khoa@srp.local");
            verify(outbox, never()).record(any());
        }

        @Test
        @DisplayName("username da co -> 409, khong luu")
        void trungUsername() {
            when(users.existsByUsername("khoa.nguyen")).thenReturn(true);

            assertThatThrownBy(() -> userService.taoTaiKhoanCuDan(req(null)))
                    .isInstanceOf(ApiException.class)
                    .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.CONFLICT));
            verify(users, never()).save(any());
        }

        @Test
        @DisplayName("mat khau yeu -> 400 theo PasswordPolicy")
        void matKhauYeu() {
            var yeu = new vn.edu.srp.identity.dto.TaoTaiKhoanCuDanRequest("khoa.nguyen", "123", "Nguyen Minh Khoa", null);
            assertThatThrownBy(() -> userService.taoTaiKhoanCuDan(yeu))
                    .isInstanceOf(ApiException.class)
                    .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
            verify(users, never()).save(any());
        }
    }
}
