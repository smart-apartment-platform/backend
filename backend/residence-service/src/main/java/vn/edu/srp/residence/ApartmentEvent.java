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

    public static ApartmentEvent daTao(Apartment a, String trangThai)     { return new ApartmentEvent(a.getId().toString(), "apartment.registered", tomTat(a, trangThai)); }
    public static ApartmentEvent daCapNhat(Apartment a, String trangThai) { return new ApartmentEvent(a.getId().toString(), "apartment.updated", tomTat(a, trangThai)); }
    public static ApartmentEvent daXoa(Apartment a, String trangThai)     { return new ApartmentEvent(a.getId().toString(), "apartment.deleted", tomTat(a, trangThai)); }

    /**
     * Chi gui truong consumer thuc su can, khong gui ca ban ghi (xem ResidentEvent).
     *
     * <p>Trang thai duoc TRUYEN VAO chu khong doc {@code a.getStatus()}: cot do tung bi
     * ghi tu do trong khi API tra ve gia tri suy ra, nen billing.apartment_read nhan phai
     * gia tri cu — va chinh no quyet dinh can nao duoc lap hoa don.
     */
    private static Object tomTat(Apartment a, String trangThai) {
        return new TomTat(a.getId().toString(), a.getCode(), trangThai, a.getMonthlyFee());
    }

    private record TomTat(String apartmentId, String code, String status, long monthlyFee) {}

    @Override
    public String topic() {
        return Topics.APARTMENT_EVENTS;
    }
}
