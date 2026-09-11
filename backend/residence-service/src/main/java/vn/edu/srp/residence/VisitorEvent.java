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

    public static VisitorEvent daMoi(Visitor v) { return new VisitorEvent(v.getId().toString(), "visitor.invited", tomTat(v)); }
    public static VisitorEvent daHuy(Visitor v) { return new VisitorEvent(v.getId().toString(), "visitor.cancelled", tomTat(v)); }

    private static Object tomTat(Visitor v) {
        return new TomTat(v.getMa(), v.getHoTen(), v.getApartmentCode(), v.getBienSoXe(),
                v.getHieuLucTu(), v.getHieuLucDen());
    }

    private record TomTat(String ma, String hoTen, String apartmentCode, String bienSoXe,
                           Instant hieuLucTu, Instant hieuLucDen) {}

    @Override
    public String topic() {
        return Topics.VISITOR_EVENTS;
    }
}
