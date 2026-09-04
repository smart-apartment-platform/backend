package vn.edu.srp.billing;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Kiem chung: Invoice co items ngay lan save dau tien khong vi pham
 * rang buoc NOT NULL cua billing.invoice_item.invoice_id (xem V2__billing.sql).
 * Chay tren Postgres that (khong H2) — @AutoConfigureTestDatabase Replace.NONE.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class InvoicePersistenceTest {

    @DynamicPropertySource
    static void datasourceProps(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",
                () -> "jdbc:postgresql://localhost:55432/srp?currentSchema=billing");
        registry.add("spring.datasource.username", () -> "billing_user");
        registry.add("spring.datasource.password", () -> "billing_dev");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.flyway.enabled", () -> "false");
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> "billing");
    }

    @org.springframework.beans.factory.annotation.Autowired
    private InvoiceRepository invoiceRepository;

    @org.springframework.beans.factory.annotation.Autowired
    private jakarta.persistence.EntityManager entityManager;

    @Test
    void luuHoaDonKemItem_khongViPhamNotNull() {
        Invoice inv = new Invoice(
                "INV-TEST-0001", "A-0101", "2026-08", "UNPAID",
                LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 15), 920000, null);
        inv.replaceItems(List.of(
                new InvoiceItem("Phi quan ly", 800000, (short) 0),
                new InvoiceItem("Phi gui xe", 120000, (short) 1)));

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
