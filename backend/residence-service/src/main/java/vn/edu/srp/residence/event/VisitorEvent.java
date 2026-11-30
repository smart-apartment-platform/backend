package vn.edu.srp.residence.event;

import vn.edu.srp.common.event.DomainEvent;
import vn.edu.srp.common.event.Topics;

import java.time.Instant;
import vn.edu.srp.residence.entity.Visitor;

/**
 * Su kien ve luot khach tham, day len topic {@code visitor.events} (spec muc 5).
 *
 * <p>Consumer du kien: access-service dung sau nay de dung ban sao cuc bo {@code visitor_read}
 * (spec muc 3.2) roi doi chieu luc bao ve quet ma — KHONG goi dong bo sang residence. Payload
 * chi mang sau truong do can, dung khuon voi ResidentEvent/ApartmentEvent: gui du ca ban ghi
 * la moi lan them cot lai them mot lan doi hop dong giua hai dich vu.
 */
public record VisitorEvent(String aggregateId, String eventType, Object data) implements DomainEvent {

    public static VisitorEvent invited(Visitor v) { return new VisitorEvent(v.getId().toString(), "visitor.invited", summary(v)); }
    public static VisitorEvent approved(Visitor v) { return new VisitorEvent(v.getId().toString(), "visitor.approved", summary(v)); }
    public static VisitorEvent rejected(Visitor v) { return new VisitorEvent(v.getId().toString(), "visitor.rejected", summary(v)); }
    public static VisitorEvent cancelled(Visitor v) { return new VisitorEvent(v.getId().toString(), "visitor.cancelled", summary(v)); }

    private static Object summary(Visitor v) {
        return new Summary(v.getCode(), v.getFullName(), v.getApartmentCode(), v.getPlateNumber(),
                v.getValidFrom(), v.getValidTo(), v.getStatus(), v.isOvernight(), v.getGuestIdCard());
    }

    // Ten thanh phan la hop dong JSON tren topic Kafka ma access-service.VisitorEventListener
    // doc dung theo ten nay — doi phai lam ca hai phia trong cung mot commit. `status` mang
    // trang thai SAU khi chuyen, nen ben access chi can upsert, khong can doan tu eventType.
    private record Summary(String code, String fullName, String apartmentCode, String plateNumber,
                           Instant validFrom, Instant validTo, String status,
                           boolean quaDem, String cccdKhach) {}

    @Override
    public String topic() {
        return Topics.VISITOR_EVENTS;
    }
}
