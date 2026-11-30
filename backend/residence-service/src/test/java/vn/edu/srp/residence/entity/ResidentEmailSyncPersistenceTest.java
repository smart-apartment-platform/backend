package vn.edu.srp.residence.entity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import vn.edu.srp.residence.service.ApartmentService;
import vn.edu.srp.residence.ExcelTestFiles;
import vn.edu.srp.residence.service.HouseholdInviteService;
import vn.edu.srp.residence.repository.IdentityEventDlqRepository;
import vn.edu.srp.residence.event.IdentityEventListener;
import vn.edu.srp.residence.dto.ImportResult;
import vn.edu.srp.residence.service.OcrService;
import vn.edu.srp.residence.service.ResidentExcelService;
import vn.edu.srp.residence.repository.ResidentRepository;
import vn.edu.srp.residence.service.ResidentService;

/** Dong bo email hai chieu tren Postgres THAT: outbox resident.email_changed + nhan UserEmailChangedEvent. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ApartmentService.class, ResidentService.class, OutboxRecorder.class, ResidentExcelService.class,
        ResidentEmailSyncPersistenceTest.Beans.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ResidentEmailSyncPersistenceTest {

    @DynamicPropertySource
    static void datasourceProps(DynamicPropertyRegistry registry) {
        String url = System.getenv().getOrDefault("TEST_DB_URL", "jdbc:postgresql://localhost:55432/srp");
        String user = System.getenv().getOrDefault("TEST_DB_USER", "residence_user");
        String pass = System.getenv().getOrDefault("TEST_DB_PASSWORD", "residence_dev");
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> user);
        registry.add("spring.datasource.password", () -> pass);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.schemas", () -> "residence");
        registry.add("spring.flyway.default-schema", () -> "residence");
        registry.add("spring.flyway.create-schemas", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> "residence");
        // SQL tho trong test khong ghi schema. May dev chay bang user rieng cua dich vu (search_path do
        // init.sql dat); CI chay bang user `srp` khong co search_path do -> dat cho tung ket noi.
        registry.add("spring.datasource.hikari.connection-init-sql", () -> "SET search_path TO residence");
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "5");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
    }

    @TestConfiguration
    static class Beans {
        @Bean ObjectMapper objectMapper() { return new ObjectMapper(); }
    }

    @MockitoBean OcrService ocr;
    @Autowired ResidentRepository residents;
    @Autowired ResidentService residentService;
    @Autowired ResidentExcelService residentExcel;
    @Autowired IdentityEventDlqRepository dlq;
    @Autowired JdbcTemplate jdbc;

    final char toa = (char) ('A' + ThreadLocalRandom.current().nextInt(26));
    final String block = toa + "8";
    final String code = block + "-" + ThreadLocalRandom.current().nextInt(1000, 9000);
    final String cccd = String.valueOf(ThreadLocalRandom.current().nextLong(100_000_000_000L, 999_999_999_999L));
    final UUID userId = UUID.randomUUID();

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM residence.outbox WHERE payload::text LIKE ? OR payload::text LIKE ?",
                "%" + code + "%", "%" + userId + "%");
        jdbc.update("DELETE FROM residence.resident WHERE apartment_code = ?", code);
        jdbc.update("DELETE FROM residence.apartment WHERE code = ?", code);
    }

    Resident cuDanCoTaiKhoan(String email) {
        jdbc.update("INSERT INTO residence.apartment(id, code, block, floor, area_sqm, bedrooms, bathrooms, status, monthly_fee, created_at)"
                + " VALUES (?, ?, ?, 1, 50, 1, 1, 'OCCUPIED', 0, now())", UUID.randomUUID(), code, block);
        Resident r = new Resident("Le Van C", block, code, null, email, cccd, "MALE", "ACTIVE",
                LocalDate.of(2026, 1, 1), null);
        r.setUserId(userId);
        return residents.save(r);
    }

    List<JsonNode> emailChanged(Resident r) throws Exception {
        ObjectMapper om = new ObjectMapper();
        List<String> rows = jdbc.queryForList(
                "SELECT payload::text FROM residence.outbox WHERE event_type = 'resident.email_changed' AND aggregate_id = ? AND topic = 'resident.events'",
                String.class, r.getId().toString());
        List<JsonNode> res = new java.util.ArrayList<>();
        for (String s : rows) res.add(om.readTree(s));
        return res;
    }

    static final Object[] HEADER = {"Họ tên", "Mã căn hộ", "Số điện thoại", "Email", "Số CCCD", "Giới tính (Nam/Nữ)",
            "Ngày sinh (dd/MM/yyyy)", "Quê quán", "Địa chỉ thường trú", "Ngày vào ở"};

    @Test @DisplayName("nhap Excel doi email cu dan co tai khoan -> outbox resident.email_changed dung payload")
    void nhapExcelDoiEmail() throws Exception {
        Resident r = cuDanCoTaiKhoan("cu@x.vn");
        var file = ExcelTestFiles.xlsx(HEADER,
                new Object[]{"Le Van C", code, null, "moi@x.vn", cccd, "Nam", null, null, null, null});

        ImportResult res = residentExcel.importFile("ADMIN", file, false);

        assertThat(res.errors()).isEmpty();
        assertThat(residents.findById(r.getId()).orElseThrow().getEmail()).isEqualTo("moi@x.vn");
        List<JsonNode> ev = emailChanged(r);
        assertThat(ev).hasSize(1);
        assertThat(ev.get(0).path("data").path("residentId").asText()).isEqualTo(r.getId().toString());
        assertThat(ev.get(0).path("data").path("userId").asText()).isEqualTo(userId.toString());
        assertThat(ev.get(0).path("data").path("email").asText()).isEqualTo("moi@x.vn");
        assertThat(ev.get(0).path("eventType").asText()).isEqualTo("resident.email_changed");

        // nhap lai cung file (email khac hoa thuong cung vay) -> khong phat them
        residentExcel.importFile("ADMIN", ExcelTestFiles.xlsx(HEADER,
                new Object[]{"Le Van C", code, null, "MOI@x.vn", cccd, "Nam", null, null, null, null}), false);
        assertThat(emailChanged(r)).hasSize(1);
    }

    @Test @DisplayName("UserEmailChangedEvent -> cap nhat email ho so; email giong -> khong ghi; khong co ho so -> bo qua")
    void nhanSuKienIdentity() throws Exception {
        Resident r = cuDanCoTaiKhoan("cu@x.vn");
        IdentityEventListener listener = new IdentityEventListener(new ObjectMapper(), residentService, dlq,
                mock(HouseholdInviteService.class));
        long dlqTruoc = dlq.count();

        listener.handle("{\"eventType\":\"UserEmailChangedEvent\",\"userId\":\"" + userId + "\",\"email\":\"tk@x.vn\"}");

        assertThat(residents.findById(r.getId()).orElseThrow().getEmail()).isEqualTo("tk@x.vn");
        assertThat(emailChanged(r)).hasSize(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM residence.outbox WHERE event_type = 'resident.updated' AND aggregate_id = ?",
                Integer.class, r.getId().toString())).isEqualTo(1);

        // vong ve tu identity voi cung email -> no-op
        listener.handle("{\"eventType\":\"UserEmailChangedEvent\",\"userId\":\"" + userId + "\",\"email\":\"TK@x.vn\"}");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM residence.outbox WHERE aggregate_id = ?",
                Integer.class, r.getId().toString())).isEqualTo(2);

        // userId khong co ho so -> bo qua, khong DLQ
        listener.handle("{\"eventType\":\"UserEmailChangedEvent\",\"userId\":\"" + UUID.randomUUID() + "\",\"email\":\"z@x.vn\"}");
        assertThat(dlq.count()).isEqualTo(dlqTruoc);
    }
}
