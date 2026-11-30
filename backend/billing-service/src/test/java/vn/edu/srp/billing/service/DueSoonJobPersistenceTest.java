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

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.verify;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.entity.InvoiceItem;
import vn.edu.srp.billing.repository.InvoiceRepository;

/** DueSoonJob tren Postgres that: chon dung khoang [hom nay, hom nay+3], chi mot lan. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({DueSoonInvoiceProcessor.class, DueSoonJob.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DueSoonJobPersistenceTest {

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

    @Autowired DueSoonJob job;
    @Autowired InvoiceRepository invoices;
    @Autowired JdbcTemplate jdbc;

    private final List<UUID> createdIds = new ArrayList<>();
    /** Hoa don co san trong DB dev ma job cung se dat co — tra co ve NULL sau test. */
    private final List<UUID> otherTouchedIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (UUID id : otherTouchedIds) {
            jdbc.update("UPDATE billing.invoice SET due_soon_notified_at = NULL WHERE id = ?", id);
        }
        otherTouchedIds.clear();
        for (UUID id : createdIds) {
            jdbc.update("DELETE FROM billing.invoice_item WHERE invoice_id = ?", id);
            jdbc.update("DELETE FROM billing.invoice WHERE id = ?", id);
        }
        createdIds.clear();
    }

    private UUID invoice(String status, LocalDate dueDate) {
        String apartmentCode = "DS-" + (System.nanoTime() % 1_000_000);
        Invoice inv = new Invoice("INV-DS-" + System.nanoTime(), apartmentCode, "2026-10", status,
                dueDate.minusDays(10), dueDate, 300_000, null);
        inv.replaceItems(List.of(new InvoiceItem("Phi quan ly", 300_000, (short) 0, "MANAGEMENT")));
        invoices.saveAndFlush(inv);
        createdIds.add(inv.getId());
        return inv.getId();
    }

    private boolean notified(UUID id) {
        return jdbc.queryForObject("SELECT due_soon_notified_at IS NOT NULL FROM billing.invoice WHERE id = ?",
                Boolean.class, id);
    }

    private List<String> dueSoonEventsFor(List<UUID> ids) {
        var captor = ArgumentCaptor.forClass(DomainEvent.class);
        verify(outbox, atLeast(0)).record(captor.capture());
        return captor.getAllValues().stream()
                .filter(e -> "invoice.due_soon".equals(e.eventType()))
                .map(DomainEvent::aggregateId)
                .filter(a -> ids.stream().anyMatch(id -> id.toString().equals(a)))
                .toList();
    }

    @Test
    @DisplayName("chi chon UNPAID co han trong [hom nay, hom nay+3], va chi nhac mot lan")
    void chonDungKhoang_vaChiMotLan() {
        LocalDate today = LocalDate.now(DueSoonJob.ZONE);
        UUID homNay = invoice("UNPAID", today);
        UUID baNgay = invoice("UNPAID", today.plusDays(3));
        UUID bonNgay = invoice("UNPAID", today.plusDays(4));
        UUID homQua = invoice("UNPAID", today.minusDays(1));
        UUID daTra = invoice("PAID", today.plusDays(1));
        List<UUID> all = List.of(homNay, baNgay, bonNgay, homQua, daTra);
        otherTouchedIds.addAll(jdbc.queryForList(
                "SELECT id FROM billing.invoice WHERE status = 'UNPAID' AND due_soon_notified_at IS NULL"
                        + " AND due_date BETWEEN ? AND ?", UUID.class, today, today.plusDays(3)));
        otherTouchedIds.removeAll(all);

        job.remindDueSoon();

        assertThat(notified(homNay)).isTrue();
        assertThat(notified(baNgay)).isTrue();
        assertThat(notified(bonNgay)).isFalse();
        assertThat(notified(homQua)).isFalse();
        assertThat(notified(daTra)).isFalse();
        assertThat(dueSoonEventsFor(all)).containsExactlyInAnyOrder(homNay.toString(), baNgay.toString());

        job.remindDueSoon();

        assertThat(dueSoonEventsFor(all)).as("lan chay thu hai khong nhac lai").hasSize(2);
    }
}
