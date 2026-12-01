package vn.edu.srp.identity.service;

import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.web.Paging;
import vn.edu.srp.common.web.PageResponse;
import vn.edu.srp.identity.dto.AiQuotaRequest;
import vn.edu.srp.identity.dto.CreateUserRequest;
import vn.edu.srp.identity.dto.UpdateUserRequest;
import vn.edu.srp.identity.dto.StaffMember;
import vn.edu.srp.identity.dto.UserResponse;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import vn.edu.srp.identity.exception.ApiException;
import vn.edu.srp.identity.entity.AppUser;
import vn.edu.srp.identity.repository.AppUserRepository;
import vn.edu.srp.identity.util.PasswordPolicy;
import vn.edu.srp.identity.entity.Permission;
import vn.edu.srp.identity.event.UserEmailChangedEvent;
import vn.edu.srp.identity.entity.UserPermission;
import vn.edu.srp.identity.repository.UserPermissionRepository;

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
    private static final Set<String> VALID_ROLES = Set.of("ADMIN", "MANAGER", "SECURITY", "RESIDENT");

    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final vn.edu.srp.common.outbox.OutboxRecorder outbox;
    private final UserPermissionRepository grants;
    private final AuthService authService;

    UserService(AppUserRepository users, PasswordEncoder passwordEncoder,
                vn.edu.srp.common.outbox.OutboxRecorder outbox, UserPermissionRepository grants,
                AuthService authService) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.outbox = outbox;
        this.grants = grants;
        this.authService = authService;
    }

    @Transactional(readOnly = true)
    public PageResponse<UserResponse> list(Integer page, Integer size) {
        var result = users.findAllBy(Paging.read(page, size, Sort.by(Sort.Direction.DESC, "createdAt")));
        // Nap quyen cho ca trang trong MOT truy van roi nhom theo user.
        java.util.Map<UUID, List<String>> codesByUser = new java.util.HashMap<>();
        grants.findByUserIdIn(result.getContent().stream().map(AppUser::getId).toList())
                .forEach(g -> codesByUser.computeIfAbsent(g.getUserId(), k -> new java.util.ArrayList<>())
                        .add(g.getPermissionCode()));
        return PageResponse.from(result,
                u -> toResponse(u, codesByUser.getOrDefault(u.getId(), List.of())));
    }

    private static final Set<String> STAFF_ROLES = Set.of("MANAGER", "SECURITY");

    /** P0-1b: nhan vien dang bat co MANAGER/SECURITY, sap theo ho ten (tieng Viet) roi username. */
    @Transactional(readOnly = true)
    public List<StaffMember> listStaff() {
        java.text.Collator vi = java.text.Collator.getInstance(java.util.Locale.forLanguageTag("vi"));
        return users.findStaff(STAFF_ROLES).stream()
                .map(u -> new StaffMember(u.getId(), u.getUsername(),
                        u.getFullName() == null || u.getFullName().isBlank() ? null : u.getFullName(),
                        u.getRoles().stream().sorted().toList()))
                .sorted(java.util.Comparator
                        .comparing((StaffMember s) -> s.fullName() != null ? s.fullName() : s.username(), vi)
                        .thenComparing(StaffMember::username))
                .toList();
    }

    @Transactional
    public UserResponse create(CreateUserRequest req) {
        Set<String> roles = validateRoles(req.roles());
        PasswordPolicy.validate(req.username(), req.password());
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
        
        return toResponse(user, storedCodes(user));
    }

    /**
     * Tai khoan RESIDENT cho mot ho so cu dan da co (ban quan ly tao). KHONG phat
     * UserRegisteredEvent: residence tu gan userId vao ho so ngay sau khi nhan ket qua, phat
     * them su kien thi listener se tao them mot ho so trung CCCD.
     */
    @Transactional
    public vn.edu.srp.identity.dto.TaiKhoanCuDanResponse taoTaiKhoanCuDan(
            vn.edu.srp.identity.dto.TaoTaiKhoanCuDanRequest req) {
        PasswordPolicy.validate(req.username(), req.password());
        if (users.existsByUsername(req.username())) {
            throw new ApiException(HttpStatus.CONFLICT, "username da ton tai");
        }
        String email = req.email() == null || req.email().isBlank() ? null : req.email().trim();
        if (email != null && users.existsByEmail(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "email da ton tai");
        }
        AppUser user = users.save(new AppUser(req.username(), passwordEncoder.encode(req.password()),
                req.fullName(), email, Set.of("RESIDENT")));
        return new vn.edu.srp.identity.dto.TaiKhoanCuDanResponse(user.getId(), user.getUsername());
    }

    @Transactional
    public UserResponse update(UUID id, UpdateUserRequest req, UUID callerId) {
        AppUser user = users.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay tai khoan"));

        if (req.fullName() != null) {
            user.setFullName(req.fullName());
        }
        if (req.email() != null) {
            String email = EmailSync.normalize(req.email());
            if (email != null && !email.equals(user.getEmail()) && users.existsByEmail(email)) {
                throw new ApiException(HttpStatus.CONFLICT, "email da ton tai");
            }
            // Doi that -> ghi UserEmailChangedEvent de residence chep sang ho so cu dan.
            EmailSync.apply(user, email, outbox);
        }
        if (req.password() != null) {
            PasswordPolicy.validate(user.getUsername(), req.password());
            user.setPasswordHash(passwordEncoder.encode(req.password()));
        }

        // Hai thao tac duoi day co the tu khoa chinh minh ra ngoai he thong, nen kiem tra
        // TRUOC khi ghi. Thu tu quan trong: doi vai tro roi moi doi trang thai thi buoc
        // dem admin phia sau se dem tren du lieu da bi sua mot nua.
        boolean losesAdminRole = req.roles() != null && !validateRoles(req.roles()).contains("ADMIN");
        boolean isDisabling = Boolean.FALSE.equals(req.enabled());
        if ((losesAdminRole || isDisabling) && user.getRoles().contains("ADMIN") && user.isEnabled()) {
            blockIfLastAdmin(user);
        }

        if (req.roles() != null) {
            user.setRoles(validateRoles(req.roles()));
        }
        if (req.enabled() != null) {
            if (!req.enabled() && user.getId().equals(callerId)) {
                throw new ApiException(HttpStatus.CONFLICT, "khong the tu khoa tai khoan cua chinh minh");
            }
            user.setEnabled(req.enabled());
        }
        // Khoa tai khoan hoac quan tri dat lai mat khau: dong moi phien dang nhap dang mo.
        // Access token con song toi da 15 phut; refresh token bi xoa nen khong gia han duoc.
        if (Boolean.FALSE.equals(req.enabled()) || req.password() != null) {
            authService.revokeAllRefreshTokens(user.getId());
        }
        return toResponse(user, storedCodes(user));
    }

    @Transactional(readOnly = true)
    public UserResponse get(UUID id) {
        AppUser user = users.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay tai khoan"));
        return toResponse(user, storedCodes(user));
    }

    @Transactional
    public void setAiEnabled(UUID id, boolean enabled) {
        AppUser user = users.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay tai khoan"));
        user.setAiAgentEnabled(enabled);
    }

    @Transactional
    public UserResponse setAiQuota(UUID id, AiQuotaRequest req) {
        AppUser user = users.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay tai khoan"));
        if (!hanMucHopLe(req.aiDailyMessageLimit()) || !hanMucHopLe(req.aiDailyTokenLimit())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Hạn mức phải là số nguyên dương, không quá 1.000.000.000, hoặc để trống.");
        }
        user.setAiQuota(req.aiDailyMessageLimit(), req.aiDailyTokenLimit());
        return toResponse(user, storedCodes(user));
    }

    private static boolean hanMucHopLe(Integer v) {
        return v == null || (v >= 1 && v <= 1_000_000_000);
    }

    @Transactional
    public void delete(UUID id, UUID callerId) {
        AppUser user = users.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay tai khoan"));
        if (user.getId().equals(callerId)) {
            throw new ApiException(HttpStatus.CONFLICT, "khong the tu xoa tai khoan cua chinh minh");
        }
        if (user.getRoles().contains("ADMIN") && user.isEnabled()) {
            blockIfLastAdmin(user);
        }
        users.delete(user);
    }

    private void blockIfLastAdmin(AppUser user) {
        if (users.countActiveAdmins(user.getId()) == 0) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "day la quan tri vien duy nhat con hoat dong — tao admin khac truoc da");
        }
    }

    private static Set<String> validateRoles(List<String> roles) {
        Set<String> result = new LinkedHashSet<>(roles);
        for (String r : result) {
            if (!VALID_ROLES.contains(r)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "vai tro khong hop le: " + r);
            }
        }
        if (result.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "tai khoan phai co it nhat mot vai tro");
        }
        return result;
    }

    private List<String> storedCodes(AppUser u) {
        return grants.findByUserId(u.getId()).stream().map(UserPermission::getPermissionCode).toList();
    }

    /** Quyen da luu nhung khong con hop le voi vai tro hien tai chi bi LOC, khong bi xoa. */
    private static UserResponse toResponse(AppUser u, List<String> storedCodes) {
        return new UserResponse(u.getId(), u.getUsername(), u.getFullName(), u.getEmail(),
                List.copyOf(u.getRoles()), u.isEnabled(), u.getCreatedAt(),
                Permission.effective(storedCodes, u.getRoles()),
                u.isAiAgentEnabled(), u.getAiDailyMessageLimit(), u.getAiDailyTokenLimit());
    }
}
