package vn.edu.srp.residence.event;

import vn.edu.srp.common.event.DomainEvent;
import vn.edu.srp.common.event.Topics;
import vn.edu.srp.residence.entity.Apartment;

/**
 * Su kien ve can ho, day len topic {@code apartment.events} (muc 5.3).
 *
 * <p>Consumer du kien: billing-service de lap hoa don theo phi hang thang, access-service
 * de biet can nao dang bao tri. Chua co consumer nao — van publish vi day la ben san xuat
 * cua Outbox Pattern.
 */
public record ApartmentEvent(String aggregateId, String eventType, Object data) implements DomainEvent {

    public static ApartmentEvent created(Apartment a, String status) { return new ApartmentEvent(a.getId().toString(), "apartment.registered", summary(a, status)); }
    public static ApartmentEvent updated(Apartment a, String status) { return new ApartmentEvent(a.getId().toString(), "apartment.updated", summary(a, status)); }
    public static ApartmentEvent deleted(Apartment a, String status) { return new ApartmentEvent(a.getId().toString(), "apartment.deleted", summary(a, status)); }

    /**
     * Chi gui truong consumer thuc su can, khong gui ca ban ghi (xem ResidentEvent).
     *
     * <p>Trang thai duoc TRUYEN VAO chu khong doc {@code a.getStatus()}: cot do tung bi
     * ghi tu do trong khi API tra ve gia tri suy ra, nen billing.apartment_read nhan phai
     * gia tri cu — va chinh no quyet dinh can nao duoc lap hoa don.
     */
    private static Object summary(Apartment a, String status) {
        return new Summary(a.getId().toString(), a.getCode(), status, a.getMonthlyFee());
    }

    private record Summary(String apartmentId, String code, String status, long monthlyFee) {}

    @Override
    public String topic() {
        return Topics.APARTMENT_EVENTS;
    }
}
