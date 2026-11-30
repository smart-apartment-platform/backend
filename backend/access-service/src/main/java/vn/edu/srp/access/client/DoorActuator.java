package vn.edu.srp.access.client;

import java.time.Duration;
import vn.edu.srp.access.exception.AccessApiException;
import vn.edu.srp.access.entity.DoorDevice;

/** Truu tuong hoa cua (ADR-0008, spec 2026-10-18 muc 7). Tang nghiep vu khong biet co ESP32. */
public interface DoorActuator {

    /** Mo trong {@code hold} roi thiet bi TU khoa lai. Khong gui duoc -> AccessApiException 503. */
    void open(DoorDevice door, Duration hold);

    /** Bao dong (coi + man hinh) trong {@code duration}, KHONG mo cua. Mac dinh: thiet bi khong co coi. */
    default void alarm(DoorDevice door, Duration duration) { }
}
