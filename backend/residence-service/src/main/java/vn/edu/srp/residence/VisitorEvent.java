package vn.edu.srp.residence;

import vn.edu.srp.common.event.DomainEvent;
import vn.edu.srp.common.event.Topics;

import java.time.Instant;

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
    public static VisitorEvent cancelled(Visitor v) { return new VisitorEvent(v.getId().toString(), "visitor.cancelled", summary(v)); }

    private static Object summary(Visitor v) {
        return new Summary(v.getCode(), v.getFullName(), v.getApartmentCode(), v.getPlateNumber(),
                v.getValidFrom(), v.getValidTo());
    }

    // Ten thanh phan (code, fullName, plateNumber, validFrom, validTo) la hop dong JSON tren
    // topic Kafka ma access-service.VisitorEventListener doc dung theo ten nay — KHONG doi
    // o day, doi phai lam ca hai phia trong cung mot commit (Stage D).
    private record Summary(String code, String fullName, String apartmentCode, String plateNumber,
                           Instant validFrom, Instant validTo) {}

    @Override
    public String topic() {
        return Topics.VISITOR_EVENTS;
    }
}
