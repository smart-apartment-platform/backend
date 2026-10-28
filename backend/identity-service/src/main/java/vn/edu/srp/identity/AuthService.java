package vn.edu.srp.identity;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.identity.dto.LoginRequest;
import vn.edu.srp.identity.dto.MeResponse;
import vn.edu.srp.identity.dto.RefreshRequest;
import vn.edu.srp.identity.dto.RegisterRequest;
import vn.edu.srp.identity.dto.RegisterResponse;
import vn.edu.srp.identity.dto.TokenResponse;
import vn.edu.srp.identity.dto.UpdateMeRequest;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class AuthService {

    // Muc 9.2: nguoi tu dang ky la cu dan — chi duoc xem du lieu cua chinh minh.
    private static final String DEFAULT_ROLE = "RESIDENT";

    // Muc 6.5: dung dung ten khoa da chot, api-gateway doc cung tien to nay.
    private static final String REFRESH_KEY_PREFIX = "refresh:";
    private static final String BLACKLIST_KEY_PREFIX = "jwt:blacklist:";

    // Goi P1 #7: 5 lan sai lien tiep -> tam khoa 15 phut.
    static final int MAX_FAILED_LOGINS = 5;
    static final Duration LOCK_DURATION = Duration.ofMinutes(15);
    private static final java.time.format.DateTimeFormatter HH_MM = java.time.format.DateTimeFormatter
            .ofPattern("HH:mm").withZone(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));

    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtEncoder jwtEncoder;
    private final JwtDecoder jwtDecoder;
    private final StringRedisTemplate redis;
    private final JwtProperties jwtProps;
    private final vn.edu.srp.common.outbox.OutboxRecorder outbox;
    private final UserPermissionRepository grants;
    private final SecureRandom random = new SecureRandom();
    private final boolean openRegistration;
    private final java.time.Clock clock;

    AuthService(AppUserRepository users, PasswordEncoder passwordEncoder, JwtEncoder jwtEncoder,
                JwtDecoder jwtDecoder, StringRedisTemplate redis, JwtProperties jwtProps,
                vn.edu.srp.common.outbox.OutboxRecorder outbox, UserPermissionRepository grants) {
        this(users, passwordEncoder, jwtEncoder, jwtDecoder, redis, jwtProps, outbox, grants, false);
    }

    AuthService(AppUserRepository users, PasswordEncoder passwordEncoder, JwtEncoder jwtEncoder,
                JwtDecoder jwtDecoder, StringRedisTemplate redis, JwtProperties jwtProps,
                vn.edu.srp.common.outbox.OutboxRecorder outbox, UserPermissionRepository grants,
                boolean openRegistration) {
        this(users, passwordEncoder, jwtEncoder, jwtDecoder, redis, jwtProps, outbox, grants, openRegistration,
                java.time.Clock.systemUTC());
    }

    @org.springframework.beans.factory.annotation.Autowired
    AuthService(AppUserRepository users, PasswordEncoder passwordEncoder, JwtEncoder jwtEncoder,
                JwtDecoder jwtDecoder, StringRedisTemplate redis, JwtProperties jwtProps,
                vn.edu.srp.common.outbox.OutboxRecorder outbox, UserPermissionRepository grants,
                @org.springframework.beans.factory.annotation.Value("${identity.open-registration:false}") boolean openRegistration,
                java.time.Clock clock) {
        this.openRegistration = openRegistration;
        this.clock = clock;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.jwtEncoder = jwtEncoder;
        this.jwtDecoder = jwtDecoder;
        this.redis = redis;
        this.jwtProps = jwtProps;
        this.outbox = outbox;
        this.grants = grants;
    }

    @Transactional
    public RegisterResponse register(RegisterRequest req) {
        String inviteCode = isBlank(req.inviteCode()) ? null : req.inviteCode().trim();
        if (inviteCode == null) {
            // Dang ky tu do tao ho so ACTIVE o can bat ky (co the mo cua) — chi bat khi cau hinh.
            if (!openRegistration) {
                throw new ApiException(HttpStatus.FORBIDDEN, "chi dang ky duoc bang ma moi cua chu ho");
            }
            if (isBlank(req.idCard()) || isBlank(req.apartmentCode()) || isBlank(req.block()) || isBlank(req.gender())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "thieu CCCD, can ho, toa hoac gioi tinh");
            }
        } else if (req.ngaySinh() == null) {
            // residence doi chieu voi ngay sinh trong so ho truoc khi lien ket.
            throw new ApiException(HttpStatus.BAD_REQUEST, "dang ky bang ma moi can nhap ngay sinh");
        }
        PasswordPolicy.validate(req.username(), req.password());
        if (users.existsByUsername(req.username())) {
            throw new ApiException(HttpStatus.CONFLICT, "username da ton tai");
        }
        if (req.email() != null && users.existsByEmail(req.email())) {
            throw new ApiException(HttpStatus.CONFLICT, "email da ton tai");
        }
        AppUser user = users.save(new AppUser(
                req.username(),
                passwordEncoder.encode(req.password()),
                req.fullName(),
                req.email(),
                Set.of(DEFAULT_ROLE)));
                
        // Co ma moi thi bo qua truong ho so: residence lay ho so tu ma, khong tu event.
        outbox.record(new vn.edu.srp.common.event.UserRegisteredEvent(
                user.getId().toString(),
                user.getFullName(),
                inviteCode == null ? req.idCard() : null,
                inviteCode == null ? req.apartmentCode() : null,
                inviteCode == null ? req.block() : null,
                inviteCode == null ? req.gender() : null,
                user.getEmail(),
                inviteCode,
                inviteCode == null ? null : req.ngaySinh().toString()
        ));
                
        return new RegisterResponse(user.getId(), user.getUsername(), List.copyOf(user.getRoles()));
    }

    /**
     * Goi P1 #7: dang bi tam khoa thi tra 423 KE CA khi mat khau dung (khong thi ke do mat khau
     * cu thu tiep sau khoa). Sai username / tai khoan bi vo hieu -> 401 nhu cu, khong lo gi them.
     *
     * <p>CO Y khong @Transactional: trang thai khoa phai duoc ghi ca khi ngay sau do nem 401/423.
     */
    public TokenResponse login(LoginRequest req) {
        AppUser user = users.findByUsername(req.username())
                .filter(AppUser::isEnabled)
                .orElseThrow(AuthService::badCredentials);
        java.time.Instant now = clock.instant();
        if (user.isLockedAt(now)) {
            throw locked(user.getLockedUntil());
        }
        if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            boolean lockedNow = user.recordFailedLogin(now, MAX_FAILED_LOGINS, LOCK_DURATION);
            users.updateLoginState(user.getId(), user.getFailedLoginCount(), user.getLockedUntil());
            if (lockedNow) {
                throw locked(user.getLockedUntil());
            }
            throw badCredentials().with("remainingAttempts", MAX_FAILED_LOGINS - user.getFailedLoginCount());
        }
        if (user.clearLoginFailures()) {
            users.updateLoginState(user.getId(), 0, null);
        }
        return issueTokenPair(user);
    }

    private static ApiException badCredentials() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "sai tai khoan hoac mat khau");
    }

    private static ApiException locked(java.time.Instant until) {
        return new ApiException(HttpStatus.LOCKED, "Tài khoản tạm khóa do đăng nhập sai nhiều lần. Thử lại sau "
                + HH_MM.format(until) + " hoặc dùng Quên mật khẩu.")
                .with("lockedUntil", until.toString());
    }

    /**
     * Thu hoi MOI refresh token cua mot user (dat lai mat khau). Refresh token chi la khoa
     * {@code refresh:<token>} -> userId nen phai quet; dung SCAN (khong chan Redis nhu KEYS).
     * Access token dang song van dung duoc toi khi het han (toi da 15 phut).
     */
    public void revokeAllRefreshTokens(UUID userId) {
        String target = userId.toString();
        java.util.List<String> keys = new java.util.ArrayList<>();
        try (org.springframework.data.redis.core.Cursor<String> cursor = redis.scan(
                org.springframework.data.redis.core.ScanOptions.scanOptions()
                        .match(REFRESH_KEY_PREFIX + "*").count(500).build())) {
            while (cursor.hasNext()) {
                keys.add(cursor.next());
            }
        }
        if (keys.isEmpty()) {
            return;
        }
        java.util.List<String> owners = redis.opsForValue().multiGet(keys);
        java.util.List<String> mine = new java.util.ArrayList<>();
        for (int i = 0; i < keys.size(); i++) {
            if (owners != null && target.equals(owners.get(i))) {
                mine.add(keys.get(i));
            }
        }
        if (!mine.isEmpty()) {
            redis.delete(mine);
        }
    }

    /** Muc 9.1: refresh token xoay vong — token cu bi xoa ngay, chi dung duoc mot lan. */
    public TokenResponse refresh(RefreshRequest req) {
        String key = REFRESH_KEY_PREFIX + req.refreshToken();
        String userId = redis.opsForValue().get(key);
        if (userId == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "refresh token khong hop le hoac da het han");
        }
        redis.delete(key);
        AppUser user = users.findById(UUID.fromString(userId))
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "nguoi dung khong con ton tai"));
        return issueTokenPair(user);
    }

    /**
     * Muc 9.1: xoa refresh token va dua `jti` cua access token vao blacklist voi TTL
     * bang han con lai — xu ly diem yeu co huu cua JWT (khong thu hoi duoc).
     */
    public void logout(RefreshRequest req, String authorizationHeader) {
        redis.delete(REFRESH_KEY_PREFIX + req.refreshToken());
        if (authorizationHeader == null || !authorizationHeader.startsWith("Bearer ")) {
            return;
        }
        try {
            Jwt jwt = jwtDecoder.decode(authorizationHeader.substring("Bearer ".length()));
            long remainingSeconds = Duration.between(Instant.now(), jwt.getExpiresAt()).getSeconds();
            if (remainingSeconds > 0) {
                redis.opsForValue().set(BLACKLIST_KEY_PREFIX + jwt.getId(), "1", Duration.ofSeconds(remainingSeconds));
            }
        } catch (JwtException e) {
            // Token het han hoac sai chu ky thi khong con gi de thu hoi; dang xuat van
            // coi nhu thanh cong de thao tac nay luon idempotent.
        }
    }

    /**
     * Muc 9.1: gateway da verify JWT tai bien va chuyen claims xuong qua header, nen o
     * day KHONG verify lai. `username` khong nam trong header nen phai doc tu database.
     */
    public MeResponse me(String userId, String rolesHeader) {
        AppUser user = users.findById(parseUuid(userId))
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "nguoi dung khong ton tai"));
        List<String> roles = Arrays.stream(rolesHeader.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        return toMe(user, roles);
    }

    /**
     * Nguoi dung tu sua ho so cua chinh minh.
     *
     * <p>CO Y khong nhan vai tro va trang thai khoa: nhan vao day thi bat ky ai cung tu
     * nang minh len ADMIN bang mot request. Doi hai thu do phai qua {@code /users/{id}}
     * ma gateway chi mo cho ADMIN.
     */
    @Transactional
    public MeResponse updateMe(String userId, String rolesHeader, UpdateMeRequest req) {
        AppUser user = users.findById(parseUuid(userId))
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "nguoi dung khong ton tai"));

        if (req.fullName() != null && !req.fullName().isBlank()) {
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
        if (req.newPassword() != null) {
            // Bat buoc xac nhan mat khau hien tai: khong co buoc nay thi ai muon token cua
            // nguoi khac trong 15 phut la doi luon mat khau, chiem han tai khoan.
            if (req.currentPassword() == null
                    || !passwordEncoder.matches(req.currentPassword(), user.getPasswordHash())) {
                throw new ApiException(HttpStatus.UNAUTHORIZED, "mat khau hien tai khong dung");
            }
            PasswordPolicy.validate(user.getUsername(), req.newPassword());
            user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        }

        List<String> roles = Arrays.stream(rolesHeader.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        return toMe(user, roles);
    }

    private MeResponse toMe(AppUser user, List<String> roles) {
        return new MeResponse(user.getId().toString(), user.getUsername(),
                user.getFullName(), user.getEmail(), roles, effectivePermissions(user),
                user.isAiAgentEnabled(), user.getAiDailyMessageLimit(), user.getAiDailyTokenLimit());
    }

    /**
     * Quyen bo sung con hieu luc: loc theo vai tro LUU TRONG DB (khong theo X-Roles — header do
     * da bi gateway mo rong cho ADMIN). User doi vai tro thi quyen khong hop le tu roi ra.
     */
    private List<String> effectivePermissions(AppUser user) {
        return Permission.effective(
                grants.findByUserId(user.getId()).stream().map(UserPermission::getPermissionCode).toList(),
                user.getRoles());
    }

    private TokenResponse issueTokenPair(AppUser user) {
        Instant now = Instant.now();
        Duration ttl = jwtProps.accessTokenTtl();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(jwtProps.issuer())
                .issuedAt(now)
                .expiresAt(now.plus(ttl))
                .subject(user.getId().toString())
                .id(UUID.randomUUID().toString())              // jti — dung cho blacklist khi dang xuat
                .claim("username", user.getUsername())
                .claim("roles", List.copyOf(user.getRoles()))  // mang chuoi, vi du ["RESIDENT"]
                // Phan quyen chi tiet: gateway doi thanh PERM_<ma>. Luon co mat, rong thi [].
                .claim("perms", effectivePermissions(user))
                .build();
        String accessToken = jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(SignatureAlgorithm.RS256).build(), claims)).getTokenValue();

        // Refresh token la chuoi ngau nhien duc (opaque), khong phai JWT: no chi la
        // khoa tra cuu trong Redis nen thu hoi duoc tuc thi bang mot lenh DEL.
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String refreshToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        redis.opsForValue().set(REFRESH_KEY_PREFIX + refreshToken, user.getId().toString(), jwtProps.refreshTokenTtl());

        return new TokenResponse(accessToken, refreshToken, "Bearer", ttl.toSeconds());
    }

    private static UUID parseUuid(String userId) {
        try {
            return UUID.fromString(userId);
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "X-User-Id khong hop le");
        }
    }

    private static boolean isBlank(String v) {
        return v == null || v.isBlank();
    }
}
