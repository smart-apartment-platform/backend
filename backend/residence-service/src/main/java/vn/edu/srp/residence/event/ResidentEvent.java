package vn.edu.srp.residence.event;

import vn.edu.srp.common.event.DomainEvent;
import vn.edu.srp.common.event.Topics;
import vn.edu.srp.residence.entity.Resident;

/**
 * Su kien ve cu dan, day len topic {@code resident.events} (muc 5.3).
 *
 * <p>Consumer du kien: access-service giu ban sao cuc bo de doi chieu luc kiem soat ra vao,
 * billing-service de lap hoa don, ai-service de nhan dien. HIEN CHUA CO consumer nao —
 * ba dich vu do con trong. Van publish vi day la ben san xuat cua Outbox Pattern: su kien
 * duoc ghi cung transaction voi du lieu nghiep vu, khong mat khi dich vu chet giua chung.
 */
public record ResidentEvent(String aggregateId, String eventType, Object data) implements DomainEvent {

    public static ResidentEvent created(Resident r)      { return new ResidentEvent(r.getId().toString(), "resident.registered", summary(r)); }
    public static ResidentEvent updated(Resident r)  { return new ResidentEvent(r.getId().toString(), "resident.updated", summary(r)); }

    /** Cu dan chuyen di: ban ghi VAN CON, chi doi trang thai sang MOVED_OUT. */
    public static ResidentEvent deactivated(Resident r) { return new ResidentEvent(r.getId().toString(), "resident.deactivated", summary(r)); }

    /** Cu dan quay lai (MOVED_OUT -> ACTIVE). Doi xung voi daChuyenDi. */
    public static ResidentEvent reactivated(Resident r)  { return new ResidentEvent(r.getId().toString(), "resident.reactivated", summary(r)); }

    /**
     * Ban ghi bi XOA HAN khoi danh ba — khac han "chuyen di": consumer phai don du lieu
     * lien quan chu khong chi doi trang thai. Payload ghi status MOVED_OUT vi ban ghi
     * khong con ton tai; de nguyen ACTIVE thi consumer mirror theo data.status se danh dau
     * nguoi vua bi xoa la dang hoat dong va khong bao gio thu hoi quyen ra vao.
     */
    public static ResidentEvent deleted(Resident r) {
        return new ResidentEvent(r.getId().toString(), "resident.deleted",
                new Summary(r.getId().toString(), toNullableString(r.getUserId()),
                        r.getFullName(), r.getApartmentCode(), "MOVED_OUT"));
    }

    /**
     * Email ho so cua cu dan CO tai khoan vua doi (khong phan biet hoa thuong/khoang trang) —
     * identity-service dong bo sang email dang nhap. Su kien RIENG chu khong them email vao
     * Summary: chi identity can email, cac consumer khac khong duoc thay no.
     * {@code email} null nghia la ho so da xoa email.
     */
    public static ResidentEvent emailChanged(Resident r) {
        return new ResidentEvent(r.getId().toString(), "resident.email_changed",
                new EmailChanged(r.getId().toString(), r.getUserId().toString(), r.getEmail()));
    }

    private record EmailChanged(String residentId, String userId, String email) {}

    /**
     * Chi gui truong ma consumer thuc su can — KHONG gui ca ban ghi.
     * Su kien la hop dong cong khai giua cac dich vu; gui du thi moi lan them cot la mot
     * lan doi hop dong, va CCCD/email lo ra nhung noi khong can den.
     */
    private static Object summary(Resident r) {
        return new Summary(r.getId().toString(), toNullableString(r.getUserId()),
                r.getFullName(), r.getApartmentCode(), r.getStatus());
    }

    private static String toNullableString(java.util.UUID v) { return v == null ? null : v.toString(); }

    private record Summary(String residentId, String userId, String fullName,
                          String apartmentCode, String status) {}

    @Override
    public String topic() {
        return Topics.RESIDENT_EVENTS;
    }
}
