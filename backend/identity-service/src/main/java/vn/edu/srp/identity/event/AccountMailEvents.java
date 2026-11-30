package vn.edu.srp.identity.event;

import java.time.Instant;
import vn.edu.srp.identity.service.AccountMailer;

/**
 * Su kien noi bo (ApplicationEvent) de gui email tai khoan SAU commit — xem {@link AccountMailer}.
 * Token that chi di qua su kien nay toi email, khong bao gio ghi vao DB hay log.
 */
public final class AccountMailEvents {

    private AccountMailEvents() {
    }

    public record PasswordResetRequested(String email, String fullName, String token, Instant expiresAt) {
        @Override
        public String toString() {
            return "PasswordResetRequested[email=" + email + "]";   // khong lo token ra log
        }
    }

    public record PasswordChanged(String email, String fullName, Instant changedAt) {
    }
}
