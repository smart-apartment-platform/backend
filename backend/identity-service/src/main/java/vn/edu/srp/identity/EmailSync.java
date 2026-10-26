package vn.edu.srp.identity;

import vn.edu.srp.common.outbox.OutboxRecorder;

/**
 * Diem DUY NHAT doi email tai khoan sau khi tao: ghi email moi va, neu doi THAT (khong
 * phan biet hoa thuong, da trim, null va "" coi nhu nhau), ghi outbox UserEmailChangedEvent
 * cung transaction. Moi duong sua email (admin, /auth/me, su kien tu residence) deu qua day.
 */
final class EmailSync {

    private EmailSync() {
    }

    /** Trim; rong -> null (cot email UNIQUE nen khong luu chuoi rong). */
    static String normalize(String email) {
        if (email == null) return null;
        String t = email.trim();
        return t.isEmpty() ? null : t;
    }

    static boolean same(String a, String b) {
        String x = normalize(a);
        String y = normalize(b);
        return x == null ? y == null : x.equalsIgnoreCase(y);
    }

    /** @return true neu email doi that va da ghi su kien. */
    static boolean apply(AppUser user, String newEmail, OutboxRecorder outbox) {
        String email = normalize(newEmail);
        boolean changed = !same(user.getEmail(), email);
        user.setEmail(email);
        if (changed) {
            outbox.record(new UserEmailChangedEvent(user.getId().toString(), email));
        }
        return changed;
    }
}
