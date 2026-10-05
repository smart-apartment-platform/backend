package vn.edu.srp.common.event;

/** Danh mục Kafka topic dùng chung toàn hệ thống (mục 5.3). */
public final class Topics {

    public static final String RESIDENT_EVENTS = "resident.events";
    public static final String VEHICLE_EVENTS = "vehicle.events";
    public static final String VISITOR_EVENTS = "visitor.events";
    public static final String APARTMENT_EVENTS = "apartment.events";
    public static final String AI_RECOGNITION = "ai.recognition";
    public static final String ACCESS_EVENTS = "access.events";
    public static final String SECURITY_ALERTS = "security.alerts";
    public static final String BILLING_EVENTS = "billing.events";
    public static final String IDENTITY_EVENTS = "identity.events";
    public static final String EMERGENCY_EVENTS = "emergency.events";

    private Topics() {
    }
}
