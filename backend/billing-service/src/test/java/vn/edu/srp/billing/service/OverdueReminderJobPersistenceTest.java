package vn.edu.srp.billing.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.event.DomainEvent;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.verify;
import vn.edu.srp.billing.event.BillingEvent;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.entity.InvoiceItem;
import vn.edu.srp.billing.repository.InvoiceRepository;

/** OverdueReminderJob tren Postgres that: chon dung hoa don OVERDUE den luot nhac lai (>= 7 ngay). */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({OverdueReminderProcessor.class, OverdueReminderJob.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class OverdueReminderJobPersistenceTest {

    @DynamicPropertySource
    static void datasourceProps(DynamicPropertyRegistry registry) {
        String url = System.getenv().getOrDefault("TEST_DB_URL", "jdbc:postgresql://localhost:55432/srp");
        String user = System.getenv().getOrDefault("TEST_DB_USER", "billing_user");
        String pass = System.getenv().getOrDefault("TEST_DB_PASSWORD", "billing_dev");
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> user);
        registry.add("spring.datasource.password", () -> pass);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.schemas", () -> "billing");
        registry.add("spring.flyway.default-schema", () -> "billing");
        registry.add("spring.flyway.create-schemas", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> "billing");
        // SQL tho trong test khong ghi schema. May dev chay bang user rieng cua dich vu (search_path do
        // init.sql dat); CI chay bang user `srp` khong co search_path do -> dat cho tung ket noi.
        registry.add("spring.datasource.hikari.connection-init-sql", () -> "SET search_path TO billing");
    }

    @MockitoBean OutboxRecorder outbox;

    @Autowired OverdueReminderJob job;
    @Autowired InvoiceRepository invoices;
    @Autowired JdbcTemplate jdbc;

    private final List<UUID> createdIds = new ArrayList<>();
    /** Hoa don co san trong DB ma job cung se nhac — tra cot ve nhu cu sau test. */
    private final List<Object[]> otherTouched = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (Object[] o : otherTouched) {
            jdbc.update("UPDATE billing.invoice SET overdue_reminded_at = ?, overdue_reminder_count = ? WHERE id = ?",
                    o[1], o[2], o[0]);
        }
        otherTouched.clear();
        for (UUID id : createdIds) {
            jdbc.update("DELETE FROM billing.invoice_item WHERE invoice_id = ?", id);
            jdbc.update("DELETE FROM billing.invoice WHERE id = ?", id);
        }
        createdIds.clear();
    }

    private UUID invoice(String status, LocalDate dueDate, Instant remindedAt) {
        Invoice inv = new Invoice("INV-OR-" + System.nanoTime(), "OR-" + (System.nanoTime() % 1_000_000),
                "2026-08", status, dueDate.minusDays(10), dueDate, 300_000, null);
        inv.replaceItems(List.of(new InvoiceItem("Phi quan ly", 300_000, (short) 0, "MANAGEMENT")));
        invoices.saveAndFlush(inv);
        createdIds.add(inv.getId());
        if (remindedAt != null) {
            jdbc.update("UPDATE billing.invoice SET overdue_reminded_at = ?, overdue_reminder_count = 1 WHERE id = ?",
                    Timestamp.from(remindedAt), inv.getId());
        }
        return inv.getId();
    }

    private int reminderCount(UUID id) {
        return jdbc.queryForObject("SELECT overdue_reminder_count FROM billing.invoice WHERE id = ?", Integer.class, id);
    }

    private List<DomainEvent> reminderEventsFor(List<UUID> ids) {
        var captor = ArgumentCaptor.forClass(DomainEvent.class);
        verify(outbox, atLeast(0)).record(captor.capture());
        return captor.getAllValues().stream()
                .filter(e -> "invoice.overdue_reminder".equals(e.eventType()))
                .filter(e -> ids.stream().anyMatch(id -> id.toString().equals(e.aggregateId())))
                .toList();
    }

    @Test
    @DisplayName("chi nhac OVERDUE da >= 7 ngay ke tu lan bao/nhac cuoi, va moi lan chay chi nhac mot lan")
    void chonDungHoaDon_vaKhongNhacTrung() {
        LocalDate today = LocalDate.now(DueSoonJob.ZONE);
        Instant now = Instant.now();
        UUID quaHan8NgayChuaNhac = invoice("OVERDUE", today.minusDays(8), null);
        UUID quaHan7NgayChuaNhac = invoice("OVERDUE", today.minusDays(7), null); // bao qua han moi 6 ngay
        UUID nhac8NgayTruoc = invoice("OVERDUE", today.minusDays(30), now.minus(8, ChronoUnit.DAYS));
        UUID nhacDung7NgayTruoc = invoice("OVERDUE", today.minusDays(30),
                today.minusDays(7).atTime(8, 30, 1).atZone(DueSoonJob.ZONE).toInstant());
        UUID nhac2NgayTruoc = invoice("OVERDUE", today.minusDays(30), now.minus(2, ChronoUnit.DAYS));
        UUID chuaQuaHan = invoice("UNPAID", today.minusDays(20), null);
        UUID daTra = invoice("PAID", today.minusDays(20), null);
        List<UUID> all = List.of(quaHan8NgayChuaNhac, quaHan7NgayChuaNhac, nhac8NgayTruoc, nhacDung7NgayTruoc,
                nhac2NgayTruoc, chuaQuaHan, daTra);
        jdbc.query("SELECT id, overdue_reminded_at, overdue_reminder_count FROM billing.invoice WHERE status = 'OVERDUE'",
                rs -> {
                    UUID id = rs.getObject(1, UUID.class);
                    if (!all.contains(id)) otherTouched.add(new Object[]{id, rs.getTimestamp(2), rs.getInt(3)});
                });

        job.remindOverdue();

        assertThat(reminderEventsFor(all)).extracting(DomainEvent::aggregateId).containsExactlyInAnyOrder(
                quaHan8NgayChuaNhac.toString(), nhac8NgayTruoc.toString(), nhacDung7NgayTruoc.toString());
        assertThat(reminderCount(quaHan8NgayChuaNhac)).isEqualTo(1);
        assertThat(reminderCount(nhac8NgayTruoc)).isEqualTo(2);
        assertThat(reminderCount(nhac2NgayTruoc)).isEqualTo(1);
        assertThat(reminderCount(quaHan7NgayChuaNhac)).isZero();
        assertThat(reminderEventsFor(List.of(nhac8NgayTruoc)))
                .singleElement()
                .satisfies(e -> assertThat(((BillingEvent) e).data().toString())
                        .contains("status=OVERDUE").contains("reminderNo=2"));

        job.remindOverdue();

        assertThat(reminderEventsFor(all)).as("chay lai cung ngay khong nhac trung").hasSize(3);
    }
}
