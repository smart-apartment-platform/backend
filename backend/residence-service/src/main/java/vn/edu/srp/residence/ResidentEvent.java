package vn.edu.srp.residence;

import vn.edu.srp.common.event.DomainEvent;
import vn.edu.srp.common.event.Topics;

/**
 * Su kien ve cu dan, day len topic {@code resident.events} (muc 5.3).
 *
 * <p>Consumer du kien: access-service giu ban sao cuc bo de doi chieu luc kiem soat ra vao,
 * billing-service de lap hoa don, ai-service de nhan dien. HIEN CHUA CO consumer nao —
 * ba dich vu do con trong. Van publish vi day la ben san xuat cua Outbox Pattern: su kien
 * duoc ghi cung transaction voi du lieu nghiep vu, khong mat khi dich vu chet giua chung.
 */
public record ResidentEvent(String aggregateId, String eventType, Object data) implements DomainEvent {

    public static ResidentEvent daTao(Resident r)      { return new ResidentEvent(r.getId().toString(), "resident.registered", tomTat(r)); }
    public static ResidentEvent daCapNhat(Resident r)  { return new ResidentEvent(r.getId().toString(), "resident.updated", tomTat(r)); }
    public static ResidentEvent daChuyenDi(Resident r) { return new ResidentEvent(r.getId().toString(), "resident.deactivated", tomTat(r)); }

    /**
     * Chi gui truong ma consumer thuc su can — KHONG gui ca ban ghi.
     * Su kien la hop dong cong khai giua cac dich vu; gui du thi moi lan them cot la mot
     * lan doi hop dong, va CCCD/email lo ra nhung noi khong can den.
     */
    private static Object tomTat(Resident r) {
        return new TomTat(r.getId().toString(), r.getFullName(), r.getApartmentCode(), r.getStatus());
    }

    private record TomTat(String residentId, String fullName, String apartmentCode, String status) {}

    @Override
    public String topic() {
        return Topics.RESIDENT_EVENTS;
    }
}
