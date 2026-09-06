package vn.edu.srp.common.event;

public record UserRegisteredEvent(
        String userId,
        String fullName,
        String idCard,
        String apartmentCode,
        String block,
        String gender,
        String email
) implements DomainEvent {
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
        return "UserRegisteredEvent";
    }

    @Override
    public int schemaVersion() {
        return 1;
    }
}
