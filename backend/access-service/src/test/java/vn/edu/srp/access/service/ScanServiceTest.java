package vn.edu.srp.access.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import vn.edu.srp.access.dto.ScanResult;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import vn.edu.srp.access.entity.AccessEvent;
import vn.edu.srp.access.repository.AccessEventRepository;
import vn.edu.srp.access.entity.VisitorRead;
import vn.edu.srp.access.repository.VisitorReadRepository;

/**
 * Tung nhanh cua thu tu kiem o spec muc 4.3, cong voi chuan hoa dau vao va bat buoc
 * "tu choi van phai ghi access_event". Khong dung Import ScanService@DataJpaTest ma khong
 * override propagation: moi test tu rollback rieng, khong can don du lieu tay (khac
 * ScanConcurrencyTest, noi phai tat rollback de hai luong that thay nhau).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(ScanService.class)
class ScanServiceTest {

    @DynamicPropertySource
    static void datasourceProps(DynamicPropertyRegistry registry) {
        String url = System.getenv().getOrDefault("TEST_DB_URL", "jdbc:postgresql://localhost:55432/srp");
        String user = System.getenv().getOrDefault("TEST_DB_USER", "access_user");
        String pass = System.getenv().getOrDefault("TEST_DB_PASSWORD", "access_dev");
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> user);
        registry.add("spring.datasource.password", () -> pass);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.schemas", () -> "access");
        registry.add("spring.flyway.default-schema", () -> "access");
        registry.add("spring.flyway.create-schemas", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> "access");
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "5");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
    }

    @org.springframework.test.context.bean.override.mockito.MockitoBean AlertService alerts;
    @Autowired ScanService scanService;
    @Autowired VisitorReadRepository visitorReads;
    @Autowired AccessEventRepository accessEvents;

    /** Tra vet theo ma: loc tren findAll() thay vi them truy van chi test dung vao repository. */
    private java.util.List<AccessEvent> eventsOf(String identifier) {
        return accessEvents.findAll().stream().filter(e -> identifier.equals(e.getIdentifier())).toList();
    }

    private static final String CODE = "A7K2M9QX3RTV";
    private static final UUID GUARD_ID = UUID.randomUUID();

    private VisitorRead validVisitor(Instant now) {
        return new VisitorRead(CODE, "Nguyen Van Khach", "A1-101", "51H-12345",
                now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.HOURS), "HIEU_LUC");
    }

    @Test
    @DisplayName("buoc 0: chuoi rong sau khi chuan hoa -> thieu ma, van ghi access_event")
    void step0_blankCode_refusedWithThieuMa() {
        int before = eventsOf("").size();
        ScanResult r = scanService.scan("   ", "IN", "CONG_CHINH", GUARD_ID);

        assertThat(r.allowed()).isFalse();
        assertThat(r.reason()).isEqualTo("thieu ma");
        assertThat(eventsOf("")).hasSize(before + 1);

        AccessEvent newest = eventsOf("").stream()
                .max((e1, e2) -> e1.getOccurredAt().compareTo(e2.getOccurredAt()))
                .orElseThrow();
        assertThat(newest.getDecision()).isEqualTo("DENIED");
        assertThat(newest.getNote()).isEqualTo("thieu ma");
    }

    @Test
    @DisplayName("buoc 1: khong co trong visitor_read -> khong tim thay ma, van ghi access_event")
    void step1_unknownCode_refusedWithKhongTimThayMa() {
        ScanResult r = scanService.scan(CODE, "IN", "CONG_CHINH", GUARD_ID);

        assertThat(r.allowed()).isFalse();
        assertThat(r.reason()).isEqualTo("khong tim thay ma");
        assertThat(eventsOf(CODE)).hasSize(1);
    }

    @Test
    @DisplayName("buoc 2: DA_HUY -> luot tham da bi huy, van ghi access_event")
    void step2_cancelled_refusedWithLuotThamDaBiHuy() {
        Instant now = Instant.now();
        visitorReads.saveAndFlush(new VisitorRead(CODE, "Nguyen Van Khach", "A1-101", "51H-12345",
                now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.HOURS), "DA_HUY"));

        ScanResult r = scanService.scan(CODE, "IN", "CONG_CHINH", GUARD_ID);

        assertThat(r.allowed()).isFalse();
        assertThat(r.reason()).isEqualTo("luot tham da bi huy");
        assertThat(eventsOf(CODE)).hasSize(1);
    }

    @Test
    @DisplayName("buoc 3: chua toi hieu_luc_tu -> chua toi gio hen, van ghi access_event")
    void step3_notYetValid_refusedWithChuaToiGioHen() {
        Instant now = Instant.now();
        visitorReads.saveAndFlush(new VisitorRead(CODE, "Nguyen Van Khach", "A1-101", null,
                now.plus(1, ChronoUnit.HOURS), now.plus(2, ChronoUnit.HOURS), "HIEU_LUC"));

        ScanResult r = scanService.scan(CODE, "IN", "CONG_CHINH", GUARD_ID);

        assertThat(r.allowed()).isFalse();
        assertThat(r.reason()).isEqualTo("chua toi gio hen");
        assertThat(eventsOf(CODE)).hasSize(1);
    }

    @Test
    @DisplayName("buoc 4: qua hieu_luc_den -> ma da het han, van ghi access_event")
    void step4_expired_refusedWithMaDaHetHan() {
        Instant now = Instant.now();
        visitorReads.saveAndFlush(new VisitorRead(CODE, "Nguyen Van Khach", "A1-101", null,
                now.minus(2, ChronoUnit.HOURS), now.minus(1, ChronoUnit.HOURS), "HIEU_LUC"));

        ScanResult r = scanService.scan(CODE, "IN", "CONG_CHINH", GUARD_ID);

        assertThat(r.allowed()).isFalse();
        assertThat(r.reason()).isEqualTo("ma da het han");
        assertThat(eventsOf(CODE)).hasSize(1);
    }

    @Test
    @DisplayName("buoc 5: dang trong toa (IN/ALLOWED chua RA) -> khach dang o trong toa, van ghi access_event")
    void step5_dangTrongToa_refused() {
        Instant now = Instant.now();
        visitorReads.saveAndFlush(validVisitor(now));
        accessEvents.saveAndFlush(AccessEvent.allow(CODE, "Nguyen Van Khach", "A1-101", "IN", "CONG_PHU", GUARD_ID));

        ScanResult r = scanService.scan(CODE, "IN", "CONG_CHINH", GUARD_ID);

        assertThat(r.allowed()).isFalse();
        assertThat(r.reason()).isEqualTo("khach dang o trong toa");
        assertThat(eventsOf(CODE)).hasSize(2);
    }

    @Test
    @DisplayName("hop le: ma dung, con hieu luc, chua dung -> ALLOWED va ghi access_event")
    void validCode_allowedAndRecorded() {
        Instant now = Instant.now();
        visitorReads.saveAndFlush(validVisitor(now));

        ScanResult r = scanService.scan(CODE, "IN", "CONG_CHINH", GUARD_ID);

        assertThat(r.allowed()).isTrue();
        assertThat(r.reason()).isNull();
        assertThat(eventsOf(CODE)).hasSize(1);
        AccessEvent saved = eventsOf(CODE).get(0);
        assertThat(saved.getDecision()).isEqualTo("ALLOWED");
        assertThat(saved.getDirection()).isEqualTo("IN");
        assertThat(saved.getGate()).isEqualTo("CONG_CHINH");
        assertThat(saved.getOperatorId()).isEqualTo(GUARD_ID);
    }

    @Test
    @DisplayName("chuan hoa: khoang trang, gach ngang va chu thuong deu tra ve ma dung")
    void normalize_stripsSpacesDashesAndUppercases() {
        Instant now = Instant.now();
        visitorReads.saveAndFlush(validVisitor(now));

        ScanResult r = scanService.scan(" a7k2-m9qx-3rtv ", "IN", "CONG_CHINH", GUARD_ID);

        assertThat(r.allowed()).isTrue();
    }

    @Test
    @DisplayName("thu tu: DA_HUY (buoc 2) phai thang ma da het han (buoc 4) khi ca hai dung")
    void order_cancelledBeatsExpired() {
        Instant now = Instant.now();
        VisitorRead v = new VisitorRead(CODE, "Nguyen Van Khach", "A1-101", null,
                now.minus(2, ChronoUnit.HOURS), now.minus(1, ChronoUnit.HOURS), "DA_HUY");
        visitorReads.saveAndFlush(v);

        ScanResult r = scanService.scan(CODE, "IN", "CONG_CHINH", GUARD_ID);

        assertThat(r.reason()).isEqualTo("luot tham da bi huy");
    }

    @Test
    @DisplayName("OUT: dang trong toa -> ghi RA duoc")
    void raDirection_usesSeparateCheckFromVao() {
        Instant now = Instant.now();
        visitorReads.saveAndFlush(validVisitor(now));
        accessEvents.saveAndFlush(AccessEvent.allow(CODE, "Nguyen Van Khach", "A1-101", "IN", "CONG_CHINH", GUARD_ID));

        ScanResult r = scanService.scan(CODE, "OUT", "CONG_CHINH", GUARD_ID);

        assertThat(r.allowed()).isTrue();
    }

    // ---- spec 2026-10-02 muc 4.4 -----------------------------------------------------------

    private void saveVisitor(String status, Instant from, Instant to) {
        visitorReads.saveAndFlush(new VisitorRead(CODE, "Nguyen Van Khach", "A1-101", null, from, to, status));
    }

    private void enteredEarlier() {
        accessEvents.saveAndFlush(AccessEvent.allow(CODE, "Nguyen Van Khach", "A1-101", "IN", "CONG_CHINH", GUARD_ID));
    }

    @Test
    @DisplayName("IN: CHO_DUYET -> chua duoc duyet, van ghi access_event")
    void in_pending_refused() {
        Instant now = Instant.now();
        saveVisitor("CHO_DUYET", now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.HOURS));

        ScanResult r = scanService.scan(CODE, "IN", "CONG_CHINH", GUARD_ID);

        assertThat(r.allowed()).isFalse();
        assertThat(r.reason()).isEqualTo("chua duoc duyet");
        assertThat(eventsOf(CODE)).hasSize(1);
    }

    @Test
    @DisplayName("IN: TU_CHOI -> luot tham da bi tu choi")
    void in_rejected_refused() {
        Instant now = Instant.now();
        saveVisitor("TU_CHOI", now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.HOURS));

        ScanResult r = scanService.scan(CODE, "IN", "CONG_CHINH", GUARD_ID);

        assertThat(r.reason()).isEqualTo("luot tham da bi tu choi");
    }

    @Test
    @DisplayName("IN thu tu: CHO_DUYET thang chua toi gio hen")
    void in_pendingBeatsNotYetValid() {
        Instant now = Instant.now();
        saveVisitor("CHO_DUYET", now.plus(1, ChronoUnit.HOURS), now.plus(2, ChronoUnit.HOURS));

        ScanResult r = scanService.scan(CODE, "IN", "CONG_CHINH", GUARD_ID);

        assertThat(r.reason()).isEqualTo("chua duoc duyet");
    }

    @Test
    @DisplayName("loi 1: khach o qua gio van ghi RA duoc")
    void out_afterExpiry_allowed() {
        Instant now = Instant.now();
        saveVisitor("HIEU_LUC", now.minus(3, ChronoUnit.HOURS), now.minus(1, ChronoUnit.HOURS));
        enteredEarlier();

        ScanResult r = scanService.scan(CODE, "OUT", "CONG_CHINH", GUARD_ID);

        assertThat(r.allowed()).isTrue();
    }

    @Test
    @DisplayName("loi 1: luot bi huy khi khach dang trong toa van ghi RA duoc")
    void out_afterCancel_allowed() {
        Instant now = Instant.now();
        saveVisitor("DA_HUY", now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.HOURS));
        enteredEarlier();

        ScanResult r = scanService.scan(CODE, "OUT", "CONG_CHINH", GUARD_ID);

        assertThat(r.allowed()).isTrue();
    }

    @Test
    @DisplayName("loi 2: RA khi chua tung VAO -> chua co luot vao, van ghi access_event")
    void out_withoutIn_refused() {
        Instant now = Instant.now();
        saveVisitor("HIEU_LUC", now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.HOURS));

        ScanResult r = scanService.scan(CODE, "OUT", "CONG_CHINH", GUARD_ID);

        assertThat(r.allowed()).isFalse();
        assertThat(r.reason()).isEqualTo("chua co luot vao");
        assertThat(eventsOf(CODE)).hasSize(1);
    }

    @Test
    @DisplayName("RA lan hai -> da ghi ra roi")
    void out_twice_refused() {
        Instant now = Instant.now();
        saveVisitor("HIEU_LUC", now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.HOURS));
        enteredEarlier();
        accessEvents.saveAndFlush(AccessEvent.allow(CODE, "Nguyen Van Khach", "A1-101", "OUT", "CONG_CHINH", GUARD_ID));

        ScanResult r = scanService.scan(CODE, "OUT", "CONG_CHINH", GUARD_ID);

        assertThat(r.reason()).isEqualTo("da ghi ra roi");
    }

    @Test
    @DisplayName("ket qua mang ten va can de bao ve doc cho khach")
    void result_carriesNameAndApartment() {
        Instant now = Instant.now();
        saveVisitor("HIEU_LUC", now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.HOURS));

        ScanResult r = scanService.scan(CODE, "IN", "CONG_CHINH", GUARD_ID);

        assertThat(r.fullName()).isEqualTo("Nguyen Van Khach");
        assertThat(r.apartmentCode()).isEqualTo("A1-101");
    }

    @Test
    void tuChoiGoiCanhBaoVoiEventDaLuu() {
        scanService.scan("KHONGCOMA", "IN", "CONG_CHINH", GUARD_ID);
        org.mockito.Mockito.verify(alerts).tuEventAnToan(org.mockito.ArgumentMatchers.argThat(e ->
                "DENIED".equals(e.getDecision()) && accessEvents.existsById(e.getId())));
    }

    @Test
    @DisplayName("vao/ra nhieu lan trong thoi han: VAO -> RA -> VAO lai -> RA lai deu duoc")
    void vaoRaNhieuLanTrongHan() throws InterruptedException {
        Instant now = Instant.now();
        saveVisitor("HIEU_LUC", now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.HOURS));

        for (String chieu : new String[] {"IN", "OUT", "IN", "OUT"}) {
            Thread.sleep(2);   // occurred_at tang dan de "lan gan nhat" khong bi hoa
            assertThat(scanService.scan(CODE, chieu, "CONG_CHINH", GUARD_ID).allowed()).as(chieu).isTrue();
        }
        assertThat(eventsOf(CODE)).hasSize(4).allMatch(e -> "ALLOWED".equals(e.getDecision()));
    }

    @Test
    @DisplayName("da ra roi nhung ma het han -> khong VAO lai duoc nua")
    void daRaRoiHetHan_khongVaoLai() throws InterruptedException {
        Instant now = Instant.now();
        saveVisitor("HIEU_LUC", now.minus(3, ChronoUnit.HOURS), now.minus(1, ChronoUnit.HOURS));
        enteredEarlier();
        Thread.sleep(2);
        accessEvents.saveAndFlush(AccessEvent.allow(CODE, "Nguyen Van Khach", "A1-101", "OUT", "CONG_CHINH", GUARD_ID));

        ScanResult r = scanService.scan(CODE, "IN", "CONG_CHINH", GUARD_ID);

        assertThat(r.reason()).isEqualTo("ma da het han");
    }

    @Test
    @DisplayName("dang trong toa: chi tinh lan VAO gan nhat chua co RA sau no")
    void dangTrongToa_chiLanVaoGanNhat() throws InterruptedException {
        Instant now = Instant.now();
        saveVisitor("HIEU_LUC", now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.HOURS));

        scanService.scan(CODE, "IN", "CONG_CHINH", GUARD_ID);
        Thread.sleep(2);
        scanService.scan(CODE, "OUT", "CONG_CHINH", GUARD_ID);
        assertThat(scanService.inside()).noneMatch(k -> CODE.equals(k.code()));

        Thread.sleep(2);
        scanService.scan(CODE, "IN", "CONG_CHINH", GUARD_ID);
        assertThat(scanService.inside()).filteredOn(k -> CODE.equals(k.code())).hasSize(1);
    }
}
