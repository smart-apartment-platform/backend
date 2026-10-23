package vn.edu.srp.common.event;

/**
 * {@code inviteCode} (tuy chon, them sau): tai khoan dang ky bang ma moi cua chu ho —
 * residence gan tai khoan vao ho so co san thay vi tao moi. Consumer doc theo ten truong
 * nen su kien cu (khong co truong nay) van xu ly nhu truoc.
 */
public record UserRegisteredEvent(
        String userId,
        String fullName,
        String idCard,
        String apartmentCode,
        String block,
        String gender,
        String email,
        String inviteCode
) implements DomainEvent {

    public UserRegisteredEvent(String userId, String fullName, String idCard, String apartmentCode,
                               String block, String gender, String email) {
        this(userId, fullName, idCard, apartmentCode, block, gender, email, null);
    }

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
