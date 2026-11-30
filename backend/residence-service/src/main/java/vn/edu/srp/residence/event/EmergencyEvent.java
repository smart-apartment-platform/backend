package vn.edu.srp.residence.event;

import vn.edu.srp.common.event.DomainEvent;
import vn.edu.srp.common.event.Topics;

import java.time.Instant;
import vn.edu.srp.residence.entity.Emergency;

/**
 * Su kien chuyen trang thai ca khan cap, day len {@code emergency.events}.
 *
 * <p>Consumer: access-service {@code EmergencyRelay} day len WebSocket bao ve/QL (spec muc 4.6).
 */
public record EmergencyEvent(String aggregateId, String eventType, Object data) implements DomainEvent {

    public static EmergencyEvent raised(Emergency e) { return of(e, "emergency.raised"); }
    public static EmergencyEvent acknowledged(Emergency e) { return of(e, "emergency.acknowledged"); }
    public static EmergencyEvent resolved(Emergency e) { return of(e, "emergency.resolved"); }
    public static EmergencyEvent cancelled(Emergency e) { return of(e, "emergency.cancelled"); }

    private static EmergencyEvent of(Emergency e, String eventType) {
        return new EmergencyEvent(e.getId().toString(), eventType, new Summary(e.getType().name(),
                e.getApartmentCode(), e.getBlock(), e.getFloor(), e.getStatus().name(), e.getCreatedAt()));
    }

    // `status` la trang thai SAU khi chuyen, cung y voi VisitorEvent.Summary.
    record Summary(String type, String apartmentCode, String block, Short floor, String status,
                   Instant createdAt) {}

    @Override
    public String topic() {
        return Topics.EMERGENCY_EVENTS;
    }
}
