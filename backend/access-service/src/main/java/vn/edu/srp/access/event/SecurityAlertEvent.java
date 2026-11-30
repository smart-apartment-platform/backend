package vn.edu.srp.access.event;

import vn.edu.srp.common.event.DomainEvent;
import vn.edu.srp.common.event.Topics;

import java.time.Instant;
import vn.edu.srp.access.entity.SecurityAlert;

/**
 * Canh bao len {@code security.alerts} qua outbox. Chua co consumer ngoai: la seam de tach
 * notification-service ve sau va de truy vet (kien truc muc 5.3, ADR-0010).
 */
public record SecurityAlertEvent(String aggregateId, String eventType, Summary data) implements DomainEvent {

    public static final String RAISED = "alert.raised";
    public static final String REPEATED = "alert.repeated";

    record Summary(String loai, String mucDo, String dinhDanh, String canHo, String cong,
                   int soLan, Instant lanCuoi) { }

    public static SecurityAlertEvent of(SecurityAlert a, String eventType) {
        return new SecurityAlertEvent(a.getId().toString(), eventType, new Summary(a.getLoai(), a.getMucDo(),
                a.getDinhDanh(), a.getCanHo(), a.getCong(), a.getSoLan(), a.getLanCuoi()));
    }

    @Override
    public String topic() {
        return Topics.SECURITY_ALERTS;
    }
}
