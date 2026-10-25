package vn.edu.srp.common.event;

/**
 * {@code inviteCode} (tuy chon, them sau): tai khoan dang ky bang ma moi cua chu ho —
 * residence gan tai khoan vao ho so co san thay vi tao moi. Consumer doc theo ten truong
 * nen su kien cu (khong co truong nay) van xu ly nhu truoc. {@code ngaySinh} (ISO
 * yyyy-MM-dd, tuy chon) di kem inviteCode de residence doi chieu voi so ho.
 */
public record UserRegisteredEvent(
        String userId,
        String fullName,
        String idCard,
        String apartmentCode,
        String block,
        String gender,
        String email,
        String inviteCode,
        String ngaySinh
) implements DomainEvent {

    public UserRegisteredEvent(String userId, String fullName, String idCard, String apartmentCode,
                               String block, String gender, String email) {
        this(userId, fullName, idCard, apartmentCode, block, gender, email, null, null);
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
