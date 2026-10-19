package vn.edu.srp.access;

import java.time.Duration;

/** Truu tuong hoa cua (ADR-0008, spec 2026-10-18 muc 7). Tang nghiep vu khong biet co ESP32. */
public interface DoorActuator {

    /** Mo trong {@code hold} roi thiet bi TU khoa lai. Khong gui duoc -> AccessApiException 503. */
    void open(DoorDevice door, Duration hold);
}
