package vn.edu.srp.identity;

import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.web.Paging;
import vn.edu.srp.common.web.PageResponse;
import vn.edu.srp.identity.dto.CreateUserRequest;
import vn.edu.srp.identity.dto.UpdateUserRequest;
import vn.edu.srp.identity.dto.UserResponse;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Quan tri tai khoan (muc 9.2) — chi ADMIN goi duoc, gateway da chan o
 * {@code /api/v1/identity/**}. Dich vu nay KHONG tu kiem tra vai tro nguoi goi, dung
 * nguyen tac xac thuc mot lan tai bien.
 *
 * <p>Nhung no VAN can biet nguoi goi la ai (qua header {@code X-User-Id} do gateway
 * chuyen xuong) de chan hai tinh huong tu ban vao chan o duoi.
 */
@Service
public class UserService {

    /** Bon vai tro co dinh, khop bang `identity.role` trong V2__auth.sql. */
    private static final Set<String> VAI_TRO_HOP_LE = Set.of("ADMIN", "MANAGER", "SECURITY", "RESIDENT");

    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final vn.edu.srp.common.outbox.OutboxRecorder outbox;

    UserService(AppUserRepository users, PasswordEncoder passwordEncoder, vn.edu.srp.common.outbox.OutboxRecorder outbox) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.outbox = outbox;
    }

    @Transactional(readOnly = true)
    public PageResponse<UserResponse> list(Integer page, Integer size) {
        return PageResponse.from(
                users.findAllBy(Paging.read(page, size, Sort.by(Sort.Direction.DESC, "createdAt"))),
                UserService::toResponse);
    }

    @Transactional
    public UserResponse create(CreateUserRequest req) {
        Set<String> roles = kiemTraVaiTro(req.roles());
        if (users.existsByUsername(req.username())) {
            throw new ApiException(HttpStatus.CONFLICT, "username da ton tai");
        }
        if (req.email() != null && !req.email().isBlank() && users.existsByEmail(req.email())) {
            throw new ApiException(HttpStatus.CONFLICT, "email da ton tai");
        }
        AppUser user = users.save(new AppUser(
                req.username(),
                passwordEncoder.encode(req.password()),
                req.fullName(),
                req.email() == null || req.email().isBlank() ? null : req.email(),
                roles));
                
        if (roles.contains("RESIDENT")) {
            outbox.record(new vn.edu.srp.common.event.UserRegisteredEvent(
                    user.getId().toString(),
                    user.getFullName(),
                    req.idCard(),
                    req.apartmentCode(),
                    req.block(),
                    req.gender(),
                    user.getEmail()
            ));
        }
        
        return toResponse(user);
    }

    @Transactional
    public UserResponse update(UUID id, UpdateUserRequest req, UUID nguoiGoi) {
        AppUser user = users.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay tai khoan"));

        if (req.fullName() != null) {
            user.setFullName(req.fullName());
        }
        if (req.email() != null) {
            String email = req.email().isBlank() ? null : req.email();
            if (email != null && !email.equals(user.getEmail()) && users.existsByEmail(email)) {
                throw new ApiException(HttpStatus.CONFLICT, "email da ton tai");
            }
            user.setEmail(email);
        }
        if (req.password() != null) {
            user.setPasswordHash(passwordEncoder.encode(req.password()));
        }

        // Hai thao tac duoi day co the tu khoa chinh minh ra ngoai he thong, nen kiem tra
        // TRUOC khi ghi. Thu tu quan trong: doi vai tro roi moi doi trang thai thi buoc
        // dem admin phia sau se dem tren du lieu da bi sua mot nua.
        boolean haVaiTroAdmin = req.roles() != null && !kiemTraVaiTro(req.roles()).contains("ADMIN");
        boolean dangKhoa = Boolean.FALSE.equals(req.enabled());
        if ((haVaiTroAdmin || dangKhoa) && user.getRoles().contains("ADMIN") && user.isEnabled()) {
            chanKhiLaAdminCuoiCung(user);
        }

        if (req.roles() != null) {
            user.setRoles(kiemTraVaiTro(req.roles()));
        }
        if (req.enabled() != null) {
            if (!req.enabled() && user.getId().equals(nguoiGoi)) {
                throw new ApiException(HttpStatus.CONFLICT, "khong the tu khoa tai khoan cua chinh minh");
            }
            user.setEnabled(req.enabled());
        }
        return toResponse(user);
    }

    @Transactional
    public void delete(UUID id, UUID nguoiGoi) {
        AppUser user = users.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay tai khoan"));
        if (user.getId().equals(nguoiGoi)) {
            throw new ApiException(HttpStatus.CONFLICT, "khong the tu xoa tai khoan cua chinh minh");
        }
        if (user.getRoles().contains("ADMIN") && user.isEnabled()) {
            chanKhiLaAdminCuoiCung(user);
        }
        users.delete(user);
    }

    private void chanKhiLaAdminCuoiCung(AppUser user) {
        if (users.demAdminConHoatDong(user.getId()) == 0) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "day la quan tri vien duy nhat con hoat dong — tao admin khac truoc da");
        }
    }

    private static Set<String> kiemTraVaiTro(List<String> roles) {
        Set<String> ketQua = new LinkedHashSet<>(roles);
        for (String r : ketQua) {
            if (!VAI_TRO_HOP_LE.contains(r)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "vai tro khong hop le: " + r);
            }
        }
        if (ketQua.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "tai khoan phai co it nhat mot vai tro");
        }
        return ketQua;
    }

    private static UserResponse toResponse(AppUser u) {
        return new UserResponse(u.getId(), u.getUsername(), u.getFullName(), u.getEmail(),
                List.copyOf(u.getRoles()), u.isEnabled(), u.getCreatedAt());
    }
}
