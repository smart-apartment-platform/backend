package vn.edu.srp.identity;

import java.time.Instant;

/**
 * Su kien noi bo (ApplicationEvent) de gui email tai khoan SAU commit — xem {@link AccountMailer}.
 * Token that chi di qua su kien nay toi email, khong bao gio ghi vao DB hay log.
 */
final class AccountMailEvents {

    private AccountMailEvents() {
    }

    record PasswordResetRequested(String email, String fullName, String token, Instant expiresAt) {
        @Override
        public String toString() {
            return "PasswordResetRequested[email=" + email + "]";   // khong lo token ra log
        }
    }

    record PasswordChanged(String email, String fullName, Instant changedAt) {
    }
}
