package vn.edu.srp.billing.event;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import vn.edu.srp.billing.entity.InvoicePersistenceTest;
import vn.edu.srp.billing.repository.ResidentReadRepository;

/**
 * Kiem chung vong doi resident_read tren Postgres that (khong H2) — cung khuon
 * InvoicePersistenceTest: @DataJpaTest + AutoConfigureTestDatabase.Replace.NONE.
 *
 * <p>Muc dich: xoa phai idempotent. Kafka giao at-least-once nen resident.deleted
 * co the toi lan thu hai (hoac toi truoc registered) — day la chuyen binh thuong,
 * khong phai message hong, nen KHONG duoc log o muc error.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class ResidentEventListenerPersistenceTest {

    @DynamicPropertySource
    static void datasourceProps(DynamicPropertyRegistry registry) {
        // Doc tu env de chay duoc ca tren DB dev (mac dinh) lan DB trong cua CI.
        String url = System.getenv().getOrDefault("TEST_DB_URL", "jdbc:postgresql://localhost:55432/srp");
        String user = System.getenv().getOrDefault("TEST_DB_USER", "billing_user");
        String pass = System.getenv().getOrDefault("TEST_DB_PASSWORD", "billing_dev");
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> user);
        registry.add("spring.datasource.password", () -> pass);
        // Bat Flyway TU TAO schema billing + bang: tren DB dev cac migration da chay nen la
        // no-op; tren DB trong cua CI, Flyway dung bang truoc khi validate/chay test.
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.schemas", () -> "billing");
        registry.add("spring.flyway.default-schema", () -> "billing");
        registry.add("spring.flyway.create-schemas", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> "billing");
    }

    @Autowired
    private ResidentReadRepository repo;

    @Autowired
    private EntityManager entityManager;

    private ResidentEventListener listener;
    private ListAppender<ILoggingEvent> logAppender;
    private Level originalLogLevel;

    @BeforeEach
    void setUp() {
        listener = new ResidentEventListener(repo, new ObjectMapper());

        Logger listenerLogger = (Logger) org.slf4j.LoggerFactory.getLogger(ResidentEventListener.class);
        originalLogLevel = listenerLogger.getLevel();
        // Bat DEBUG de bat duoc log no-op cua nhanh xoa lap lai (finding 1).
        listenerLogger.setLevel(Level.DEBUG);

        logAppender = new ListAppender<>();
        logAppender.start();
        listenerLogger.addAppender(logAppender);
    }

    @AfterEach
    void tearDown() {
        Logger listenerLogger = (Logger) org.slf4j.LoggerFactory.getLogger(ResidentEventListener.class);
        listenerLogger.detachAppender(logAppender);
        listenerLogger.setLevel(originalLogLevel);
    }

    String event(String eventType, UUID userId, UUID residentId, String apartmentCode, String status) {
        return """
               {"eventType":"%s","data":{"residentId":"%s","userId":"%s",
                "fullName":"Nguyen Van A","apartmentCode":"%s","status":"%s"}}
               """.formatted(eventType, residentId, userId, apartmentCode, status);
    }

    @Test
    void registerThenDeleteThenDeleteAgain_doesNotThrowOrLogError() {
        UUID userId = UUID.randomUUID();
        UUID residentId = UUID.randomUUID();

        listener.onMessage(event("resident.registered", userId, residentId, "A1-101", "ACTIVE"));
        entityManager.flush();
        entityManager.clear();
        assertThat(repo.findById(userId)).isPresent();

        String deleteEvent = event("resident.deleted", userId, residentId, "A1-101", "MOVED_OUT");
        listener.onMessage(deleteEvent);
        entityManager.flush();
        entityManager.clear();
        assertThat(repo.findById(userId)).isEmpty();

        logAppender.list.clear();

        // Kafka at-least-once: resident.deleted toi lan thu hai la binh thuong, khong phai loi.
        assertThatCode(() -> listener.onMessage(deleteEvent)).doesNotThrowAnyException();
        entityManager.flush();
        entityManager.clear();
        assertThat(repo.findById(userId)).isEmpty();

        assertThat(logAppender.list)
                .as("resident.deleted lap lai la chuyen binh thuong voi Kafka at-least-once: khong duoc log error,"
                        + " va phai duoc xu ly nhu no-op tuong minh (co log debug), khong phai im lang nho tinh cach"
                        + " cua thu vien")
                .noneMatch(e -> e.getLevel() == Level.ERROR)
                .anyMatch(e -> e.getLevel() == Level.DEBUG);
    }
}
