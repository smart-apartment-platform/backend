package vn.edu.srp.billing.entity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import vn.edu.srp.billing.dto.RevenueSummaryResponse;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import vn.edu.srp.billing.repository.ApartmentReadRepository;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.repository.FeeTypeRepository;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.service.InvoiceService;
import vn.edu.srp.billing.repository.PaymentRepository;
import vn.edu.srp.billing.repository.ResidentReadRepository;
import vn.edu.srp.billing.service.ResidentService;

/**
 * Loc danh sach hoa don theo trang thai va tong hop theo ky, chay tren Postgres that
 * (TEST_DB_URL tro toi DB nhap), transaction cuon lai sau moi test.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class InvoiceFilterTest {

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
    }

    @Autowired InvoiceRepository invoices;
    @Autowired PaymentRepository payments;

    private InvoiceService service() {
        return new InvoiceService(invoices, payments, mock(ApartmentReadRepository.class),
                mock(FeeTypeRepository.class), mock(OutboxRecorder.class),
                new ResidentService(mock(ResidentReadRepository.class)));
    }

    private Invoice luu(String code, String apt, String period, String status, long total) {
        Invoice inv = new Invoice(code, apt, period, status, LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 15), total, null);
        inv.replaceItems(List.of(new InvoiceItem("Phi", total, (short) 0, "MANAGEMENT")));
        return invoices.saveAndFlush(inv);
    }

    private void dungDuLieu() {
        Invoice a = luu("INV-F-1", "F-101", "2026-09", "PAID", 1_000_000);
        luu("INV-F-2", "F-102", "2026-10", "UNPAID", 2_000_000);
        luu("INV-F-3", "F-103", "2026-10", "OVERDUE", 500_000);
        luu("INV-F-4", "F-104", "2026-10", "CANCELLED", 700_000);
        payments.saveAndFlush(new Payment(a.getId(), 1_000_000, "MANUAL", "SUCCEEDED", "ORD-F-1"));
    }

    @Test @DisplayName("list loc status UNPAID,OVERDUE; khong truyen thi nhu cu")
    void locTrangThai() {
        dungDuLieu();
        var loc = service().list("MANAGER", List.of("UNPAID", "overdue"), null, null, 0, 20);
        assertThat(loc.items()).extracting("status").containsOnly("UNPAID", "OVERDUE").hasSize(2);

        assertThat(service().list("MANAGER", null, null, null, 0, 20).items()).hasSize(4);
        assertThat(service().list("MANAGER", List.of(), null, null, 0, 20).items()).hasSize(4);
    }

    @Test @DisplayName("list loc theo can (khong phan biet hoa thuong) va ky, ket hop duoc voi status")
    void locCanVaKy() {
        dungDuLieu();
        assertThat(service().list("MANAGER", null, "f-102", "2026-10", 0, 20).items())
                .extracting("code").containsExactly("INV-F-2");
        assertThat(service().list("MANAGER", null, null, "2026-10", 0, 20).total()).isEqualTo(3);
        assertThat(service().list("MANAGER", List.of("OVERDUE"), null, "2026-10", 0, 20).items())
                .extracting("code").containsExactly("INV-F-3");
        assertThat(service().list("MANAGER", null, "F-101", "2026-10", 0, 20).items()).isEmpty();
    }

    @Test @DisplayName("status la -> 400")
    void trangThaiLa() {
        assertThatThrownBy(() -> service().list("MANAGER", List.of("UNPAID", "BOGUS"), null, null, 0, 20))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test @DisplayName("summary theo ky: chi tinh hoa don ky do, bo CANCELLED khoi tien")
    void tongHopTheoKy() {
        dungDuLieu();
        RevenueSummaryResponse r = service().revenueSummary("MANAGER", "2026-10");
        assertThat(r.totalInvoices()).isEqualTo(3);
        assertThat(r.unpaidInvoices()).isEqualTo(1);
        assertThat(r.overdueInvoices()).isEqualTo(1);
        assertThat(r.cancelledInvoices()).isEqualTo(1);
        assertThat(r.paidInvoices()).isZero();
        assertThat(r.billedAmount()).isEqualTo(2_500_000L);
        assertThat(r.collectedAmount()).isZero();

        RevenueSummaryResponse thang9 = service().revenueSummary("MANAGER", "2026-09");
        assertThat(thang9.billedAmount()).isEqualTo(1_000_000L);
        assertThat(thang9.collectedAmount()).isEqualTo(1_000_000L);
        assertThat(thang9.outstandingAmount()).isZero();
    }

    @Test @DisplayName("summary khong co period: tinh toan bo nhu cu")
    void tongHopToanBo() {
        dungDuLieu();
        RevenueSummaryResponse r = service().revenueSummary("MANAGER", null);
        assertThat(r.totalInvoices()).isEqualTo(4);
        assertThat(r.billedAmount()).isEqualTo(3_500_000L);
        assertThat(r.collectedAmount()).isEqualTo(1_000_000L);
    }

    @Test @DisplayName("period sai dinh dang -> 400")
    void kySai() {
        for (String ky : List.of("2026-13", "2026/10", "10-2026", "abc"))
            assertThatThrownBy(() -> service().revenueSummary("MANAGER", ky))
                    .isInstanceOfSatisfying(ApiException.class,
                            e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }
}
