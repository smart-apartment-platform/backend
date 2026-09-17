package vn.edu.srp.billing;
import vn.edu.srp.common.event.DomainEvent;
import vn.edu.srp.common.event.Topics;

/** Su kien tai chinh, day len topic billing.events (muc 5.3). Consumer du kien: access
 *  (chan gui xe khi no qua han) — hien chua dau, publish lam seam. */
public record BillingEvent(String aggregateId, String eventType, Object data) implements DomainEvent {
    public static BillingEvent invoiceIssued(Invoice i) {
        return new BillingEvent(i.getId().toString(), "invoice.issued",
                new Summary(i.getId().toString(), i.getApartmentCode(), i.getPeriod(), i.getTotalAmount(), i.getStatus()));
    }
    public static BillingEvent paymentReceived(Invoice i, Payment p) {
        return new BillingEvent(i.getId().toString(), "payment.received",
                new Summary(i.getId().toString(), i.getApartmentCode(), i.getPeriod(), p.getAmount(), i.getStatus()));
    }
    public static BillingEvent overdue(Invoice i) {
        return new BillingEvent(i.getId().toString(), "invoice.overdue",
                new Summary(i.getId().toString(), i.getApartmentCode(), i.getPeriod(), i.getTotalAmount(), i.getStatus()));
    }
    private record Summary(String invoiceId, String apartmentCode, String period, long amount, String status) { }
    @Override public String topic() { return Topics.BILLING_EVENTS; }
}
