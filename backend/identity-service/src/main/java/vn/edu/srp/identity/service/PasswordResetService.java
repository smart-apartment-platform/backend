package vn.edu.srp.identity.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import vn.edu.srp.identity.event.AccountMailEvents;
import vn.edu.srp.identity.exception.ApiException;
import vn.edu.srp.identity.entity.AppUser;
import vn.edu.srp.identity.repository.AppUserRepository;
import vn.edu.srp.identity.util.PasswordPolicy;
import vn.edu.srp.identity.entity.PasswordResetToken;
import vn.edu.srp.identity.repository.PasswordResetTokenRepository;

/**
 * Goi P1 #1: quen / dat lai mat khau qua email.
 *
 * <p>{@link #forgot} KHONG BAO GIO bao loi: tai khoan khong ton tai, khong co email hay vuot
 * gioi han deu im lang — controller luon tra 202, khong lo tai khoan nao co that.
 */
@Service
public class PasswordResetService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);

    static final Duration TOKEN_TTL = Duration.ofMinutes(30);
    static final int MAX_REQUESTS_PER_HOUR = 3;
    static final String INVALID_LINK = "Liên kết đặt lại mật khẩu không hợp lệ hoặc đã hết hạn";

    private final AppUserRepository users;
    private final PasswordResetTokenRepository tokens;
    private final PasswordEncoder passwordEncoder;
    private final AuthService authService;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    PasswordResetService(AppUserRepository users, PasswordResetTokenRepository tokens,
                         PasswordEncoder passwordEncoder, AuthService authService,
                         ApplicationEventPublisher events, Clock clock) {
        this.users = users;
        this.tokens = tokens;
        this.passwordEncoder = passwordEncoder;
        this.authService = authService;
        this.events = events;
        this.clock = clock;
    }

    /** {@code login} la username hoac email. */
    @Transactional
    public void forgot(String login) {
        if (login == null || login.isBlank()) {
            return;
        }
        String key = login.trim();
        AppUser user = users.findByUsername(key)
                .or(() -> users.findFirstByEmailIgnoreCase(key))
                .filter(AppUser::isEnabled)
                .filter(u -> u.getEmail() != null && !u.getEmail().isBlank())
                .orElse(null);
        if (user == null) {
            return;
        }
        Instant now = clock.instant();
        if (tokens.countByUserIdAndCreatedAtAfter(user.getId(), now.minus(Duration.ofHours(1)))
                >= MAX_REQUESTS_PER_HOUR) {
            log.info("Vuot gioi han yeu cau dat lai mat khau cua user {}", user.getId());
            return;
        }
        tokens.invalidateUnused(user.getId(), now);

        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant expiresAt = now.plus(TOKEN_TTL);
        tokens.save(new PasswordResetToken(user.getId(), sha256(raw), expiresAt, now));
        events.publishEvent(new AccountMailEvents.PasswordResetRequested(
                user.getEmail(), user.getFullName(), raw, expiresAt));
    }

    @Transactional
    public void reset(String rawToken, String newPassword) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, INVALID_LINK);
        }
        Instant now = clock.instant();
        PasswordResetToken token = tokens.findByTokenHash(sha256(rawToken))
                .filter(t -> t.isUsable(now))
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, INVALID_LINK));
        AppUser user = users.findById(token.getUserId())
                .filter(AppUser::isEnabled)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, INVALID_LINK));
        // Kiem chinh sach TRUOC khi danh dau token: nhap mat khau yeu thi sua lai, link van dung duoc.
        PasswordPolicy.validate(user.getUsername(), newPassword);

        user.setPasswordHash(passwordEncoder.encode(newPassword));
        token.markUsed(now);
        tokens.invalidateUnused(user.getId(), now);
        // Ai dang giu phien cu (co the chinh la ke da lay mat khau) bi dang xuat o lan refresh ke tiep.
        authService.revokeAllRefreshTokens(user.getId());
        if (user.getEmail() != null && !user.getEmail().isBlank()) {
            events.publishEvent(new AccountMailEvents.PasswordChanged(user.getEmail(), user.getFullName(), now));
        }
    }

    static String sha256(String raw) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);   // JVM nao cung bat buoc co SHA-256
        }
    }
}
