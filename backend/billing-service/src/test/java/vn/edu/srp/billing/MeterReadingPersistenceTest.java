package vn.edu.srp.billing;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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
import vn.edu.srp.billing.dto.ImportResult;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import vn.edu.srp.billing.entity.ApartmentRead;
import vn.edu.srp.billing.repository.ApartmentReadRepository;
import vn.edu.srp.billing.repository.FeeTypeRepository;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.entity.InvoiceItem;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.service.InvoiceService;
import vn.edu.srp.billing.service.MeterReadingService;
import vn.edu.srp.billing.service.MeterReadingServiceTest;
import vn.edu.srp.billing.service.ResidentService;

/** Nhap chi so dien nuoc tren Postgres that: thay dong cu (orphanRemoval), tong moi, mau doc ky truoc. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({InvoiceService.class, ResidentService.class, MeterReadingService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MeterReadingPersistenceTest {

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

    @Autowired MeterReadingService service;
    @Autowired InvoiceRepository invoices;
    @Autowired ApartmentReadRepository apartments;
    @Autowired FeeTypeRepository feeTypes;
    @Autowired JdbcTemplate jdbc;

    private final String s = String.valueOf(System.nanoTime() % 1_000_000);
    private final String canCo = "MR-C" + s, canMoi = "MR-N" + s;
    private Map<String, Object> giaCu;

    @AfterEach
    void cleanUp() {
        for (String p : List.of("2098-11", "2098-12")) {
            jdbc.update("DELETE FROM billing.invoice_item WHERE invoice_id IN (SELECT id FROM billing.invoice WHERE period = ?)", p);
            jdbc.update("DELETE FROM billing.invoice WHERE period = ?", p);
        }
        jdbc.update("DELETE FROM billing.apartment_read WHERE code IN (?, ?)", canCo, canMoi);
        if (giaCu != null) {
            jdbc.update("UPDATE billing.fee_type SET unit_price = ? WHERE code = 'ELECTRIC'", giaCu.get("e"));
            jdbc.update("UPDATE billing.fee_type SET unit_price = ? WHERE code = 'WATER'", giaCu.get("w"));
        }
    }

    @Test
    @DisplayName("nhap that: thay dong dien cu cua hoa don UNPAID, tao hoa don moi; mau dien chi so cu tu ky truoc")
    void nhapVaMau() throws Exception {
        giaCu = Map.of(
                "e", jdbc.queryForObject("SELECT unit_price FROM billing.fee_type WHERE code = 'ELECTRIC'", Long.class),
                "w", jdbc.queryForObject("SELECT unit_price FROM billing.fee_type WHERE code = 'WATER'", Long.class));
        jdbc.update("UPDATE billing.fee_type SET unit_price = 3500 WHERE code = 'ELECTRIC'");
        jdbc.update("UPDATE billing.fee_type SET unit_price = 15000 WHERE code = 'WATER'");
        apartments.save(new ApartmentRead(canCo, "MR", 800_000, "OCCUPIED"));
        apartments.save(new ApartmentRead(canMoi, "MR", 800_000, "OCCUPIED"));
        Invoice inv = new Invoice("INV-MR-" + System.nanoTime(), canCo, "2098-12", "UNPAID",
                LocalDate.now(), LocalDate.of(2098, 12, 15), 1_150_000, null);
        inv.replaceItems(List.of(new InvoiceItem("Phi quan ly", 800_000, (short) 0, "MANAGEMENT"),
                new InvoiceItem("Tiền điện", 350_000, (short) 1, "ELECTRIC", "kWh",
                        BigDecimal.ZERO, BigDecimal.valueOf(100), BigDecimal.valueOf(100), 3_500L)));
        invoices.saveAndFlush(inv);

        var file = MeterReadingServiceTest.xlsx(MeterReadingServiceTest.H,
                new Object[]{canCo, "Điện", 100, 250.5},
                new Object[]{canMoi, "Nước", 10, 13.5});

        assertThat(service.importReadings("2098-12", file, true).created()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM billing.invoice WHERE period = '2098-12'", Long.class))
                .as("dryRun khong ghi").isEqualTo(1);

        ImportResult r = service.importReadings("2098-12", file, false);

        assertThat(r.errors()).isEmpty();
        assertThat(r.updated()).isEqualTo(1);
        assertThat(r.created()).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT fee_type_code, amount FROM billing.invoice_item WHERE invoice_id = ? ORDER BY sort_order",
                inv.getId())).extracting(m -> m.get("fee_type_code") + "=" + m.get("amount"))
                .containsExactly("MANAGEMENT=800000", "ELECTRIC=526750");
        assertThat(jdbc.queryForObject("SELECT total_amount FROM billing.invoice WHERE id = ?", Long.class, inv.getId()))
                .isEqualTo(1_326_750L);
        assertThat(jdbc.queryForMap("SELECT total_amount, due_date, status FROM billing.invoice WHERE apartment_code = ? AND period = '2098-12'",
                canMoi)).containsEntry("total_amount", 52_500L).containsEntry("status", "UNPAID")
                .containsEntry("due_date", java.sql.Date.valueOf("2098-12-15"));

        // Mau ky sau: chi so cu = chi so moi ky 2098-12
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(service.template("2099-01")))) {
            var sheet = wb.getSheetAt(0);
            Double dienCanCo = null;
            for (int i = 1; i <= sheet.getLastRowNum(); i++) {
                var row = sheet.getRow(i);
                if (row.getCell(0).getStringCellValue().equals(canCo) && row.getCell(1).getStringCellValue().equals("Điện")) {
                    dienCanCo = row.getCell(2).getNumericCellValue();
                }
            }
            assertThat(dienCanCo).isEqualTo(250.5);
        }
    }
}
