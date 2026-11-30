package vn.edu.srp.billing.event;
import vn.edu.srp.common.event.DomainEvent;
import vn.edu.srp.common.event.Topics;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.entity.Payment;

/** Su kien tai chinh, day len topic billing.events (muc 5.3). Consumer: residence
 *  tao thong bao HOA_DON va access dung read model chan xe khi hoa don qua han. */
public record BillingEvent(String aggregateId, String eventType, Object data) implements DomainEvent {
    public static BillingEvent invoiceIssued(Invoice i) {
        return new BillingEvent(i.getId().toString(), "invoice.issued",
                summary(i, i.getTotalAmount()));
    }
    public static BillingEvent paymentReceived(Invoice i, Payment p) {
        return new BillingEvent(i.getId().toString(), "payment.received",
                summary(i, p.getAmount()));
    }
    public static BillingEvent dueSoon(Invoice i) {
        return new BillingEvent(i.getId().toString(), "invoice.due_soon",
                summary(i, i.getTotalAmount()));
    }
    public static BillingEvent overdue(Invoice i) {
        return new BillingEvent(i.getId().toString(), "invoice.overdue",
                summary(i, i.getTotalAmount()));
    }
    /** Nhac lai qua han (#3): cung payload invoice.overdue, them reminderNo = lan nhac thu may. */
    public static BillingEvent overdueReminder(Invoice i) {
        Summary s = summary(i, i.getTotalAmount());
        return new BillingEvent(i.getId().toString(), "invoice.overdue_reminder",
                new ReminderSummary(s.invoiceId(), s.apartmentCode(), s.period(), s.amount(), s.status(),
                        s.dueDate(), i.getOverdueReminderCount()));
    }
    public static BillingEvent invoiceCancelled(Invoice i) {
        return new BillingEvent(i.getId().toString(), "invoice.cancelled",
                summary(i, i.getTotalAmount()));
    }
    private static Summary summary(Invoice i, long amount) {
        return new Summary(i.getId().toString(), i.getApartmentCode(), i.getPeriod(), amount, i.getStatus(),
                String.valueOf(i.getDueDate()));
    }
    // dueDate (yyyy-MM-dd) them cho residence ghi han vao thong bao; consumer cu bo qua truong la.
    private record Summary(String invoiceId, String apartmentCode, String period, long amount, String status,
                           String dueDate) { }
    private record ReminderSummary(String invoiceId, String apartmentCode, String period, long amount,
                                   String status, String dueDate, int reminderNo) { }
    @Override public String topic() { return Topics.BILLING_EVENTS; }
}
