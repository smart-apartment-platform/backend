package vn.edu.srp.billing.entity;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import vn.edu.srp.billing.repository.InvoiceRepository;

/**
 * Kiem chung: Invoice co items ngay lan save dau tien khong vi pham
 * rang buoc NOT NULL cua billing.invoice_item.invoice_id (xem V2__billing.sql).
 * Chay tren Postgres that (khong H2) — @AutoConfigureTestDatabase Replace.NONE.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
public class InvoicePersistenceTest {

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

    @org.springframework.beans.factory.annotation.Autowired
    private InvoiceRepository invoiceRepository;

    @org.springframework.beans.factory.annotation.Autowired
    private jakarta.persistence.EntityManager entityManager;

    @Test
    void sumDue_truPhanDaThuMotPhan() {
        Invoice motPhan = new Invoice("INV-TEST-0101", "Z-DUE", "2026-08", "UNPAID",
                LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 15), 770000, null);
        Invoice conNguyen = new Invoice("INV-TEST-0102", "Z-DUE", "2026-09", "OVERDUE",
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 15), 500000, null);
        Invoice daTra = new Invoice("INV-TEST-0103", "Z-DUE", "2026-07", "PAID",
                LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 15), 300000, null);
        invoiceRepository.saveAndFlush(motPhan);
        invoiceRepository.saveAndFlush(conNguyen);
        invoiceRepository.saveAndFlush(daTra);
        entityManager.persist(new Payment(motPhan.getId(), 100000, "MANUAL", "SUCCEEDED", null));
        entityManager.persist(new Payment(motPhan.getId(), 50000, "MOMO", "FAILED", null));
        entityManager.persist(new Payment(daTra.getId(), 300000, "MANUAL", "SUCCEEDED", null));
        entityManager.flush();

        // 770k - 100k da thu + 500k; hoa don PAID va payment FAILED khong tinh.
        assertThat(invoiceRepository.sumDue("Z-DUE")).isEqualTo(1_170_000L);
    }

    @Test
    void savesInvoiceWithItems_doesNotViolateNotNull() {
        Invoice inv = new Invoice(
                "INV-TEST-0001", "A-0101", "2026-08", "UNPAID",
                LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 15), 920000, null);
        inv.replaceItems(List.of(
                new InvoiceItem("Phi quan ly", 800000, (short) 0, "MANAGEMENT"),
                new InvoiceItem("Phi gui xe", 120000, (short) 1, "PARKING")));

        invoiceRepository.saveAndFlush(inv);
        entityManager.clear();

        Optional<Invoice> loaded = invoiceRepository.findById(inv.getId());
        assertThat(loaded).isPresent();
        List<InvoiceItem> items = loaded.get().getItems();
        assertThat(items).hasSize(2);
        assertThat(items.get(0).getName()).isEqualTo("Phi quan ly");
        assertThat(items.get(0).getAmount()).isEqualTo(800000);
        assertThat(items.get(1).getName()).isEqualTo("Phi gui xe");
        assertThat(items.get(1).getAmount()).isEqualTo(120000);
    }
}
