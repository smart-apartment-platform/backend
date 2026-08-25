package vn.edu.srp.residence;

import vn.edu.srp.common.event.DomainEvent;
import vn.edu.srp.common.event.Topics;

/**
 * Su kien ve can ho, day len topic {@code apartment.events} (muc 5.3).
 *
 * <p>Consumer du kien: billing-service de lap hoa don theo phi hang thang, access-service
 * de biet can nao dang bao tri. Chua co consumer nao — van publish vi day la ben san xuat
 * cua Outbox Pattern.
 */
public record ApartmentEvent(String aggregateId, String eventType, Object data) implements DomainEvent {

    public static ApartmentEvent daTao(Apartment a)     { return new ApartmentEvent(a.getId().toString(), "apartment.registered", tomTat(a)); }
    public static ApartmentEvent daCapNhat(Apartment a) { return new ApartmentEvent(a.getId().toString(), "apartment.updated", tomTat(a)); }
    public static ApartmentEvent daXoa(Apartment a)     { return new ApartmentEvent(a.getId().toString(), "apartment.deleted", tomTat(a)); }

    /** Chi gui truong consumer thuc su can, khong gui ca ban ghi (xem ResidentEvent). */
    private static Object tomTat(Apartment a) {
        return new TomTat(a.getId().toString(), a.getCode(), a.getStatus(), a.getMonthlyFee());
    }

    private record TomTat(String apartmentId, String code, String status, long monthlyFee) {}

    @Override
    public String topic() {
        return Topics.APARTMENT_EVENTS;
    }
}
