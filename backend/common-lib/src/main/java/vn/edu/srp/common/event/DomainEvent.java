package vn.edu.srp.common.event;

/** Hợp đồng chung cho mọi sự kiện được publish lên Kafka. */
public interface DomainEvent {

    /** Topic đích, lấy hằng từ {@link Topics}. */
    String topic();

    /** Dùng làm khoá phân vùng Kafka để các sự kiện cùng aggregate giữ đúng thứ tự. */
    String aggregateId();

    /** Ví dụ "resident.registered". */
    String eventType();

    /** Mục 5.4: message JSON phải mang schemaVersion vì hệ thống không dùng Schema Registry. */
    default int schemaVersion() {
        return 1;
    }
}
