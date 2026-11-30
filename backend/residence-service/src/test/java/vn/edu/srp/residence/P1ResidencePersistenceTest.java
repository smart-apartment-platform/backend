package vn.edu.srp.residence;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import vn.edu.srp.residence.entity.Apartment;
import vn.edu.srp.residence.service.ApartmentExcelService;
import vn.edu.srp.residence.repository.ApartmentRepository;
import vn.edu.srp.residence.service.ApartmentService;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.dto.ConfirmCccdRequest;
import vn.edu.srp.residence.dto.ImportResult;
import vn.edu.srp.residence.service.NotificationEmailService;
import vn.edu.srp.residence.service.OcrService;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.service.ResidentExcelService;
import vn.edu.srp.residence.entity.ResidentNotification;
import vn.edu.srp.residence.repository.ResidentNotificationRepository;
import vn.edu.srp.residence.repository.ResidentRepository;
import vn.edu.srp.residence.service.ResidentService;

/** P1 tren Postgres THAT: V38, email sau commit (#2), nhap Excel tat-ca-hoac-khong (#5). */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ApartmentService.class, ResidentService.class, OutboxRecorder.class,
        ApartmentExcelService.class, ResidentExcelService.class, P1ResidencePersistenceTest.Beans.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class P1ResidencePersistenceTest {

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

        /** Executor dong bo de kiem duoc ngay sau commit. */
        @Bean NotificationEmailService notificationEmailService(JavaMailSender mail, ResidentRepository residents) {
            return new NotificationEmailService(mail, residents, true, "SmartRes <no-reply@smartres.local>",
                    "http://web.test", Runnable::run);
        }
    }

    @MockitoBean JavaMailSender mail;
    @MockitoBean OcrService ocr;
    @Autowired ResidentNotificationRepository notifications;
    @Autowired ResidentRepository residents;
    @Autowired ResidentService residentService;
    @Autowired ApartmentRepository apartments;
    @Autowired ApartmentExcelService apartmentExcel;
    @Autowired ResidentExcelService residentExcel;
    @Autowired PlatformTransactionManager txm;
    @Autowired JdbcTemplate jdbc;

    final char toa = (char) ('A' + ThreadLocalRandom.current().nextInt(26));
    final String block = toa + "9";
    final int base = ThreadLocalRandom.current().nextInt(1000, 9000);
    String code(int i) { return block + "-" + (base + i); }
    final String cccd1 = String.valueOf(ThreadLocalRandom.current().nextLong(100_000_000_000L, 999_999_999_999L));

    static final String ADMIN = "ADMIN";

    @BeforeEach
    void setUp() {
        when(mail.createMimeMessage()).thenAnswer(i -> new MimeMessage(Session.getInstance(new Properties())));
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM residence.resident_notification WHERE apartment_code LIKE ?", block + "-%");
        jdbc.update("DELETE FROM residence.outbox WHERE payload::text LIKE ?", "%" + block + "-%");
        jdbc.update("DELETE FROM residence.resident WHERE apartment_code LIKE ?", block + "-%");
        jdbc.update("DELETE FROM residence.apartment WHERE code LIKE ?", block + "-%");
    }

    Resident cuDan(String email) {
        jdbc.update("INSERT INTO residence.apartment(id, code, block, floor, area_sqm, bedrooms, bathrooms, status, monthly_fee, created_at)"
                + " VALUES (?, ?, ?, 1, 50, 1, 1, 'VACANT', 0, now())", UUID.randomUUID(), code(0), block);
        return residents.save(new Resident("Tran B", block, code(0), null, email, null, "MALE", "ACTIVE",
                LocalDate.of(2026, 1, 1), null));
    }

    @Test
    void ocrFailureIsPersistedAndCannotConfirmPreviousPendingSession() {
        cuDan("qa@x.vn");
        UUID userId = UUID.randomUUID();
        Resident r = new Resident("QA CCCD", block, code(0), null, null, cccd1, "MALE", "ACTIVE",
                LocalDate.of(2026, 1, 1), null);
        r.setUserId(userId);
        r.setVerificationStatus("PENDING_VERIFICATION");
        residents.saveAndFlush(r);
        when(ocr.ocr(any(), any())).thenThrow(new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "QA offline"));
        var file = new MockMultipartFile("image", "cccd.jpg", "image/jpeg", new byte[]{1});

        assertThatThrownBy(() -> residentService.ocrCccd(userId, file, file)).isInstanceOf(ApiException.class);
        assertThat(jdbc.queryForObject("SELECT verification_status FROM residence.resident WHERE id = ?", String.class, r.getId()))
                .isEqualTo("VERIFICATION_FAILED");
        assertThatThrownBy(() -> residentService.confirmCccd(userId,
                new vn.edu.srp.residence.dto.ConfirmCccdRequest(cccd1, "QA CCCD", null, null, null, null, null, null, null)))
                .isInstanceOf(ApiException.class).hasMessageContaining("Can quet OCR");
    }

    // ---------------------------------------------------------------- #2

    @Test @DisplayName("V38: email_notifications mac dinh TRUE va map duoc vao Resident")
    void v38() {
        Resident r = cuDan("a@x.vn");
        assertThat(jdbc.queryForObject("SELECT email_notifications FROM residence.resident WHERE id = ?", Boolean.class, r.getId())).isTrue();
        r.setEmailNotifications(false);
        residents.save(r);
        assertThat(residents.findById(r.getId()).orElseThrow().isEmailNotifications()).isFalse();
    }

    @Test @DisplayName("luu thong bao trong transaction da commit -> gui email; rollback -> khong gui")
    void emailSauCommit() {
        cuDan("a@x.vn");
        TransactionTemplate tx = new TransactionTemplate(txm);

        tx.executeWithoutResult(s -> {
            notifications.save(new ResidentNotification("PERSONAL", null, code(0), "Rollback", "x", "X"));
            s.setRollbackOnly();
        });
        verify(mail, never()).send(any(MimeMessage.class));

        tx.executeWithoutResult(s -> notifications.save(new ResidentNotification("PERSONAL", null, code(0), "Commit", "x", "X")));
        verify(mail, times(1)).send(any(MimeMessage.class));

        // saveAll (lich bao tri theo toa) cung di qua cung mot cho
        tx.executeWithoutResult(s -> notifications.saveAll(List.of(
                new ResidentNotification("PERSONAL", null, code(0), "T1", "x", "X"),
                new ResidentNotification("PERSONAL", null, code(0), "T2", "x", "X"))));
        verify(mail, times(3)).send(any(MimeMessage.class));
    }

    // ---------------------------------------------------------------- #5 can ho

    static final Object[] HEADER_CAN = {"Mã căn hộ", "Tòa", "Tầng", "Diện tích (m2)", "Phòng ngủ", "Phòng tắm",
            "Trạng thái (Đang ở/Trống/Bảo trì)", "Phí quản lý/tháng"};

    @Test @DisplayName("nhap can ho: dryRun khong ghi; that thi tao + cap nhat qua ApartmentService (co outbox)")
    void nhapCanHo() {
        var file = ExcelTestFiles.xlsx(HEADER_CAN,
                new Object[]{code(1), block, 1, 65.5, 2, 1, "Trống", 3500000},
                new Object[]{},
                new Object[]{code(2), "", 2, "70", "3", "2", "Bảo trì", "4.000.000"});

        ImportResult dry = apartmentExcel.importFile(ADMIN, file, true);
        assertThat(dry.errors()).isEmpty();
        assertThat(dry.dryRun()).isTrue();
        assertThat(dry.total()).isEqualTo(2);
        assertThat(dry.created()).isEqualTo(2);
        assertThat(apartments.existsByCode(code(1))).isFalse();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM residence.outbox WHERE payload::text LIKE ?", Integer.class,
                "%" + code(1) + "%")).isZero();

        ImportResult real = apartmentExcel.importFile(ADMIN, file, false);
        assertThat(real.errors()).isEmpty();
        assertThat(real.created()).isEqualTo(2);
        Apartment a2 = apartments.findByCode(code(2)).orElseThrow();
        assertThat(a2.getBlock()).isEqualTo(block);   // suy tu ma can khi bo trong
        assertThat(a2.getStatus()).isEqualTo("MAINTENANCE");
        assertThat(a2.getMonthlyFee()).isEqualTo(4_000_000L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM residence.outbox WHERE event_type = 'apartment.registered' AND payload::text LIKE ?",
                Integer.class, "%" + code(1) + "%")).isEqualTo(1);

        // Cot dao thu tu, chi co cot can doi: khop theo TIEU DE, cot thieu giu nguyen
        var update = ExcelTestFiles.xlsx(new Object[]{"Phí quản lý/tháng", "mã căn hộ "},
                new Object[]{5000000, code(1)});
        ImportResult up = apartmentExcel.importFile(ADMIN, update, false);
        assertThat(up.errors()).isEmpty();
        assertThat(up.updated()).isEqualTo(1);
        Apartment a1 = apartments.findByCode(code(1)).orElseThrow();
        assertThat(a1.getMonthlyFee()).isEqualTo(5_000_000L);
        assertThat(a1.getBedrooms()).isEqualTo((short) 2);

        List<List<String>> xuat = ExcelTestFiles.read(apartmentExcel.export(ADMIN));
        assertThat(xuat.get(0)).containsExactly(java.util.Arrays.stream(HEADER_CAN).map(Object::toString).toArray(String[]::new));
        assertThat(xuat).anySatisfy(r -> assertThat(r).startsWith(code(2), block, "2"));
    }

    @Test @DisplayName("nhap can ho co mot dong loi -> khong ghi dong nao, loi theo dong/cot tieng Viet")
    void nhapCanHoLoi() {
        var file = ExcelTestFiles.xlsx(HEADER_CAN,
                new Object[]{code(1), block, 1, 65, 2, 1, "Trống", 3500000},
                new Object[]{"sai ma", block, 0, -1, 2, 1, "Đang sửa", 1},
                new Object[]{code(1), block, 1, 65, 2, 1, "Trống", 1});

        ImportResult res = apartmentExcel.importFile(ADMIN, file, false);

        assertThat(apartments.existsByCode(code(1))).isFalse();
        assertThat(res.created()).isZero();
        assertThat(res.errors()).extracting(ImportResult.RowError::row, ImportResult.RowError::column)
                .contains(org.assertj.core.groups.Tuple.tuple(3, "Mã căn hộ"), org.assertj.core.groups.Tuple.tuple(3, "Tầng"),
                        org.assertj.core.groups.Tuple.tuple(3, "Diện tích (m2)"), org.assertj.core.groups.Tuple.tuple(3, "Trạng thái (Đang ở/Trống/Bảo trì)"),
                        org.assertj.core.groups.Tuple.tuple(4, "Mã căn hộ"));
        assertThat(res.errors()).allSatisfy(e -> assertThat(e.message()).isNotBlank());
    }

    // ---------------------------------------------------------------- #5 cu dan

    static final Object[] HEADER_CU_DAN = {"Họ tên", "Mã căn hộ", "Số điện thoại", "Email", "Số CCCD", "Giới tính (Nam/Nữ)",
            "Ngày sinh (dd/MM/yyyy)", "Quê quán", "Địa chỉ thường trú", "Ngày vào ở"};

    @Test @DisplayName("nhap cu dan: tao qua ResidentService (outbox resident.registered, can thanh OCCUPIED), cap nhat theo CCCD roi theo ten+can")
    void nhapCuDan() {
        cuDan(null);   // tao can code(0) + mot cu dan "Tran B" khong CCCD
        var file = ExcelTestFiles.xlsx(HEADER_CU_DAN,
                new Object[]{"Nguyễn Thị Hoa", code(0), "0901234567", "hoa@x.vn", cccd1, "Nữ", "05/03/1990", "Huế", "1 Lê Lợi", "01/10/2026"},
                new Object[]{"Tran B", code(0), 901111111, null, null, "Nam", null, null, null, null});

        ImportResult dry = residentExcel.importFile(ADMIN, file, true);
        assertThat(dry.errors()).isEmpty();
        assertThat(dry.created()).isEqualTo(1);
        assertThat(dry.updated()).isEqualTo(1);
        assertThat(residents.findByIdCard(cccd1)).isEmpty();

        ImportResult real = residentExcel.importFile(ADMIN, file, false);
        assertThat(real.errors()).isEmpty();
        Resident hoa = residents.findByIdCard(cccd1).orElseThrow();
        assertThat(hoa.getGender()).isEqualTo("FEMALE");
        assertThat(hoa.getBlock()).isEqualTo(block);
        assertThat(hoa.getDateOfBirth()).isEqualTo(LocalDate.of(1990, 3, 5));
        assertThat(hoa.getHometown()).isEqualTo("Huế");
        assertThat(hoa.getJoinDate()).isEqualTo(LocalDate.of(2026, 10, 1));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM residence.outbox WHERE event_type = 'resident.registered' AND aggregate_id = ?",
                Integer.class, hoa.getId().toString())).isEqualTo(1);
        assertThat(apartments.findByCode(code(0)).orElseThrow().getStatus()).isEqualTo("OCCUPIED");
        Resident tranB = residents.findAllByApartmentCodeAndStatus(code(0), "ACTIVE").stream()
                .filter(r -> r.getFullName().equals("Tran B")).findFirst().orElseThrow();
        assertThat(tranB.getPhone()).isEqualTo("0901111111");   // o so mat so 0 dau -> tu bu lai

        List<List<String>> xuat = ExcelTestFiles.read(residentExcel.export(ADMIN));
        assertThat(xuat.get(0)).hasSize(10).startsWith("Họ tên", "Mã căn hộ");
        assertThat(xuat).anySatisfy(r -> assertThat(r).startsWith("Nguyễn Thị Hoa", code(0), "0901234567", "hoa@x.vn", cccd1, "Nữ", "05/03/1990"));
    }

    @Test @DisplayName("nhap cu dan co dong loi -> khong tao ai")
    void nhapCuDanLoi() {
        cuDan(null);
        var file = ExcelTestFiles.xlsx(HEADER_CU_DAN,
                new Object[]{"Nguyễn Thị Hoa", code(0), "0901234567", "hoa@x.vn", cccd1, "Nữ", null, null, null, null},
                new Object[]{"Le C", "Z9-0000", "12345", "khong-email", "12", "Khác", "31/02/1990", null, null, null},
                new Object[]{"Le D", code(0), null, null, cccd1, "Nam", null, null, null, null});

        ImportResult res = residentExcel.importFile(ADMIN, file, false);

        assertThat(residents.findByIdCard(cccd1)).isEmpty();
        assertThat(res.errors()).extracting(ImportResult.RowError::row, ImportResult.RowError::column)
                .contains(org.assertj.core.groups.Tuple.tuple(3, "Mã căn hộ"), org.assertj.core.groups.Tuple.tuple(3, "Số điện thoại"),
                        org.assertj.core.groups.Tuple.tuple(3, "Email"), org.assertj.core.groups.Tuple.tuple(3, "Số CCCD"),
                        org.assertj.core.groups.Tuple.tuple(3, "Giới tính (Nam/Nữ)"), org.assertj.core.groups.Tuple.tuple(3, "Ngày sinh (dd/MM/yyyy)"),
                        org.assertj.core.groups.Tuple.tuple(4, "Số CCCD"));
    }

    @Test @DisplayName("thieu cot bat buoc -> loi dong 1")
    void thieuCot() {
        ImportResult res = residentExcel.importFile(ADMIN, ExcelTestFiles.xlsx(new Object[]{"Họ tên"}, new Object[]{"A"}), true);
        assertThat(res.errors()).extracting(ImportResult.RowError::row, ImportResult.RowError::column)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(1, "Mã căn hộ"));
    }
}
