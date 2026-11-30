package vn.edu.srp.identity.event;

import vn.edu.srp.common.event.DomainEvent;
import vn.edu.srp.common.event.Topics;

/**
 * Email tai khoan doi THAT (khong tinh luc tao user — da co UserRegisteredEvent).
 * residence-service nghe de chep sang ho so cu dan. {@code email} da trim, null = da xoa.
 * OutboxRecorder chen them {@code eventType}/{@code schemaVersion} vao goc JSON.
 */
public record UserEmailChangedEvent(String userId, String email) implements DomainEvent {

    @Override
    public String topic() {
        return Topics.IDENTITY_EVENTS;
    }

    @Override
    public String aggregateId() {
        return userId;
    }

    @Override
    public String eventType() {
        return "UserEmailChangedEvent";
    }
}
