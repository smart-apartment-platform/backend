package vn.edu.srp.billing;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.billing.dto.AutoRunResponse;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import vn.edu.srp.billing.entity.ApartmentRead;
import vn.edu.srp.billing.repository.ApartmentReadRepository;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.service.AutoInvoiceService;
import vn.edu.srp.billing.service.DueSoonJob;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.entity.InvoiceItem;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.service.InvoiceService;
import vn.edu.srp.billing.service.ResidentService;

/** Tu tao hoa don hang thang (#4) tren Postgres that: idempotent, UNIQUE(period) chan chay doi. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({InvoiceService.class, ResidentService.class, AutoInvoiceService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AutoInvoicePersistenceTest {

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

    @Autowired AutoInvoiceService service;
    @Autowired InvoiceRepository invoices;
    @Autowired ApartmentReadRepository apartments;
    @Autowired JdbcTemplate jdbc;

    // Ky xa trong tuong lai: khong dung hoa don/lan chay that nao.
    private static final YearMonth KY = YearMonth.of(2099, 1);
    private final String suffix = String.valueOf(System.nanoTime() % 1_000_000);
    private final String canMoi = "AG-N" + suffix;
    private final String canDaCo = "AG-C" + suffix;
    private final List<String> periods = new ArrayList<>(List.of("2099-01", "2099-02"));
    private boolean insertedCurrentRun;

    @AfterEach
    void cleanUp() {
        for (String p : periods) {
            jdbc.update("DELETE FROM billing.invoice_item WHERE invoice_id IN (SELECT id FROM billing.invoice WHERE period = ?)", p);
            jdbc.update("DELETE FROM billing.invoice WHERE period = ?", p);
            jdbc.update("DELETE FROM billing.auto_generate_run WHERE period = ?", p);
        }
        if (insertedCurrentRun) {
            jdbc.update("DELETE FROM billing.auto_generate_run WHERE period = ?", YearMonth.now(DueSoonJob.ZONE).toString());
        }
        jdbc.update("DELETE FROM billing.apartment_read WHERE code IN (?, ?)", canMoi, canDaCo);
    }

    private void seedApartments() {
        apartments.save(new ApartmentRead(canMoi, "AG", 700_000, "OCCUPIED"));
        apartments.save(new ApartmentRead(canDaCo, "AG", 700_000, "OCCUPIED"));
        Invoice existing = new Invoice("INV-AG-" + System.nanoTime(), canDaCo, KY.toString(), "UNPAID",
                LocalDate.now(), LocalDate.of(2099, 1, 10), 1, null);
        existing.replaceItems(List.of(new InvoiceItem("Phi quan ly", 1, (short) 0, "MANAGEMENT")));
        invoices.saveAndFlush(existing);
    }

    private long invoiceCount(String code, String period) {
        return jdbc.queryForObject("SELECT count(*) FROM billing.invoice WHERE apartment_code = ? AND period = ?",
                Long.class, code, period);
    }

    @Test
    @DisplayName("tao hoa don cho can chua co, bo qua can da co; chay lai cung ky -> khong tao gi")
    void idempotent_vaChanChayLai() {
        seedApartments();

        Optional<AutoRunResponse> first = service.run(KY, "AUTO");

        assertThat(first).isPresent();
        AutoRunResponse r = first.get();
        assertThat(r.period()).isEqualTo("2099-01");
        assertThat(r.trigger()).isEqualTo("AUTO");
        assertThat(r.error()).isNull();
        assertThat(r.finishedAt()).isNotNull();
        assertThat(r.createdCount()).isGreaterThanOrEqualTo(1);
        assertThat(r.skippedCount()).isGreaterThanOrEqualTo(1);
        assertThat(invoiceCount(canMoi, "2099-01")).isEqualTo(1);
        assertThat(invoiceCount(canDaCo, "2099-01")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT due_date FROM billing.invoice WHERE apartment_code = ? AND period = ?",
                LocalDate.class, canMoi, "2099-01")).isEqualTo(LocalDate.of(2099, 1, 15));

        assertThat(service.run(KY, "MANUAL")).as("ky da chay").isEmpty();
        assertThat(invoiceCount(canMoi, "2099-01")).isEqualTo(1);
        assertThat(service.recentRuns()).extracting(AutoRunResponse::period).contains("2099-01");
    }

    @Test
    @DisplayName("hai lan chay dong thoi cung ky -> dung mot lan duoc chay (UNIQUE period)")
    void chayDongThoi_chiMotLan() throws Exception {
        seedApartments();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CyclicBarrier barrier = new CyclicBarrier(2);
            Callable<Boolean> task = () -> { barrier.await(10, TimeUnit.SECONDS); return service.run(KY, "AUTO").isPresent(); };
            Future<Boolean> a = pool.submit(task);
            Future<Boolean> b = pool.submit(task);
            assertThat(List.of(a.get(30, TimeUnit.SECONDS), b.get(30, TimeUnit.SECONDS))).containsExactlyInAnyOrder(true, false);
        } finally {
            pool.shutdownNow();
        }
        assertThat(invoiceCount(canMoi, "2099-01")).isEqualTo(1);
    }

    @Test
    @DisplayName("lan chay truoc loi -> cho chay lai, xoa loi")
    void lanTruocLoi_choChayLai() {
        jdbc.update("INSERT INTO billing.auto_generate_run (id, period, started_at, finished_at, error, trigger) "
                + "VALUES (gen_random_uuid(), '2099-02', now(), now(), 'mat ket noi', 'AUTO')");

        Optional<AutoRunResponse> r = service.run(YearMonth.of(2099, 2), "MANUAL");

        assertThat(r).isPresent();
        assertThat(r.get().error()).isNull();
        assertThat(r.get().trigger()).isEqualTo("MANUAL");
    }

    @Test
    @DisplayName("run-now khi ky hien tai da chay -> 409")
    void runNow_kyDaChay_409() {
        insertedCurrentRun = jdbc.update("INSERT INTO billing.auto_generate_run (id, period, started_at, finished_at, "
                + "created_count, skipped_count, trigger) VALUES (gen_random_uuid(), ?, now(), now(), 0, 0, 'AUTO') "
                + "ON CONFLICT (period) DO NOTHING", YearMonth.now(DueSoonJob.ZONE).toString()) == 1;

        assertThatThrownBy(() -> service.runNow())
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    @DisplayName("han thanh toan = ngay due-day cua ky, thang ngan lay ngay cuoi")
    void dueDate() {
        assertThat(AutoInvoiceService.dueDate(YearMonth.of(2026, 2), 31, LocalDate.of(2026, 2, 1))).isEqualTo(LocalDate.of(2026, 2, 28));
        assertThat(AutoInvoiceService.dueDate(YearMonth.of(2026, 3), 15, LocalDate.of(2026, 3, 1))).isEqualTo(LocalDate.of(2026, 3, 15));
    }
}
