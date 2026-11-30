package vn.edu.srp.identity.service;

import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.identity.entity.AppUser;
import vn.edu.srp.identity.event.UserEmailChangedEvent;

/**
 * Diem DUY NHAT doi email tai khoan sau khi tao: ghi email moi va, neu doi THAT (khong
 * phan biet hoa thuong, da trim, null va "" coi nhu nhau), ghi outbox UserEmailChangedEvent
 * cung transaction. Moi duong sua email (admin, /auth/me, su kien tu residence) deu qua day.
 */
public final class EmailSync {

    private EmailSync() {
    }

    /** Trim; rong -> null (cot email UNIQUE nen khong luu chuoi rong). */
    public static String normalize(String email) {
        if (email == null) return null;
        String t = email.trim();
        return t.isEmpty() ? null : t;
    }

    public static boolean same(String a, String b) {
        String x = normalize(a);
        String y = normalize(b);
        return x == null ? y == null : x.equalsIgnoreCase(y);
    }

    /** @return true neu email doi that va da ghi su kien. */
    public static boolean apply(AppUser user, String newEmail, OutboxRecorder outbox) {
        String email = normalize(newEmail);
        boolean changed = !same(user.getEmail(), email);
        user.setEmail(email);
        if (changed) {
            outbox.record(new UserEmailChangedEvent(user.getId().toString(), email));
        }
        return changed;
    }
}
