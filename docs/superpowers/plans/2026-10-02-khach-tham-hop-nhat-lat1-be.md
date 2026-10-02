# Khách thăm hợp nhất — Lát 1 (Backend) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Đưa hệ thống khách B (`visitor` + `ScanService`) thành backend dùng được: có luồng duyệt, khách vãng lai kèm cư dân xác nhận hoặc bảo vệ ghi đè, quét vào/ra qua gateway, và danh sách khách đang trong tòa.

**Architecture:** residence-service sở hữu lượt khách và trạng thái duyệt (`CHO_DUYET → HIEU_LUC | TU_CHOI | DA_HUY`). Mỗi lần chuyển trạng thái, residence phát một sự kiện outbox mang đủ summary kèm `status` lên `visitor.events`. access-service upsert sự kiện đó vào `visitor_read`, rồi `ScanService` đối chiếu cục bộ trên bảng này, không gọi đồng bộ sang residence. Gateway mở `/residence/visitors/**` cho SECURITY và RESIDENT; kiểm tra quyền theo từng bản ghi nằm trong service.

**Tech Stack:** Java 21, Spring Boot 3, Spring Data JPA (Hibernate 6), Flyway, PostgreSQL, Kafka (outbox), Spring Cloud Gateway (WebFlux), JUnit 5, Mockito, AssertJ.

**Spec:** `docs/superpowers/specs/2026-10-02-khach-tham-hop-nhat-design.md`

## Global Constraints

- Giá trị trạng thái lưu DB: `CHO_DUYET | HIEU_LUC | TU_CHOI | DA_HUY` (chính xác, viết hoa, không dấu).
- Giá trị `cach_duyet`: `QUAN_LY | CU_DAN | BAO_VE_GOI_DIEN`.
- Giá trị `tao_boi` giữ nguyên: `CU_DAN | BAO_VE`.
- Tên khóa JSON bằng tiếng Anh (`decision`, `reason`, `note`, `approvalMethod`, `approvedAt`, `rejectReason`, `expired`, `code`, `direction`, `gate`, `allowed`, `fullName`, `apartmentCode`, `enteredAt`, `validTo`, `overdue`).
- Lý do từ chối khi quét viết không dấu, chữ thường, đúng nguyên văn: `thieu ma`, `khong tim thay ma`, `luot tham da bi huy`, `chua duoc duyet`, `luot tham da bi tu choi`, `chua toi gio hen`, `ma da het han`, `ma da duoc su dung`, `chua co luot vao`, `da ghi ra roi`.
- Migration mới: residence `V23__visitor_duyet.sql`, access `V7__visitor_read_trang_thai.sql`. Không sửa migration cũ.
- Test chạm DB: `@DataJpaTest` + `@AutoConfigureTestDatabase(replace = Replace.NONE)`, cấu hình đặt trong `@DynamicPropertySource` của chính lớp test. **Không** tạo `src/test/resources/application.yml`.
- DB test mặc định `jdbc:postgresql://localhost:55432/srp`. Phải bật hạ tầng trước: `docker compose -f docker-compose.infra.yml up -d` (chạy ở gốc repo).
- Lệnh Maven chạy trong thư mục `backend/`.
- Commit message theo mẫu `feat:[BE][<Dich vu>] <mo ta khong dau>`, kết thúc bằng dòng `Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>`.
- Làm trên nhánh `feat/khach-tham-hop-nhat`.

---

## File Structure

**residence-service** (`backend/residence-service/src/main/java/vn/edu/srp/residence/`)

| File | Thay đổi | Trách nhiệm |
|---|---|---|
| `resources/db/migration/V23__visitor_duyet.sql` | tạo | 4 trạng thái, cột duyệt, CHECK nhất quán, nới `ghi_chu` |
| `Visitor.java` | sửa | hằng số trạng thái; cột duyệt; mặc định `CHO_DUYET` |
| `VisitorRepository.java` | sửa | `decideIfPending` (chuyển trạng thái nguyên tử), `findMine`, `findByFilter` thêm `createdBy` + lọc giao nhau |
| `VisitorEvent.java` | sửa | thêm `approved`, `rejected`; summary có `status` |
| `VisitorService.java` | sửa | `decide`, hủy cho SECURITY, thông báo khách vãng lai, `myVisits` gồm khách vãng lai |
| `VisitorController.java` | sửa | `PATCH /{id}/decision`, tham số `createdBy` |
| `dto/DecideVisitorRequest.java` | tạo | thân request của decision |
| `dto/VisitorResponse.java` | sửa | thêm 4 trường |

Test: `VisitorPersistenceTest.java` (tạo), `VisitorDecisionConcurrencyTest.java` (tạo), `VisitorEventTest.java` (tạo), `VisitorServiceTest.java` (sửa).

**access-service** (`backend/access-service/src/main/java/vn/edu/srp/access/`)

| File | Thay đổi | Trách nhiệm |
|---|---|---|
| `resources/db/migration/V7__visitor_read_trang_thai.sql` | tạo | `trang_thai` thay `da_huy` |
| `VisitorRead.java` | sửa | trường `status` |
| `VisitorEventListener.java` | sửa | upsert theo `status`, giữ trạng thái kết thúc |
| `ScanService.java` | sửa | thứ tự kiểm IN mới, luật OUT mới, `inside()` |
| `dto/ScanResult.java` | sửa | thêm `fullName`, `apartmentCode` |
| `dto/GateScanRequest.java` | tạo | thân request quét |
| `dto/InsideRow.java`, `dto/InsideVisitor.java` | tạo | projection và DTO cho danh sách đang trong tòa |
| `AccessEventRepository.java` | sửa | `findInside()` |
| `GateController.java` | tạo | `POST /security/gate/scan`, `GET /security/gate/inside` |

Test: `VisitorEventListenerTest.java`, `ScanServiceTest.java`, `ScanConcurrencyTest.java`, `AccessSchemaPersistenceTest.java` (sửa), `GateInsidePersistenceTest.java` (tạo).

**api-gateway**: `config/SecurityConfig.java` (sửa), `GatewayErrorTest.java` (sửa).

---

### Task 1: Trạng thái duyệt ở DB và entity `Visitor`

**Files:**
- Create: `backend/residence-service/src/main/resources/db/migration/V23__visitor_duyet.sql`
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/Visitor.java`
- Create test: `backend/residence-service/src/test/java/vn/edu/srp/residence/VisitorPersistenceTest.java`
- Modify test: `backend/residence-service/src/test/java/vn/edu/srp/residence/VisitorServiceTest.java`

**Interfaces:**
- Produces: `Visitor.CHO_DUYET`, `Visitor.HIEU_LUC`, `Visitor.TU_CHOI`, `Visitor.DA_HUY`, `Visitor.CU_DAN`, `Visitor.BAO_VE` (`static final String`, package-private); getters `getApprovalMethod(): String`, `getApproverId(): UUID`, `getApprovedAt(): Instant`, `getRejectReason(): String`. Lượt mới có `getStatus() == "CHO_DUYET"`.

- [ ] **Step 1: Viết test DB (đỏ)**

Tạo `VisitorPersistenceTest.java`:

```java
package vn.edu.srp.residence;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Rang buoc cua V23__visitor_duyet.sql tren Postgres THAT: DB khong duoc chua mot luot
 * "co hieu luc ma khong biet ai cho", cung khong duoc chua mot lan bao ve ghi de khong de
 * lai ghi chu. Moi test tu rollback.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class VisitorPersistenceTest {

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
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "5");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
    }

    @Autowired VisitorRepository visitors;
    @Autowired JdbcTemplate jdbc;

    private Visitor saveWalkIn() {
        return visitors.saveAndFlush(new Visitor("PT" + (System.nanoTime() % 10_000_000_000L),
                "Nguyen Van Khach", "0909999999", null, "A1-101", null, "BAO_VE",
                Instant.parse("2026-10-02T01:00:00Z"), Instant.parse("2026-10-02T16:59:00Z"), null));
    }

    @Test
    @DisplayName("luot moi mac dinh CHO_DUYET")
    void newVisitorIsPending() {
        Visitor v = saveWalkIn();

        String status = jdbc.queryForObject(
                "SELECT trang_thai FROM residence.visitor WHERE id = ?", String.class, v.getId());
        assertThat(status).isEqualTo("CHO_DUYET");
    }

    @Test
    @DisplayName("HIEU_LUC ma thieu cach_duyet -> DB tu choi")
    void effectiveWithoutApprovalMethodRejected() {
        Visitor v = saveWalkIn();

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE residence.visitor SET trang_thai = 'HIEU_LUC' WHERE id = ?", v.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("BAO_VE_GOI_DIEN ma thieu ghi_chu -> DB tu choi")
    void guardOverrideWithoutNoteRejected() {
        Visitor v = saveWalkIn();

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE residence.visitor SET trang_thai = 'HIEU_LUC', cach_duyet = 'BAO_VE_GOI_DIEN', "
                        + "duyet_luc = now() WHERE id = ?", v.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("HIEU_LUC du cach_duyet + duyet_luc -> ghi duoc")
    void effectiveWithApprovalAccepted() {
        Visitor v = saveWalkIn();

        int rows = jdbc.update(
                "UPDATE residence.visitor SET trang_thai = 'HIEU_LUC', cach_duyet = 'CU_DAN', "
                        + "duyet_luc = now() WHERE id = ?", v.getId());

        assertThat(rows).isEqualTo(1);
    }
}
```

- [ ] **Step 2: Chạy, xác nhận đỏ**

Run: `./mvnw -q -pl residence-service -am test -Dtest=VisitorPersistenceTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: FAIL. `newVisitorIsPending` nhận `HIEU_LUC` (constructor đang gán cứng), còn `effectiveWithoutApprovalMethodRejected` không ném lỗi.

- [ ] **Step 3: Viết migration**

Tạo `V23__visitor_duyet.sql`:

```sql
-- Buoc duyet cho luot khach (spec 2026-10-02 muc 3). HET_HAN va "da vao/dang trong toa/da ve"
-- van SUY RA, khong luu (spec 2026-09-11 muc 2.2).

ALTER TABLE visitor DROP CONSTRAINT visitor_trang_thai_hop_le;

ALTER TABLE visitor
    ADD COLUMN cach_duyet     VARCHAR(20),
    ADD COLUMN nguoi_duyet_id UUID,          -- user id; khong khoa ngoai, cung ly do nguoi_moi_id
    ADD COLUMN duyet_luc      TIMESTAMPTZ,
    ADD COLUMN ly_do_tu_choi  VARCHAR(500);

-- Ghi chu luc tao (<= 500) + " · " + ghi chu bao ve ghi de (<= 400) phai vua.
ALTER TABLE visitor ALTER COLUMN ghi_chu TYPE VARCHAR(1000);

-- Luot HIEU_LUC tao truoc khi co buoc duyet: coi nhu quan ly da duyet, de khong vi pham
-- visitor_hieu_luc_phai_co_nguoi_duyet ben duoi.
UPDATE visitor SET cach_duyet = 'QUAN_LY', duyet_luc = created_at WHERE trang_thai = 'HIEU_LUC';

ALTER TABLE visitor ALTER COLUMN trang_thai SET DEFAULT 'CHO_DUYET';

ALTER TABLE visitor
    ADD CONSTRAINT visitor_trang_thai_hop_le
        CHECK (trang_thai IN ('CHO_DUYET', 'HIEU_LUC', 'TU_CHOI', 'DA_HUY')),
    ADD CONSTRAINT visitor_cach_duyet_hop_le
        CHECK (cach_duyet IS NULL OR cach_duyet IN ('QUAN_LY', 'CU_DAN', 'BAO_VE_GOI_DIEN')),
    -- Khong ton tai luot "co hieu luc ma khong biet ai cho".
    ADD CONSTRAINT visitor_hieu_luc_phai_co_nguoi_duyet
        CHECK (trang_thai <> 'HIEU_LUC' OR (cach_duyet IS NOT NULL AND duyet_luc IS NOT NULL)),
    -- Bao ve ghi de phai de lai dau vet ai da dong y qua dien thoai.
    ADD CONSTRAINT visitor_ghi_de_phai_co_ghi_chu
        CHECK (cach_duyet IS DISTINCT FROM 'BAO_VE_GOI_DIEN' OR ghi_chu IS NOT NULL);
```

- [ ] **Step 4: Sửa entity `Visitor`**

Trong `Visitor.java`:

1. Thêm hằng số ngay sau `public class Visitor {`:

```java
    static final String CHO_DUYET = "CHO_DUYET";
    static final String HIEU_LUC = "HIEU_LUC";
    static final String TU_CHOI = "TU_CHOI";
    static final String DA_HUY = "DA_HUY";
    static final String CU_DAN = "CU_DAN";
    static final String BAO_VE = "BAO_VE";
```

2. Thay Javadoc của trường `status` thành:

```java
    /**
     * CHO_DUYET | HIEU_LUC | TU_CHOI | DA_HUY (V23). HET_HAN suy ra tu hieu_luc_den luc doc,
     * khong luu cot — va "da vao/da ra" thuoc ve access-service, khong thuoc bang nay.
     */
```

3. Thêm bốn trường ngay sau trường `note`:

```java
    /** QUAN_LY | CU_DAN | BAO_VE_GOI_DIEN; ghi ca khi duyet lan khi tu choi. */
    @Column(name = "cach_duyet")
    private String approvalMethod;

    /** User id (X-User-Id) cua nguoi quyet dinh. Khong khoa ngoai — ban ghi lich su. */
    @Column(name = "nguoi_duyet_id")
    private UUID approverId;

    @Column(name = "duyet_luc")
    private Instant approvedAt;

    @Column(name = "ly_do_tu_choi")
    private String rejectReason;
```

4. Trong constructor, đổi `this.status = "HIEU_LUC";` thành `this.status = CHO_DUYET;`.

5. Thêm getter sau `getCreatedAt()`:

```java
    public String getApprovalMethod() { return approvalMethod; }
    public UUID getApproverId() { return approverId; }
    public Instant getApprovedAt() { return approvedAt; }
    public String getRejectReason() { return rejectReason; }
```

6. Sửa comment trên class: `V11__visitor.sql` → `V21__visitor.sql, V23__visitor_duyet.sql`.

- [ ] **Step 5: Sửa các assert `HIEU_LUC` trong `VisitorServiceTest`**

Hai test `cancelingSomeoneElsesVisitIsRejected` và `guardCancelIsRejected403_notMissingResidentProfileError` đang assert trạng thái không đổi là `"HIEU_LUC"`. Lượt mới giờ ở `CHO_DUYET`, nên đổi cả hai dòng:

```java
        assertThat(visit.getStatus()).isEqualTo("HIEU_LUC");
```

thành:

```java
        assertThat(visit.getStatus()).isEqualTo("CHO_DUYET");
```

- [ ] **Step 6: Chạy, xác nhận xanh**

Run: `./mvnw -q -pl residence-service -am test -Dtest='VisitorPersistenceTest,VisitorServiceTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: PASS toàn bộ.

- [ ] **Step 7: Commit**

```bash
git add backend/residence-service/src/main/resources/db/migration/V23__visitor_duyet.sql \
        backend/residence-service/src/main/java/vn/edu/srp/residence/Visitor.java \
        backend/residence-service/src/test/java/vn/edu/srp/residence/VisitorPersistenceTest.java \
        backend/residence-service/src/test/java/vn/edu/srp/residence/VisitorServiceTest.java
git commit -m "feat:[BE][Residence] Luot khach co buoc duyet: CHO_DUYET mac dinh va rang buoc ai duyet

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 2: Hợp đồng sự kiện mang `status`, bản sao `visitor_read` upsert theo `status`

Đổi hợp đồng Kafka ở **cả hai phía trong cùng một commit** (spec mục 4.3).

**Files:**
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/VisitorEvent.java`
- Create test: `backend/residence-service/src/test/java/vn/edu/srp/residence/VisitorEventTest.java`
- Create: `backend/access-service/src/main/resources/db/migration/V7__visitor_read_trang_thai.sql`
- Modify: `backend/access-service/src/main/java/vn/edu/srp/access/VisitorRead.java`
- Modify: `backend/access-service/src/main/java/vn/edu/srp/access/VisitorEventListener.java`
- Modify: `backend/access-service/src/main/java/vn/edu/srp/access/ScanService.java:44` (một dòng)
- Modify tests: `VisitorEventListenerTest.java`, `ScanServiceTest.java`, `ScanConcurrencyTest.java`, `AccessSchemaPersistenceTest.java` (thư mục `backend/access-service/src/test/java/vn/edu/srp/access/`)

**Interfaces:**
- Consumes: `Visitor.getStatus()` (Task 1).
- Produces (residence): `VisitorEvent.invited(Visitor)`, `VisitorEvent.approved(Visitor)`, `VisitorEvent.rejected(Visitor)`, `VisitorEvent.cancelled(Visitor)`. Summary JSON: `{code, fullName, apartmentCode, plateNumber, validFrom, validTo, status}`; `eventType` lần lượt là `visitor.invited|approved|rejected|cancelled`.
- Produces (access): constructor `VisitorRead(String code, String fullName, String apartmentCode, String plateNumber, Instant validFrom, Instant validTo, String status)`; `getStatus(): String`; `apply(String fullName, String apartmentCode, String plateNumber, Instant validFrom, Instant validTo, String status)`. Bỏ hẳn `isCancelled()` và `markCancelled()`.

- [ ] **Step 1: Viết test hợp đồng phía residence (đỏ)**

Tạo `VisitorEventTest.java`:

```java
package vn.edu.srp.residence;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/** Hop dong JSON tren visitor.events — access-service.VisitorEventListener doc dung theo ten nay. */
class VisitorEventTest {

    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();

    private static Visitor visitor() {
        return new Visitor("A7K2M9QX3RTV", "Nguyen Van Khach", null, "51F-12345", "A1-101",
                null, "BAO_VE", Instant.parse("2026-10-02T01:00:00Z"),
                Instant.parse("2026-10-02T16:59:00Z"), null);
    }

    @Test
    @DisplayName("moi su kien mang du summary kem status")
    void everyEventCarriesStatus() throws Exception {
        Visitor v = visitor();

        JsonNode invited = json.valueToTree(VisitorEvent.invited(v).data());
        assertThat(invited.path("status").asText()).isEqualTo("CHO_DUYET");
        assertThat(invited.path("code").asText()).isEqualTo("A7K2M9QX3RTV");
        assertThat(invited.path("fullName").asText()).isEqualTo("Nguyen Van Khach");
        assertThat(invited.path("apartmentCode").asText()).isEqualTo("A1-101");
        assertThat(invited.path("plateNumber").asText()).isEqualTo("51F-12345");
        assertThat(invited.has("validFrom")).isTrue();
        assertThat(invited.has("validTo")).isTrue();
    }

    @Test
    @DisplayName("ten eventType cua bon loai su kien")
    void eventTypes() {
        Visitor v = visitor();

        assertThat(VisitorEvent.invited(v).eventType()).isEqualTo("visitor.invited");
        assertThat(VisitorEvent.approved(v).eventType()).isEqualTo("visitor.approved");
        assertThat(VisitorEvent.rejected(v).eventType()).isEqualTo("visitor.rejected");
        assertThat(VisitorEvent.cancelled(v).eventType()).isEqualTo("visitor.cancelled");
    }
}
```

- [ ] **Step 2: Chạy, xác nhận đỏ**

Run: `./mvnw -q -pl residence-service -am test -Dtest=VisitorEventTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: FAIL khi biên dịch (`approved`, `rejected` chưa tồn tại).

- [ ] **Step 3: Sửa `VisitorEvent`**

Thay hai factory và record `Summary`:

```java
    public static VisitorEvent invited(Visitor v) { return new VisitorEvent(v.getId().toString(), "visitor.invited", summary(v)); }
    public static VisitorEvent approved(Visitor v) { return new VisitorEvent(v.getId().toString(), "visitor.approved", summary(v)); }
    public static VisitorEvent rejected(Visitor v) { return new VisitorEvent(v.getId().toString(), "visitor.rejected", summary(v)); }
    public static VisitorEvent cancelled(Visitor v) { return new VisitorEvent(v.getId().toString(), "visitor.cancelled", summary(v)); }

    private static Object summary(Visitor v) {
        return new Summary(v.getCode(), v.getFullName(), v.getApartmentCode(), v.getPlateNumber(),
                v.getValidFrom(), v.getValidTo(), v.getStatus());
    }

    // Ten thanh phan la hop dong JSON tren topic Kafka ma access-service.VisitorEventListener
    // doc dung theo ten nay — doi phai lam ca hai phia trong cung mot commit. `status` mang
    // trang thai SAU khi chuyen, nen ben access chi can upsert, khong can doan tu eventType.
    private record Summary(String code, String fullName, String apartmentCode, String plateNumber,
                           Instant validFrom, Instant validTo, String status) {}
```

- [ ] **Step 4: Viết test listener phía access (đỏ)**

Thay **toàn bộ** nội dung `VisitorEventListenerTest.java`:

```java
package vn.edu.srp.access;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Cung khuon ApartmentEventListenerTest ben billing-service. */
class VisitorEventListenerTest {

    VisitorReadRepository repo = mock(VisitorReadRepository.class);
    VisitorEventListener listener = new VisitorEventListener(repo,
            new com.fasterxml.jackson.databind.ObjectMapper());

    private static String msg(String eventType, String status) {
        String statusField = status == null ? "" : ",\"status\":\"" + status + "\"";
        return """
            {"eventType":"%s","aggregateId":"x","schemaVersion":1,
             "data":{"code":"A7K2M9QX3RTV","fullName":"Nguyen Van Khach","apartmentCode":"A1-101",
                     "plateNumber":"29A-123.45","validFrom":"2026-09-11T08:00:00Z",
                     "validTo":"2026-09-11T17:00:00Z"%s}}
            """.formatted(eventType, statusField);
    }

    private static VisitorRead existing(String status) {
        return new VisitorRead("A7K2M9QX3RTV", "Ten Cu", "A1-101", null,
                Instant.parse("2026-09-11T08:00:00Z"), Instant.parse("2026-09-11T17:00:00Z"), status);
    }

    @Test
    @DisplayName("visitor.invited: tao moi visitor_read voi status tu payload")
    void invited_createsNewWithStatus() {
        when(repo.findById("A7K2M9QX3RTV")).thenReturn(Optional.empty());

        listener.onMessage(msg("visitor.invited", "CHO_DUYET"));

        verify(repo).save(argThat(v ->
                v.getCode().equals("A7K2M9QX3RTV")
                        && v.getFullName().equals("Nguyen Van Khach")
                        && v.getApartmentCode().equals("A1-101")
                        && v.getPlateNumber().equals("29A-123.45")
                        && v.getValidFrom().equals(Instant.parse("2026-09-11T08:00:00Z"))
                        && v.getValidTo().equals(Instant.parse("2026-09-11T17:00:00Z"))
                        && v.getStatus().equals("CHO_DUYET")));
    }

    @Test
    @DisplayName("visitor.approved: cap nhat hang co san sang HIEU_LUC, khong nhan doi")
    void approved_updatesExisting() {
        VisitorRead row = existing("CHO_DUYET");
        when(repo.findById("A7K2M9QX3RTV")).thenReturn(Optional.of(row));

        listener.onMessage(msg("visitor.approved", "HIEU_LUC"));

        assertThat(row.getStatus()).isEqualTo("HIEU_LUC");
        assertThat(row.getFullName()).isEqualTo("Nguyen Van Khach");
        verify(repo).save(row);
        verify(repo, never()).save(argThat(v -> v != row));
    }

    @Test
    @DisplayName("visitor.cancelled cho ma chua tung thay: tao hang DA_HUY (payload da du summary)")
    void cancelledUnknownCode_createsCancelledRow() {
        when(repo.findById("A7K2M9QX3RTV")).thenReturn(Optional.empty());

        listener.onMessage(msg("visitor.cancelled", "DA_HUY"));

        verify(repo).save(argThat(v -> v.getStatus().equals("DA_HUY")));
    }

    @Test
    @DisplayName("trang thai ket thuc (DA_HUY/TU_CHOI) khong bi hoi sinh boi ban tin giao lai")
    void terminalStatusIsNotResurrected() {
        VisitorRead row = existing("DA_HUY");
        when(repo.findById("A7K2M9QX3RTV")).thenReturn(Optional.of(row));

        listener.onMessage(msg("visitor.approved", "HIEU_LUC"));

        assertThat(row.getStatus()).isEqualTo("DA_HUY");
    }

    @Test
    @DisplayName("ban tin cu khong co status: invited -> HIEU_LUC, cancelled -> DA_HUY")
    void legacyMessageWithoutStatus() {
        when(repo.findById("A7K2M9QX3RTV")).thenReturn(Optional.empty());
        listener.onMessage(msg("visitor.invited", null));
        verify(repo).save(argThat(v -> v.getStatus().equals("HIEU_LUC")));

        VisitorRead row = existing("HIEU_LUC");
        when(repo.findById("A7K2M9QX3RTV")).thenReturn(Optional.of(row));
        listener.onMessage(msg("visitor.cancelled", null));
        assertThat(row.getStatus()).isEqualTo("DA_HUY");
    }

    @Test
    @DisplayName("message hong: nuot loi, khong nem ra ngoai")
    void brokenMessage_isSwallowed() {
        assertThatCode(() -> listener.onMessage("khong phai json")).doesNotThrowAnyException();
        verify(repo, never()).save(any());
    }
}
```

- [ ] **Step 5: Chạy, xác nhận đỏ**

Run: `./mvnw -q -pl access-service -am test -Dtest=VisitorEventListenerTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: FAIL khi biên dịch (constructor 7 tham số và `getStatus()` chưa tồn tại).

- [ ] **Step 6: Migration access**

Tạo `V7__visitor_read_trang_thai.sql`:

```sql
-- visitor_read mang trang thai cua luot khach (spec 2026-10-02 muc 3.3) de ScanService tra
-- dung ly do "chua duoc duyet" thay vi "khong tim thay ma".
-- DEFAULT 'HIEU_LUC' cho hang cu: truoc V23 ben residence moi luot deu co hieu luc ngay.
ALTER TABLE visitor_read ADD COLUMN trang_thai VARCHAR(20) NOT NULL DEFAULT 'HIEU_LUC';
UPDATE visitor_read SET trang_thai = 'DA_HUY' WHERE da_huy;
ALTER TABLE visitor_read DROP COLUMN da_huy;
ALTER TABLE visitor_read
    ADD CONSTRAINT visitor_read_trang_thai_hop_le
        CHECK (trang_thai IN ('CHO_DUYET', 'HIEU_LUC', 'TU_CHOI', 'DA_HUY'));
```

- [ ] **Step 7: Sửa `VisitorRead`**

Thay trường `cancelled`, constructor, `isCancelled`, `markCancelled`, `apply`:

```java
    /** CHO_DUYET | HIEU_LUC | TU_CHOI | DA_HUY — trang thai SAU su kien gan nhat (V7). */
    @Column(name = "trang_thai", nullable = false)
    private String status;

    protected VisitorRead() {
        // JPA
    }

    VisitorRead(String code, String fullName, String apartmentCode, String plateNumber,
                Instant validFrom, Instant validTo, String status) {
        this.code = code;
        this.fullName = fullName;
        this.apartmentCode = apartmentCode;
        this.plateNumber = plateNumber;
        this.validFrom = validFrom;
        this.validTo = validTo;
        this.status = status;
    }
```

Getter: thay `public boolean isCancelled() { return cancelled; }` bằng `public String getStatus() { return status; }`. Xóa `markCancelled()`.

```java
    /**
     * Upsert tu mot su kien bat ky (Kafka giao it nhat mot lan).
     *
     * <p>DA_HUY va TU_CHOI la trang thai KET THUC: mot ban tin giao lai (cu hon) mang
     * HIEU_LUC khong duoc hoi sinh mot luot da bi huy/tu choi — cung ly do ban cu khong cho
     * apply() cham vao co da_huy.
     */
    void apply(String fullName, String apartmentCode, String plateNumber, Instant validFrom, Instant validTo,
               String status) {
        this.fullName = fullName;
        this.apartmentCode = apartmentCode;
        this.plateNumber = plateNumber;
        this.validFrom = validFrom;
        this.validTo = validTo;
        if (!"DA_HUY".equals(this.status) && !"TU_CHOI".equals(this.status)) {
            this.status = status;
        }
    }
```

- [ ] **Step 8: Sửa `VisitorEventListener.onMessage`**

Thay thân khối `try` bằng:

```java
            JsonNode root = json.readTree(message);
            JsonNode d = root.path("data");
            String code = d.path("code").asText(null);
            if (code == null) return;

            String eventType = root.path("eventType").asText("");
            // Ban tin truoc khi co buoc duyet khong mang status: invited nghia la co hieu luc
            // ngay, cancelled nghia la da huy.
            String status = d.path("status").asText(null);
            if (status == null) {
                status = "visitor.cancelled".equals(eventType) ? "DA_HUY" : "HIEU_LUC";
            }

            String fullName = d.path("fullName").asText(null);
            String apartmentCode = d.path("apartmentCode").asText(null);
            String plateNumber = d.path("plateNumber").asText(null);
            Instant validFrom = Instant.parse(d.path("validFrom").asText());
            Instant validTo = Instant.parse(d.path("validTo").asText());

            // Moi su kien mang du summary nen chi can upsert — ke ca visitor.cancelled cho mot
            // ma chua tung thay (truoc day phai bo qua vi payload thieu ho_ten/apartment_code).
            VisitorRead vr = repo.findById(code).orElse(null);
            if (vr == null) {
                repo.save(new VisitorRead(code, fullName, apartmentCode, plateNumber, validFrom, validTo, status));
            } else {
                vr.apply(fullName, apartmentCode, plateNumber, validFrom, validTo, status);
                repo.save(vr);
            }
```

Cập nhật Javadoc lớp: thêm câu "Moi su kien mang `status`; listener chi upsert (spec 2026-10-02 muc 4.3)."

- [ ] **Step 9: Sửa `ScanService` cho biên dịch được (hành vi chưa đổi)**

Trong `ScanService.scan`, đổi `if (visitor.isCancelled()) {` thành:

```java
        if ("DA_HUY".equals(visitor.getStatus())) {
```

Phần luật mới để sang Task 5.

- [ ] **Step 10: Sửa các test access đang gọi constructor/`markCancelled` cũ**

- `ScanServiceTest.java`
  - `validVisitor(...)`: thêm đối số cuối `"HIEU_LUC"`.
  - Mọi `new VisitorRead(CODE, ..., <from>, <to>)`: thêm đối số cuối `"HIEU_LUC"`.
  - Ở `step2_cancelled_refusedWithLuotThamDaBiHuy`, thay

    ```java
        VisitorRead v = validVisitor(now);
        v.markCancelled();
        visitorReads.saveAndFlush(v);
    ```

    bằng

    ```java
        visitorReads.saveAndFlush(new VisitorRead(CODE, "Nguyen Van Khach", "A1-101", "51H-12345",
                now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.HOURS), "DA_HUY"));
    ```

  - Ở `order_cancelledBeatsExpired`, xóa dòng `v.markCancelled();` và đổi đối số cuối của constructor thành `"DA_HUY"`.
- `ScanConcurrencyTest.java:88`: thêm đối số cuối `"HIEU_LUC"`.
- `AccessSchemaPersistenceTest.java:104`: đổi thành `new VisitorRead(CODE, "Nguyen Van A", CAN_HO, "51H-12345", tu, den, "HIEU_LUC")`.

Sau đó chạy `grep -rn "isCancelled\|markCancelled\|da_huy" backend/access-service/src` (ở gốc repo). Expected: không còn kết quả nào ngoài các migration cũ (V4).

- [ ] **Step 11: Chạy, xác nhận xanh**

Run: `./mvnw -q -pl residence-service,access-service -am test -Dtest='VisitorEventTest,VisitorServiceTest,VisitorEventListenerTest,ScanServiceTest,ScanConcurrencyTest,AccessSchemaPersistenceTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: PASS toàn bộ.

- [ ] **Step 12: Commit**

```bash
git add backend/residence-service/src/main/java/vn/edu/srp/residence/VisitorEvent.java \
        backend/residence-service/src/test/java/vn/edu/srp/residence/VisitorEventTest.java \
        backend/access-service/src/main/resources/db/migration/V7__visitor_read_trang_thai.sql \
        backend/access-service/src/main/java/vn/edu/srp/access/VisitorRead.java \
        backend/access-service/src/main/java/vn/edu/srp/access/VisitorEventListener.java \
        backend/access-service/src/main/java/vn/edu/srp/access/ScanService.java \
        backend/access-service/src/test/java/vn/edu/srp/access/
git commit -m "feat:[BE][Access] visitor.events mang status, visitor_read upsert theo trang thai

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 3: Endpoint duyệt / từ chối và hủy cho bảo vệ

**Files:**
- Create: `backend/residence-service/src/main/java/vn/edu/srp/residence/dto/DecideVisitorRequest.java`
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/dto/VisitorResponse.java`
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/VisitorRepository.java`
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/VisitorService.java`
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/VisitorController.java`
- Modify test: `backend/residence-service/src/test/java/vn/edu/srp/residence/VisitorServiceTest.java`
- Create test: `backend/residence-service/src/test/java/vn/edu/srp/residence/VisitorDecisionConcurrencyTest.java`

**Interfaces:**
- Consumes: hằng số và getter của `Visitor` (Task 1); `VisitorEvent.approved/rejected` (Task 2).
- Produces:
  - `record DecideVisitorRequest(String decision, String reason, String note)`
  - `VisitorRepository.decideIfPending(UUID id, String status, String method, UUID approverId, Instant at, String reason, String note): int`
  - `VisitorService.decide(UUID id, DecideVisitorRequest req, String role, UUID userId): VisitorResponse`
  - `VisitorResponse` thêm, theo đúng thứ tự cuối record: `String approvalMethod, Instant approvedAt, String rejectReason, boolean expired`
  - HTTP: `PATCH /visitors/{id}/decision`

- [ ] **Step 1: Tạo DTO request, mở rộng response**

`dto/DecideVisitorRequest.java`:

```java
package vn.edu.srp.residence.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Than PATCH /visitors/{id}/decision (spec 2026-10-02 muc 5.1).
 *
 * @param decision DUYET | TU_CHOI
 * @param reason   bat buoc khi TU_CHOI
 * @param note     bat buoc khi SECURITY quyet dinh thay cu dan ("da goi chi Lan 0905...").
 *                 Toi da 400: ghep vao ghi_chu luc tao (<= 500) phai vua VARCHAR(1000).
 */
public record DecideVisitorRequest(
        @NotBlank String decision,
        @Size(max = 500) String reason,
        @Size(max = 400) String note) {
}
```

`dto/VisitorResponse.java`: thêm bốn thành phần vào **cuối** record (sau `String note`):

```java
        String note,
        String approvalMethod,
        Instant approvedAt,
        String rejectReason,
        /** Suy ra: hieu_luc_den da qua. Khong luu (spec muc 3.1). */
        boolean expired) {
```

Trong `VisitorService.toResponse`, thay bằng:

```java
    private static VisitorResponse toResponse(Visitor v) {
        return new VisitorResponse(v.getId(), v.getCode(), v.getFullName(), v.getPhoneNumber(),
                v.getPlateNumber(), v.getApartmentCode(), v.getCreatedBy(), v.getValidFrom(),
                v.getValidTo(), v.getStatus(), v.getNote(), v.getApprovalMethod(), v.getApprovedAt(),
                v.getRejectReason(), Instant.now().isAfter(v.getValidTo()));
    }
```

- [ ] **Step 2: Viết test ma trận quyền (đỏ)**

Trong `VisitorServiceTest.java`, thêm các import còn thiếu: `vn.edu.srp.residence.dto.DecideVisitorRequest`, `static org.mockito.ArgumentMatchers.anyString`, `static org.mockito.ArgumentMatchers.isNull`. Sau đó thêm vào cuối lớp:

```java
    // ---- decide (spec 2026-10-02 muc 3.1) -------------------------------------------------

    private static Visitor walkIn(String apartmentCode) {
        return new Visitor("WALKIN000001", "Khach Vang Lai", "0908888888", null, apartmentCode,
                null, "BAO_VE", Instant.parse("2026-10-02T01:00:00Z"),
                Instant.parse("2026-10-02T16:59:00Z"), null);
    }

    private void stubDecideSucceeds(Visitor v) {
        when(visitors.findById(v.getId())).thenReturn(Optional.of(v));
        when(visitors.decideIfPending(eq(v.getId()), anyString(), anyString(), any(), any(), any(), any()))
                .thenReturn(1);
    }

    @Test
    void managerApprovesResidentInvite_methodQuanLy_emitsApproved() {
        Visitor v = visitorInvitedBy(UUID.randomUUID());
        stubDecideSucceeds(v);
        UUID managerUser = UUID.randomUUID();

        visitorService.decide(v.getId(), new DecideVisitorRequest("DUYET", null, null), "MANAGER", managerUser);

        verify(visitors).decideIfPending(eq(v.getId()), eq("HIEU_LUC"), eq("QUAN_LY"), eq(managerUser),
                any(), isNull(), isNull());
        verify(outbox).record(argThat(e -> ((VisitorEvent) e).eventType().equals("visitor.approved")));
    }

    @Test
    void residentCannotApproveResidentInvite_403() {
        Visitor v = visitorInvitedBy(UUID.randomUUID());
        when(visitors.findById(v.getId())).thenReturn(Optional.of(v));

        assertThatThrownBy(() -> visitorService.decide(v.getId(),
                new DecideVisitorRequest("DUYET", null, null), "RESIDENT", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);
        verify(visitors, never()).decideIfPending(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void guardCannotApproveResidentInvite_403() {
        Visitor v = visitorInvitedBy(UUID.randomUUID());
        when(visitors.findById(v.getId())).thenReturn(Optional.of(v));

        assertThatThrownBy(() -> visitorService.decide(v.getId(),
                new DecideVisitorRequest("DUYET", null, "da goi"), "SECURITY", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void residentOfSameApartmentApprovesWalkIn_methodCuDan() {
        Visitor v = walkIn("A1-101");
        stubDecideSucceeds(v);
        UUID residentUser = UUID.randomUUID();
        when(residents.findByUserId(residentUser)).thenReturn(Optional.of(residentA1101));

        visitorService.decide(v.getId(), new DecideVisitorRequest("DUYET", null, null), "RESIDENT", residentUser);

        verify(visitors).decideIfPending(eq(v.getId()), eq("HIEU_LUC"), eq("CU_DAN"), eq(residentUser),
                any(), isNull(), isNull());
    }

    @Test
    void residentOfOtherApartmentGets404_notLeakingExistence() {
        Visitor v = walkIn("B2-305");
        when(visitors.findById(v.getId())).thenReturn(Optional.of(v));
        when(residents.findByUserId(any())).thenReturn(Optional.of(residentA1101));

        assertThatThrownBy(() -> visitorService.decide(v.getId(),
                new DecideVisitorRequest("DUYET", null, null), "RESIDENT", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void guardOverrideRequiresNote_400() {
        Visitor v = walkIn("A1-101");
        when(visitors.findById(v.getId())).thenReturn(Optional.of(v));

        assertThatThrownBy(() -> visitorService.decide(v.getId(),
                new DecideVisitorRequest("DUYET", null, "  "), "SECURITY", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void guardOverrideWithNote_methodBaoVeGoiDien_noteSaved() {
        Visitor v = walkIn("A1-101");
        stubDecideSucceeds(v);

        visitorService.decide(v.getId(), new DecideVisitorRequest("DUYET", null, "da goi chi Lan 0905"),
                "SECURITY", UUID.randomUUID());

        verify(visitors).decideIfPending(eq(v.getId()), eq("HIEU_LUC"), eq("BAO_VE_GOI_DIEN"), any(),
                any(), isNull(), eq("da goi chi Lan 0905"));
    }

    @Test
    void managerCannotDecideWalkIn_403() {
        Visitor v = walkIn("A1-101");
        when(visitors.findById(v.getId())).thenReturn(Optional.of(v));

        assertThatThrownBy(() -> visitorService.decide(v.getId(),
                new DecideVisitorRequest("DUYET", null, null), "MANAGER", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void rejectRequiresReason_400() {
        Visitor v = visitorInvitedBy(UUID.randomUUID());
        when(visitors.findById(v.getId())).thenReturn(Optional.of(v));

        assertThatThrownBy(() -> visitorService.decide(v.getId(),
                new DecideVisitorRequest("TU_CHOI", null, null), "MANAGER", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void rejectWithReason_statusTuChoi_emitsRejected() {
        Visitor v = visitorInvitedBy(UUID.randomUUID());
        stubDecideSucceeds(v);

        visitorService.decide(v.getId(), new DecideVisitorRequest("TU_CHOI", "khong quen biet", null),
                "MANAGER", UUID.randomUUID());

        verify(visitors).decideIfPending(eq(v.getId()), eq("TU_CHOI"), eq("QUAN_LY"), any(), any(),
                eq("khong quen biet"), isNull());
        verify(outbox).record(argThat(e -> ((VisitorEvent) e).eventType().equals("visitor.rejected")));
    }

    @Test
    void invalidDecisionValue_400() {
        Visitor v = visitorInvitedBy(UUID.randomUUID());
        when(visitors.findById(v.getId())).thenReturn(Optional.of(v));

        assertThatThrownBy(() -> visitorService.decide(v.getId(),
                new DecideVisitorRequest("APPROVED", null, null), "MANAGER", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void alreadyDecided_409_andNoEvent() {
        Visitor v = visitorInvitedBy(UUID.randomUUID());
        when(visitors.findById(v.getId())).thenReturn(Optional.of(v));
        when(visitors.decideIfPending(any(), any(), any(), any(), any(), any(), any())).thenReturn(0);

        assertThatThrownBy(() -> visitorService.decide(v.getId(),
                new DecideVisitorRequest("DUYET", null, null), "MANAGER", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.CONFLICT);
        verify(outbox, never()).record(any());
    }

    // ---- huy: SECURITY chi huy duoc khach vang lai -------------------------------------------

    @Test
    void guardCancelsWalkIn_ok() {
        Visitor v = walkIn("A1-101");
        when(visitors.findById(v.getId())).thenReturn(Optional.of(v));

        visitorService.cancel(v.getId(), "SECURITY", UUID.randomUUID());

        assertThat(v.getStatus()).isEqualTo("DA_HUY");
        verify(outbox).record(argThat(e -> ((VisitorEvent) e).eventType().equals("visitor.cancelled")));
    }

    @Test
    void cancelRejectedOrCancelledVisit_409() {
        Visitor v = walkIn("A1-101");
        v.setStatus("TU_CHOI");
        when(visitors.findById(v.getId())).thenReturn(Optional.of(v));

        assertThatThrownBy(() -> visitorService.cancel(v.getId(), "SECURITY", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.CONFLICT);
    }
```

Nếu lớp test chưa import `argThat`, thêm `import static org.mockito.ArgumentMatchers.argThat;`. Test `guardCancelIsRejected403_notMissingResidentProfileError` đang có vẫn phải xanh: lượt trong test đó do cư dân tạo, nên SECURITY vẫn nhận 403.

- [ ] **Step 3: Chạy, xác nhận đỏ**

Run: `./mvnw -q -pl residence-service -am test -Dtest=VisitorServiceTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: FAIL khi biên dịch (`decide`, `decideIfPending` chưa tồn tại).

- [ ] **Step 4: Thêm `decideIfPending` vào repository**

Trong `VisitorRepository.java`, thêm import `org.springframework.data.jpa.repository.Modifying` và phương thức:

```java
    /**
     * Chuyen CHO_DUYET -> HIEU_LUC | TU_CHOI MOT CACH NGUYEN TU. Tra ve so dong da doi: 0 nghia
     * la luot da duoc nguoi khac xu ly truoc (hai cu dan cung bam, hoac cu dan va bao ve ghi
     * de cung luc). Doc-roi-ghi o tang ung dung khong chan duoc cua so do; dieu kien
     * {@code status = 'CHO_DUYET'} trong WHERE thi chan duoc — dong thu hai doi khoa dong,
     * danh gia lai WHERE sau khi dong thu nhat commit, va khong con khop.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Visitor v
            SET v.status = :status, v.approvalMethod = :method, v.approverId = :approverId,
                v.approvedAt = :at, v.rejectReason = :reason, v.note = :note
            WHERE v.id = :id AND v.status = 'CHO_DUYET'
            """)
    int decideIfPending(@Param("id") UUID id,
                        @Param("status") String status,
                        @Param("method") String method,
                        @Param("approverId") UUID approverId,
                        @Param("at") Instant at,
                        @Param("reason") String reason,
                        @Param("note") String note);
```

- [ ] **Step 5: Viết `decide` và sửa `cancel` trong `VisitorService`**

Thêm import `vn.edu.srp.residence.dto.DecideVisitorRequest` và `java.util.Locale`. Thêm vào sau phương thức `cancel`:

```java
    /**
     * PATCH /visitors/{id}/decision (spec 2026-10-02 muc 3.1, 5.1). Ai duoc quyet dinh phu
     * thuoc vao AI TAO luot, khong chi vao vai tro cua nguoi goi.
     */
    @Transactional
    public VisitorResponse decide(UUID id, DecideVisitorRequest req, String role, UUID userId) {
        Visitor v = visitors.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay luot tham"));

        String decision = req.decision().trim().toUpperCase(Locale.ROOT);
        if (!Set.of("DUYET", "TU_CHOI").contains(decision)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "quyet dinh khong hop le");
        }
        String reason = blankToNull(req.reason());
        String guardNote = blankToNull(req.note());
        if ("TU_CHOI".equals(decision) && reason == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "tu choi phai co ly do");
        }

        String method = approvalMethodFor(v, parseRoles(role), userId, guardNote);
        String newStatus = "DUYET".equals(decision) ? Visitor.HIEU_LUC : Visitor.TU_CHOI;
        String note = "BAO_VE_GOI_DIEN".equals(method) ? appendNote(v.getNote(), guardNote) : v.getNote();

        int updated = visitors.decideIfPending(id, newStatus, method, userId, Instant.now(),
                Visitor.TU_CHOI.equals(newStatus) ? reason : null, note);
        if (updated == 0) {
            throw new ApiException(HttpStatus.CONFLICT, "luot da duoc xu ly");
        }

        // decideIfPending xoa persistence context (clearAutomatically) — doc lai ban moi.
        Visitor fresh = visitors.findById(id).orElseThrow();
        outbox.record(Visitor.HIEU_LUC.equals(newStatus) ? VisitorEvent.approved(fresh) : VisitorEvent.rejected(fresh));
        return toResponse(fresh);
    }

    /**
     * Bang 3.1 cua spec. Khach cu dan dang ky: chi MANAGER. Khach vang lai: cu dan CUNG CAN,
     * hoac bao ve ghi de kem ghi chu.
     */
    private String approvalMethodFor(Visitor v, List<String> roles, UUID userId, String guardNote) {
        if (Visitor.CU_DAN.equals(v.getCreatedBy())) {
            if (roles.contains("MANAGER")) return "QUAN_LY";
            throw new ApiException(HttpStatus.FORBIDDEN, "chi quan ly duyet khach do cu dan dang ky");
        }
        if (roles.contains("RESIDENT")) {
            Resident resident = residents.findByUserId(userId)
                    .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST,
                            "tai khoan chua gan voi ho so cu dan"));
            // 404 chu khong 403: khong de lo rang can khac dang co khach cho o quay.
            if (!resident.getApartmentCode().equals(v.getApartmentCode())) {
                throw new ApiException(HttpStatus.NOT_FOUND, "khong tim thay luot tham");
            }
            return "CU_DAN";
        }
        if (roles.contains("SECURITY")) {
            if (guardNote == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "bao ve quyet dinh thay cu dan phai ghi chu da xac nhan voi ai");
            }
            return "BAO_VE_GOI_DIEN";
        }
        throw new ApiException(HttpStatus.FORBIDDEN, "vai tro nay khong duoc xac nhan khach vang lai");
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String appendNote(String current, String extra) {
        return current == null || current.isBlank() ? extra : current + " · " + extra;
    }
```

Thay **thân** phương thức `cancel` bằng (Javadoc giữ nguyên, thêm một dòng nói SECURITY hủy được khách vãng lai):

```java
        Visitor v = visitors.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay luot tham"));

        List<String> roles = parseRoles(role);
        boolean guardCancelsWalkIn = roles.contains("SECURITY") && Visitor.BAO_VE.equals(v.getCreatedBy());
        if (!roles.contains("MANAGER") && !guardCancelsWalkIn) {
            if (!roles.contains("RESIDENT")) {
                // SECURITY chi huy duoc luot vang lai (khach bo ve); luot cu dan dang ky la
                // cua cu dan va quan ly. Chan rieng o day de khong roi xuong nhanh RESIDENT ben
                // duoi va bi bao sai "tai khoan chua gan voi ho so cu dan".
                throw new ApiException(HttpStatus.FORBIDDEN, "vai tro nay khong duoc huy luot tham");
            }
            // RESIDENT chi huy duoc luot CUA CHINH MINH. Kiem "co phai RESIDENT" ma khong
            // kiem "co phai luot cua minh" thi ai cung huy duoc ma cua nguoi khac — mot kieu
            // pha hoai im lang, nan nhan chi biet khi bi chan o cong.
            Resident resident = residents.findByUserId(userId)
                    .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST,
                            "tai khoan chua gan voi ho so cu dan"));
            if (!resident.getId().equals(v.getInviterId())) {
                throw new ApiException(HttpStatus.FORBIDDEN, "khong duoc huy luot tham cua nguoi khac");
            }
        }

        if (!Set.of(Visitor.CHO_DUYET, Visitor.HIEU_LUC).contains(v.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "luot tham khong con huy duoc");
        }

        v.setStatus(Visitor.DA_HUY);
        outbox.record(VisitorEvent.cancelled(v));
```

- [ ] **Step 6: Thêm endpoint vào controller**

Trong `VisitorController.java`, thêm import `vn.edu.srp.residence.dto.DecideVisitorRequest` và phương thức sau `cancel`:

```java
    /** Spec 2026-10-02 muc 5.1 — ai duoc quyet dinh do VisitorService kiem theo bang 3.1. */
    @PatchMapping("/{id}/decision")
    VisitorResponse decide(@PathVariable UUID id,
                           @RequestHeader("X-Roles") String role,
                           @RequestHeader(value = "X-User-Id", required = false) UUID userId,
                           @Valid @RequestBody DecideVisitorRequest req) {
        return visitorService.decide(id, req, role, userId);
    }
```

- [ ] **Step 7: Chạy test đơn vị, xác nhận xanh**

Run: `./mvnw -q -pl residence-service -am test -Dtest=VisitorServiceTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: PASS toàn bộ, kể cả các test cũ.

- [ ] **Step 8: Viết test tranh chấp trên Postgres thật**

Tạo `VisitorDecisionConcurrencyTest.java`:

```java
package vn.edu.srp.residence;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Cu dan bam "Cho vao" dung luc bao ve bam "Da xac nhan qua dien thoai": chi MOT quyet dinh
 * duoc ghi. Chay tren Postgres THAT vi day la hanh vi khoa dong duoi READ COMMITTED.
 *
 * <p>Propagation.NOT_SUPPORTED tat transaction boc quanh test cua @DataJpaTest de hai luong
 * worker (moi luong mot ket noi rieng) thay du lieu da commit — cung khuon
 * ApartmentSyncStatusConcurrencyTest.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class VisitorDecisionConcurrencyTest {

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
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "5");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
    }

    @Autowired VisitorRepository visitors;
    @Autowired PlatformTransactionManager txManager;
    @Autowired JdbcTemplate jdbc;

    private UUID visitorId;

    /** Tat rollback nen du lieu O LAI that trong DB dev dung chung — don di. */
    @AfterEach
    void cleanUp() {
        if (visitorId == null) return;
        jdbc.update("DELETE FROM residence.visitor WHERE id = ?", visitorId);
        visitorId = null;
    }

    @Test
    @DisplayName("cu dan duyet va bao ve ghi de cung luc -> dung MOT ben doi duoc trang thai")
    void residentAndGuardRace_onlyOneWins() throws Exception {
        Visitor v = visitors.saveAndFlush(new Visitor("RACE" + (System.nanoTime() % 100_000_000L),
                "Khach Vang Lai", null, null, "A1-101", null, "BAO_VE",
                Instant.now(), Instant.now().plusSeconds(3600), null));
        visitorId = v.getId();

        TransactionTemplate tx = new TransactionTemplate(txManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        var start = new CountDownLatch(1);
        var done = new CountDownLatch(2);
        var updatedTotal = new AtomicInteger();
        var errors = new ConcurrentLinkedQueue<Throwable>();
        ExecutorService pool = Executors.newFixedThreadPool(2);

        Runnable resident = () -> updatedTotal.addAndGet(tx.execute(s -> visitors.decideIfPending(
                visitorId, "HIEU_LUC", "CU_DAN", UUID.randomUUID(), Instant.now(), null, null)));
        Runnable guard = () -> updatedTotal.addAndGet(tx.execute(s -> visitors.decideIfPending(
                visitorId, "HIEU_LUC", "BAO_VE_GOI_DIEN", UUID.randomUUID(), Instant.now(), null, "da goi")));

        for (Runnable r : new Runnable[] {resident, guard}) {
            pool.submit(() -> {
                try {
                    start.await();
                    r.run();
                } catch (Throwable e) {
                    errors.add(e);
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
        pool.shutdown();

        assertThat(errors).as("khong luong nao duoc nhan loi").isEmpty();
        assertThat(updatedTotal.get()).as("dung mot quyet dinh duoc ghi").isEqualTo(1);
        String method = jdbc.queryForObject(
                "SELECT cach_duyet FROM residence.visitor WHERE id = ?", String.class, visitorId);
        assertThat(method).isIn("CU_DAN", "BAO_VE_GOI_DIEN");
    }
}
```

- [ ] **Step 9: Chạy test tranh chấp**

Run: `./mvnw -q -pl residence-service -am test -Dtest=VisitorDecisionConcurrencyTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: PASS. Test này là bảo đảm cho câu `UPDATE … WHERE status = 'CHO_DUYET'`, nên có thể xanh ngay lần đầu. Muốn chắc test thật sự bắt lỗi thì tạm xóa `AND v.status = 'CHO_DUYET'` khỏi query: test phải đỏ (`updatedTotal == 2`). Kiểm xong thì hoàn nguyên.

- [ ] **Step 10: Commit**

```bash
git add backend/residence-service/src/main/java/vn/edu/srp/residence/ \
        backend/residence-service/src/test/java/vn/edu/srp/residence/VisitorServiceTest.java \
        backend/residence-service/src/test/java/vn/edu/srp/residence/VisitorDecisionConcurrencyTest.java
git commit -m "feat:[BE][Residence] Duyet/tu choi luot khach nguyen tu, bao ve huy duoc khach vang lai

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 4: Thông báo khách vãng lai, cư dân thấy khách vãng lai của căn, lọc cho bảo vệ

**Files:**
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/VisitorRepository.java`
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/VisitorService.java`
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/VisitorController.java`
- Modify test: `backend/residence-service/src/test/java/vn/edu/srp/residence/VisitorServiceTest.java`

**Interfaces:**
- Consumes: `ResidentNotificationRepository` (có sẵn, package-private), `ResidentNotification(String audience, UUID userId, String apartmentCode, String title, String content, String type)`, `ResidentRepository.findAllByApartmentCodeAndStatus(String, String)`.
- Produces:
  - `VisitorRepository.findMine(UUID inviterId, String apartmentCode, Pageable): Page<Visitor>` (thay `findAllByInviterId`, xóa phương thức cũ)
  - `VisitorRepository.findByFilter(String apartmentCode, String status, String createdBy, Instant from, Instant to, Pageable)` (thêm `createdBy`; khoảng thời gian lọc theo nghĩa giao nhau)
  - `VisitorService.findAll(String role, String apartmentCode, String status, String createdBy, Instant from, Instant to, Integer page, Integer size)`
  - HTTP: `GET /visitors?createdBy=BAO_VE&status=CHO_DUYET&from=...&to=...`

- [ ] **Step 1: Viết test (đỏ)**

Trong `VisitorServiceTest.java`:

1. Thêm field mock (cạnh các `@Mock` đang có):

```java
    @Mock ResidentNotificationRepository notifications;
```

2. **Thay** test `myVisitsFiltersByInviter_notByApartmentCode` bằng:

```java
    @Test
    void myVisitsReturnsOwnInvitesPlusWalkInsOfOwnApartment() {
        // Khach do cu dan khac CUNG CAN moi thi khong thay; khach vang lai cua can thi thay,
        // vi nguoi nao trong can cung xac nhan duoc (spec 2026-10-02 muc 5.1).
        UUID userId = UUID.randomUUID();
        when(residents.findByUserId(userId)).thenReturn(Optional.of(residentA1101));
        when(visitors.findMine(eq(residentA1101.getId()), eq("A1-101"), any()))
                .thenReturn(new PageImpl<>(List.of()));

        visitorService.myVisits("RESIDENT", userId, null, null);

        verify(visitors).findMine(eq(residentA1101.getId()), eq("A1-101"), any());
    }
```

3. Trong `findAllLetsManagerSeeEverything`, sửa stub, verify và lời gọi service cho đủ tham số mới. Stub đổi thành `when(visitors.findByFilter(any(), any(), any(), any(), any(), any()))`. Mọi lời gọi `visitorService.findAll(role, apt, status, from, to, page, size)` chèn thêm `null` cho `createdBy` vào sau `status`. Làm tương tự cho `findAllForManagerAndSecurity_notResident`.

4. Thêm test thông báo:

```java
    @Test
    void guardRegisterNotifiesEveryActiveResidentWithAccount() {
        Resident withAccount = new Resident("Tran Thi B", "A1", "A1-101", "0902222222", null,
                "001234567891", "FEMALE", "ACTIVE", LocalDate.of(2022, 3, 15), null);
        withAccount.setUserId(UUID.randomUUID());
        Resident noAccount = residentA1101; // userId null -> khong gui duoc
        when(residents.findAllByApartmentCodeAndStatus("A1-101", "ACTIVE"))
                .thenReturn(List.of(withAccount, noAccount));

        visitorService.register(createRequest("A1-101"), "SECURITY", UUID.randomUUID());

        verify(notifications, times(1)).save(argThat(n ->
                n.getUserId().equals(withAccount.getUserId())
                        && "PERSONAL".equals(n.getAudience())
                        && "VISITOR_CONFIRMATION".equals(n.getType())
                        && "A1-101".equals(n.getApartmentCode())));
    }

    @Test
    void residentRegisterDoesNotNotify() {
        when(residents.findByUserId(any())).thenReturn(Optional.of(residentA1101));

        visitorService.register(createRequest(null), "RESIDENT", UUID.randomUUID());

        verify(notifications, never()).save(any());
    }
```

`Resident.setUserId(UUID)` (package-private) và các getter `getUserId/getAudience/getType/getApartmentCode` của `ResidentNotification` đều đã có sẵn.

- [ ] **Step 2: Chạy, xác nhận đỏ**

Run: `./mvnw -q -pl residence-service -am test -Dtest=VisitorServiceTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: FAIL khi biên dịch (`findMine` và `findByFilter` 6 tham số chưa tồn tại).

- [ ] **Step 3: Sửa repository**

Trong `VisitorRepository.java`, **xóa** `findAllByInviterId` và thay `findByFilter`:

```java
    /**
     * GET /visitors/toi: luot MINH moi, cong luot vang lai cua can minh (spec 2026-10-02 muc
     * 5.1). Luot cu dan khac cung can moi KHONG nam trong day.
     */
    @Query("""
            SELECT v FROM Visitor v
            WHERE v.inviterId = :inviterId
               OR (v.createdBy = 'BAO_VE' AND v.apartmentCode = :apartmentCode)
            """)
    Page<Visitor> findMine(@Param("inviterId") UUID inviterId,
                           @Param("apartmentCode") String apartmentCode,
                           Pageable pageable);

    /**
     * GET /visitors cho MANAGER/SECURITY. Khoang [from, to] loc theo nghia GIAO NHAU voi khoang
     * hieu luc — "khach co hieu luc trong hom nay" la luot bat dau truoc cuoi ngay VA ket thuc
     * sau dau ngay, khong phai luot nam tron trong ngay.
     */
    @Query("""
            SELECT v FROM Visitor v
            WHERE (:apartmentCode IS NULL OR v.apartmentCode = :apartmentCode)
              AND (:status IS NULL OR v.status = :status)
              AND (:createdBy IS NULL OR v.createdBy = :createdBy)
              AND (:from IS NULL OR v.validTo >= :from)
              AND (:to IS NULL OR v.validFrom <= :to)
            """)
    Page<Visitor> findByFilter(@Param("apartmentCode") String apartmentCode,
                                @Param("status") String status,
                                @Param("createdBy") String createdBy,
                                @Param("from") Instant from,
                                @Param("to") Instant to,
                                Pageable pageable);
```

- [ ] **Step 4: Sửa service**

Trong `VisitorService.java`:

1. Thêm field, tham số constructor và import `java.util.Objects`:

```java
    private final ResidentNotificationRepository notifications;

    VisitorService(VisitorRepository visitors, ResidentRepository residents, OutboxRecorder outbox,
                   ResidentNotificationRepository notifications) {
        this.visitors = visitors;
        this.residents = residents;
        this.outbox = outbox;
        this.notifications = notifications;
    }
```

2. Trong `register`, ngay sau `outbox.record(VisitorEvent.invited(v));`, thêm:

```java
        if (Visitor.BAO_VE.equals(createdBy)) {
            notifyApartment(v);
        }
```

3. Thêm phương thức:

```java
    /**
     * Khach vang lai dang dung o quay: bao cho MOI cu dan dang o can co tai khoan, ai mo app
     * truoc thi xac nhan. Can khong ai co tai khoan thi khong ai nhan — bao ve dung ghi de qua
     * dien thoai (spec 2026-10-02 muc 7).
     */
    private void notifyApartment(Visitor v) {
        String phone = v.getPhoneNumber() == null ? "" : " (" + v.getPhoneNumber() + ")";
        String content = "Khách " + v.getFullName() + phone + " đang chờ ở quầy bảo vệ để thăm căn "
                + v.getApartmentCode() + ". Mở mục Khách để cho vào hoặc từ chối.";
        residents.findAllByApartmentCodeAndStatus(v.getApartmentCode(), "ACTIVE").stream()
                .map(Resident::getUserId)
                .filter(Objects::nonNull)
                .forEach(userId -> notifications.save(new ResidentNotification("PERSONAL", userId,
                        v.getApartmentCode(), "Khách đang chờ bạn xác nhận", content, "VISITOR_CONFIRMATION")));
    }
```

4. Trong `myVisits`, thay lời gọi `visitors.findAllByInviterId(resident.getId(), ...)` bằng:

```java
        Page<Visitor> visitorPage = visitors.findMine(resident.getId(), resident.getApartmentCode(),
                Paging.read(page, size, Sort.by(Sort.Direction.DESC, "createdAt")));
```

Sửa Javadoc của `myVisits` cho đúng hành vi mới (lượt mình mời cộng lượt vãng lai của căn).

5. Đổi chữ ký `findAll` và lời gọi repository:

```java
    public PageResponse<VisitorResponse> findAll(String role, String apartmentCode, String status, String createdBy,
                                         Instant from, Instant to, Integer page, Integer size) {
        if (parseRoles(role).stream().noneMatch(VIEW_ALL_ROLES::contains)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen xem toan bo luot khach");
        }

        Page<Visitor> visitorPage = visitors.findByFilter(apartmentCode, status, createdBy, from, to,
                Paging.read(page, size, Sort.by(Sort.Direction.DESC, "createdAt")));
        return PageResponse.from(visitorPage, VisitorService::toResponse);
    }
```

- [ ] **Step 5: Sửa controller**

Trong `VisitorController.list`, thêm `@RequestParam(required = false) String createdBy,` ngay sau tham số `status`. Đổi lời gọi thành `visitorService.findAll(role, apartmentCode, status, createdBy, from, to, page, size)`.

- [ ] **Step 6: Chạy toàn bộ test residence**

Run: `./mvnw -q -pl residence-service -am test`
Expected: PASS toàn bộ module. Trong đó có test kiểm `ddl-auto=validate` (khớp entity với V23) và `@Query` JPQL được Spring kiểm khi nạp context.

- [ ] **Step 7: Commit**

```bash
git add backend/residence-service/src/main/java/vn/edu/srp/residence/ \
        backend/residence-service/src/test/java/vn/edu/srp/residence/VisitorServiceTest.java
git commit -m "feat:[BE][Residence] Bao cu dan khi co khach vang lai, cu dan thay khach vang lai cua can

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 5: Luật quét mới, sửa hai lỗi chiều OUT

**Files:**
- Modify: `backend/access-service/src/main/java/vn/edu/srp/access/ScanService.java`
- Modify: `backend/access-service/src/main/java/vn/edu/srp/access/dto/ScanResult.java`
- Modify test: `backend/access-service/src/test/java/vn/edu/srp/access/ScanServiceTest.java`

**Interfaces:**
- Consumes: `VisitorRead.getStatus()` (Task 2).
- Produces: `record ScanResult(boolean allowed, String reason, String fullName, String apartmentCode)` với `ScanResult.allow(String fullName, String apartmentCode)`, `ScanResult.refuse(String reason)`, `ScanResult.refuse(String reason, String fullName, String apartmentCode)`. Chữ ký `ScanService.scan(String rawCode, String direction, String gate, UUID guardId): ScanResult` giữ nguyên.

- [ ] **Step 1: Kiểm tra chỗ dùng `ScanResult`**

Run (ở gốc repo): `grep -rn "ScanResult" backend/access-service/src/main`
Expected: chỉ có `ScanService.java` và `dto/ScanResult.java`. Nếu có chỗ khác gọi `ScanResult.allow()` không đối số thì sửa chỗ đó trong cùng task.

- [ ] **Step 2: Viết test (đỏ)**

Thêm vào cuối `ScanServiceTest.java`:

```java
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
        assertThat(accessEvents.findByIdentifier(CODE)).hasSize(1);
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
        assertThat(accessEvents.findByIdentifier(CODE)).hasSize(1);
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
```

- [ ] **Step 3: Chạy, xác nhận đỏ**

Run: `./mvnw -q -pl access-service -am test -Dtest=ScanServiceTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: FAIL khi biên dịch (`r.fullName()` chưa tồn tại). Sau khi thêm hai trường vào `ScanResult` (Step 4), chạy lại thì 6 test mới đỏ vì sai hành vi, tức đúng là hai lỗi đã nêu.

- [ ] **Step 4: Mở rộng `ScanResult`**

```java
package vn.edu.srp.access.dto;

/**
 * Ket qua mot lan quet cong (spec 2026-10-02 muc 4.4). Khi allowed=false luon kem reason cu
 * the — bao ve dung truoc mat khach phai giai thich duoc vi sao. fullName/apartmentCode co khi
 * tim thay ma, de man hinh hien "CHO VAO — Nguyen Van A, A1-101".
 */
public record ScanResult(boolean allowed, String reason, String fullName, String apartmentCode) {

    public static ScanResult allow(String fullName, String apartmentCode) {
        return new ScanResult(true, null, fullName, apartmentCode);
    }

    public static ScanResult refuse(String reason) {
        return new ScanResult(false, reason, null, null);
    }

    public static ScanResult refuse(String reason, String fullName, String apartmentCode) {
        return new ScanResult(false, reason, fullName, apartmentCode);
    }
}
```

- [ ] **Step 5: Viết lại `ScanService.scan`**

Thay phương thức `scan` và `refuseAndRecord`. Giữ nguyên `normalize`, constructor và các field. Cập nhật Javadoc lớp: thay "spec muc 4.3" bằng "spec 2026-10-02 muc 4.4", và thêm câu "Chieu OUT KHONG kiem huy/duyet/han: khach da o trong toa thi luon phai ra duoc."

```java
    public ScanResult scan(String rawCode, String direction, String gate, UUID guardId) {
        String code = normalize(rawCode);

        if (code.isEmpty()) {
            return refuseAndRecord(code, null, direction, gate, guardId, "thieu ma");
        }

        VisitorRead visitor = visitors.findById(code).orElse(null);
        if (visitor == null) {
            return refuseAndRecord(code, null, direction, gate, guardId, "khong tim thay ma");
        }

        String refusal = "OUT".equals(direction) ? checkOut(code) : checkIn(code, visitor);
        if (refusal != null) {
            return refuseAndRecord(code, visitor, direction, gate, guardId, refusal);
        }

        try {
            events.saveAndFlush(AccessEvent.allow(code, visitor.getFullName(), visitor.getApartmentCode(),
                    direction, gate, guardId));
            return ScanResult.allow(visitor.getFullName(), visitor.getApartmentCode());
        } catch (DataIntegrityViolationException e) {
            // Luong kia vua thang cuoc giua hai lan kiem cua ta. Khong phai loi he thong —
            // day dung la dieu index sinh ra de chan. KHONG ghi them access_event tu choi o
            // day: INSERT vua that bai lam transaction hien tai (neu co) bi Postgres coi la
            // aborted, ghi tiep trong cung transaction chi nem tiep loi khac. Ban ghi ALLOWED
            // cua luong thang van la dau vet duy nhat can co cho lan quet nay.
            return ScanResult.refuse(alreadyDoneReason(direction), visitor.getFullName(), visitor.getApartmentCode());
        }
    }

    /** Thu tu IN o spec 2026-10-02 muc 4.4 — ly do DAU TIEN gap la ly do tra ve. */
    private String checkIn(String code, VisitorRead visitor) {
        switch (visitor.getStatus()) {
            case "DA_HUY" -> { return "luot tham da bi huy"; }
            case "CHO_DUYET" -> { return "chua duoc duyet"; }
            case "TU_CHOI" -> { return "luot tham da bi tu choi"; }
            default -> { }
        }
        Instant now = Instant.now();
        if (now.isBefore(visitor.getValidFrom())) return "chua toi gio hen";
        if (now.isAfter(visitor.getValidTo())) return "ma da het han";
        // Kiem phong thu; chot that la partial unique index access_khach_vao_mot_lan (V5).
        if (alreadyAllowed(code, "IN")) return alreadyDoneReason("IN");
        return null;
    }

    /**
     * Chieu OUT: chi can DA VAO va CHUA RA. Khong kiem huy, duyet hay han — khach o qua gio,
     * hoac luot bi huy khi khach dang trong toa, van phai ra duoc; neu khong danh sach "dang
     * trong toa" ket vinh vien.
     */
    private String checkOut(String code) {
        if (!alreadyAllowed(code, "IN")) return "chua co luot vao";
        // Kiem phong thu; chot that la partial unique index access_khach_ra_mot_lan (V5).
        if (alreadyAllowed(code, "OUT")) return alreadyDoneReason("OUT");
        return null;
    }

    private boolean alreadyAllowed(String code, String direction) {
        return events.existsByIdentifierAndDirectionAndDecisionAndAccessMethod(
                code, direction, AccessEvent.DECISION_ALLOWED, AccessEvent.ACCESS_METHOD_GATE_SCAN);
    }

    private static String alreadyDoneReason(String direction) {
        return "OUT".equals(direction) ? "da ghi ra roi" : "ma da duoc su dung";
    }

    private ScanResult refuseAndRecord(String code, VisitorRead visitor, String direction, String gate,
                                       UUID guardId, String reason) {
        String fullName = visitor == null ? null : visitor.getFullName();
        String apartmentCode = visitor == null ? null : visitor.getApartmentCode();
        events.saveAndFlush(AccessEvent.refuse(code, fullName, apartmentCode, direction, gate, guardId, reason));
        return ScanResult.refuse(reason, fullName, apartmentCode);
    }
```

- [ ] **Step 6: Chạy, xác nhận xanh**

Run: `./mvnw -q -pl access-service -am test -Dtest='ScanServiceTest,ScanConcurrencyTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: PASS toàn bộ, kể cả các test cũ (`raDirection_usesSeparateCheckFromVao`, `order_cancelledBeatsExpired`, `twoThreads_onlyOneGetsIn`).

- [ ] **Step 7: Commit**

```bash
git add backend/access-service/src/main/java/vn/edu/srp/access/ScanService.java \
        backend/access-service/src/main/java/vn/edu/srp/access/dto/ScanResult.java \
        backend/access-service/src/test/java/vn/edu/srp/access/ScanServiceTest.java
git commit -m "fix:[BE][Access] Quet cong: chan khach chua duyet, khach qua gio/bi huy van ghi ra duoc, ra phai co vao

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 6: Endpoint quét và danh sách đang trong tòa

**Files:**
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/dto/GateScanRequest.java`
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/dto/InsideRow.java`
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/dto/InsideVisitor.java`
- Modify: `backend/access-service/src/main/java/vn/edu/srp/access/AccessEventRepository.java`
- Modify: `backend/access-service/src/main/java/vn/edu/srp/access/ScanService.java`
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/GateController.java`
- Create test: `backend/access-service/src/test/java/vn/edu/srp/access/GateInsidePersistenceTest.java`

**Interfaces:**
- Consumes: `ScanService.scan` (Task 5).
- Produces:
  - `record GateScanRequest(String code, String direction, String gate)`
  - `record InsideRow(String code, String fullName, String apartmentCode, Instant enteredAt, Instant validTo)`
  - `record InsideVisitor(String code, String fullName, String apartmentCode, Instant enteredAt, Instant validTo, boolean overdue)`
  - `AccessEventRepository.findInside(): List<InsideRow>`
  - `ScanService.inside(): List<InsideVisitor>`
  - HTTP (access-service): `POST /security/gate/scan` → `ScanResult`; `GET /security/gate/inside` → `List<InsideVisitor>`. Qua gateway: `/api/v1/access/security/gate/...`.

- [ ] **Step 1: Tạo ba DTO**

`dto/GateScanRequest.java`:

```java
package vn.edu.srp.access.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Than POST /security/gate/scan. `code` KHONG @NotBlank: ma rong van phai di toi ScanService
 * de bi tu choi "thieu ma" VA duoc ghi lai — moi lan quet that bai la dau vet an ninh.
 */
public record GateScanRequest(
        @Size(max = 64) String code,
        @NotNull @Pattern(regexp = "IN|OUT") String direction,
        @Size(max = 50) String gate) {
}
```

`dto/InsideRow.java`:

```java
package vn.edu.srp.access.dto;

import java.time.Instant;

/** Projection cua AccessEventRepository.findInside(). validTo null khi visitor_read khong con hang. */
public record InsideRow(String code, String fullName, String apartmentCode, Instant enteredAt, Instant validTo) {
}
```

`dto/InsideVisitor.java`:

```java
package vn.edu.srp.access.dto;

import java.time.Instant;

/**
 * Mot khach dang trong toa (spec 2026-10-02 muc 5.2). overdue = da qua hieu_luc_den ma chua
 * ghi ra — KHONG tu dong dong, nguoi that xu ly (spec muc 2, quyet dinh 7).
 */
public record InsideVisitor(String code, String fullName, String apartmentCode, Instant enteredAt,
                            Instant validTo, boolean overdue) {
}
```

- [ ] **Step 2: Viết test (đỏ)**

Tạo `GateInsidePersistenceTest.java`:

```java
package vn.edu.srp.access;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import vn.edu.srp.access.dto.InsideVisitor;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** GET /security/gate/inside tren Postgres that. Moi test tu rollback. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(ScanService.class)
class GateInsidePersistenceTest {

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

    @Autowired ScanService scanService;
    @Autowired VisitorReadRepository visitorReads;
    @Autowired AccessEventRepository accessEvents;

    private static final UUID GUARD = UUID.randomUUID();

    private String visitor(Instant validTo) {
        String code = "IN" + (System.nanoTime() % 10_000_000_000L);
        visitorReads.saveAndFlush(new VisitorRead(code, "Khach " + code, "A1-101", null,
                Instant.now().minus(5, ChronoUnit.HOURS), validTo, "HIEU_LUC"));
        return code;
    }

    private void event(String code, String direction, String decision) {
        AccessEvent e = "ALLOWED".equals(decision)
                ? AccessEvent.allow(code, "Khach " + code, "A1-101", direction, "CONG_CHINH", GUARD)
                : AccessEvent.refuse(code, "Khach " + code, "A1-101", direction, "CONG_CHINH", GUARD, "thu");
        accessEvents.saveAndFlush(e);
    }

    private List<String> insideCodes() {
        return scanService.inside().stream().map(InsideVisitor::code).toList();
    }

    @Test
    @DisplayName("da vao chua ra -> co trong danh sach")
    void enteredNotExited_listed() {
        String code = visitor(Instant.now().plus(1, ChronoUnit.HOURS));
        event(code, "IN", "ALLOWED");

        assertThat(insideCodes()).contains(code);
    }

    @Test
    @DisplayName("da vao va da ra -> khong co")
    void enteredAndExited_notListed() {
        String code = visitor(Instant.now().plus(1, ChronoUnit.HOURS));
        event(code, "IN", "ALLOWED");
        event(code, "OUT", "ALLOWED");

        assertThat(insideCodes()).doesNotContain(code);
    }

    @Test
    @DisplayName("IN bi tu choi -> khong co")
    void deniedIn_notListed() {
        String code = visitor(Instant.now().plus(1, ChronoUnit.HOURS));
        event(code, "IN", "DENIED");

        assertThat(insideCodes()).doesNotContain(code);
    }

    @Test
    @DisplayName("qua hieu_luc_den ma chua ra -> overdue = true")
    void pastValidTo_flaggedOverdue() {
        String late = visitor(Instant.now().minus(1, ChronoUnit.HOURS));
        String onTime = visitor(Instant.now().plus(1, ChronoUnit.HOURS));
        event(late, "IN", "ALLOWED");
        event(onTime, "IN", "ALLOWED");

        List<InsideVisitor> inside = scanService.inside();

        assertThat(inside).filteredOn(v -> v.code().equals(late)).singleElement()
                .extracting(InsideVisitor::overdue).isEqualTo(true);
        assertThat(inside).filteredOn(v -> v.code().equals(onTime)).singleElement()
                .extracting(InsideVisitor::overdue).isEqualTo(false);
    }
}
```

- [ ] **Step 3: Chạy, xác nhận đỏ**

Run: `./mvnw -q -pl access-service -am test -Dtest=GateInsidePersistenceTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: FAIL khi biên dịch (`scanService.inside()` chưa tồn tại).

- [ ] **Step 4: Thêm `findInside` vào repository**

Trong `AccessEventRepository.java`, thêm import `vn.edu.srp.access.dto.InsideRow` và phương thức:

```java
    /**
     * Khach DANG TRONG TOA: co IN ALLOWED qua cong, chua co OUT ALLOWED. Chi dem GATE_SCAN —
     * luong verify va FACE_SCAN co quy tac ghi rieng tren cung bang.
     *
     * <p>Han che da biet: AccessRetentionService xoa access_event qua 30 ngay, nen mot luot
     * quen ghi ra lau hon the se roi khoi danh sach nay.
     */
    @Query("""
            select new vn.edu.srp.access.dto.InsideRow(e.identifier, e.subjectName, e.apartmentCode,
                   e.occurredAt, v.validTo)
            from AccessEvent e left join VisitorRead v on v.code = e.identifier
            where e.accessMethod = 'GATE_SCAN' and e.direction = 'IN' and e.decision = 'ALLOWED'
              and not exists (select 1 from AccessEvent o
                              where o.identifier = e.identifier and o.accessMethod = 'GATE_SCAN'
                                and o.direction = 'OUT' and o.decision = 'ALLOWED')
            order by e.occurredAt
            """)
    List<InsideRow> findInside();
```

- [ ] **Step 5: Thêm `inside()` vào `ScanService`**

Thêm import `java.util.List`, `vn.edu.srp.access.dto.InsideVisitor`, và phương thức:

```java
    /** GET /security/gate/inside — overdue suy ra luc doc, khong luu. */
    public List<InsideVisitor> inside() {
        Instant now = Instant.now();
        return events.findInside().stream()
                .map(r -> new InsideVisitor(r.code(), r.fullName(), r.apartmentCode(), r.enteredAt(),
                        r.validTo(), r.validTo() != null && now.isAfter(r.validTo())))
                .toList();
    }
```

- [ ] **Step 6: Tạo controller**

`GateController.java`:

```java
package vn.edu.srp.access;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.access.dto.GateScanRequest;
import vn.edu.srp.access.dto.InsideVisitor;
import vn.edu.srp.access.dto.ScanResult;

import java.util.List;
import java.util.UUID;

/**
 * Cong khach (spec 2026-10-02 muc 5.2). Dat duoi /security nhu cac endpoint bao ve khac; qua
 * gateway la /api/v1/access/security/gate/** (StripPrefix=3), chi SECURITY goi duoc.
 * Tu choi KHONG phai loi HTTP: luon 200 kem ScanResult de man hinh hien ly do.
 */
@RestController
@RequestMapping("/security/gate")
public class GateController {

    private final ScanService scanService;

    GateController(ScanService scanService) {
        this.scanService = scanService;
    }

    @PostMapping("/scan")
    ScanResult scan(@RequestHeader("X-User-Id") UUID guardId, @Valid @RequestBody GateScanRequest req) {
        return scanService.scan(req.code(), req.direction(), req.gate(), guardId);
    }

    @GetMapping("/inside")
    List<InsideVisitor> inside() {
        return scanService.inside();
    }
}
```

- [ ] **Step 7: Chạy toàn bộ test access**

Run: `./mvnw -q -pl access-service -am test`
Expected: PASS toàn bộ module.

- [ ] **Step 8: Commit**

```bash
git add backend/access-service/src/main/java/vn/edu/srp/access/ \
        backend/access-service/src/test/java/vn/edu/srp/access/GateInsidePersistenceTest.java
git commit -m "feat:[BE][Access] Mo cong quet khach va danh sach khach dang trong toa

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 7: Gateway mở `/residence/visitors/**` cho bảo vệ và cư dân

**Files:**
- Modify: `backend/api-gateway/src/main/java/vn/edu/srp/gateway/config/SecurityConfig.java`
- Modify test: `backend/api-gateway/src/test/java/vn/edu/srp/gateway/GatewayErrorTest.java`

**Interfaces:**
- Produces: `/api/v1/residence/visitors` và `/api/v1/residence/visitors/**` cho phép `ADMIN, MANAGER, SECURITY, RESIDENT`, mọi phương thức.

- [ ] **Step 1: Viết test (đỏ)**

Thêm vào `GatewayErrorTest.java` (dùng mẫu "qua được tầng phân quyền" = status khác 403; phía sau không có dịch vụ nên sẽ nhận 503 fallback):

```java
    @Test
    @DisplayName("bao ve tao khach vang lai qua /residence/visitors -> qua duoc tang phan quyen")
    void guardCreatesWalkIn() {
        client.post().uri("/api/v1/residence/visitors")
                .header("Authorization", "Bearer hop-le-baove")
                .header("Content-Type", "application/json")
                .bodyValue("{}")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions
                        .assertThat(status).isNotEqualTo(403));
    }

    @Test
    @DisplayName("cu dan xac nhan khach vang lai -> qua duoc tang phan quyen")
    void residentDecidesVisitor() {
        client.patch().uri("/api/v1/residence/visitors/00000000-0000-0000-0000-000000000001/decision")
                .header("Authorization", "Bearer hop-le-cudan")
                .header("Content-Type", "application/json")
                .bodyValue("{}")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions
                        .assertThat(status).isNotEqualTo(403));
    }

    @Test
    @DisplayName("mo /visitors cho bao ve KHONG mo danh ba cu dan")
    void guardStillBlockedFromResidentDirectory() {
        client.get().uri("/api/v1/residence/residents")
                .header("Authorization", "Bearer hop-le-baove")
                .exchange()
                .expectStatus().isForbidden();
    }
```

- [ ] **Step 2: Chạy, xác nhận đỏ**

Run: `./mvnw -q -pl api-gateway -am test -Dtest=GatewayErrorTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: `guardCreatesWalkIn` và `residentDecidesVisitor` FAIL (nhận 403). `guardStillBlockedFromResidentDirectory` PASS.

- [ ] **Step 3: Thêm luật vào `SecurityConfig`**

Chèn ngay **trước** dòng `.pathMatchers("/api/v1/residence/resident/internal/**").denyAll()`:

```java
                        // Khach tham (spec 2026-10-02 muc 5.3): cu dan tu dang ky va xac nhan
                        // khach, bao ve tao khach vang lai va ghi de. Loc theo ban ghi (ai duoc
                        // duyet/huy luot nao) nam trong VisitorService — gateway khong biet ban
                        // ghi thuoc ve ai. Phai dat TRUOC luat /residence/** tong quat.
                        .pathMatchers("/api/v1/residence/visitors", "/api/v1/residence/visitors/**")
                                .hasAnyRole("ADMIN", "MANAGER", "SECURITY", "RESIDENT")
```

Xóa khối comment `// TODO khi lam residence-service: cu dan can GHI o hai cho ...` (ba dòng). Phần `/residence/visitors` đã xong; phương tiện thì đã đi qua `/residence/resident/vehicles`.

- [ ] **Step 4: Chạy, xác nhận xanh**

Run: `./mvnw -q -pl api-gateway -am test`
Expected: PASS toàn bộ module.

- [ ] **Step 5: Commit**

```bash
git add backend/api-gateway/src/main/java/vn/edu/srp/gateway/config/SecurityConfig.java \
        backend/api-gateway/src/test/java/vn/edu/srp/gateway/GatewayErrorTest.java
git commit -m "feat:[BE][Gateway] Mo /residence/visitors cho bao ve va cu dan

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 8: Kiểm chứng đầu cuối qua gateway

Không viết code mới. Task này chứng minh lát 1 chạy thật với Kafka, outbox và gateway.

**Files:** không có.

- [ ] **Step 1: Chạy toàn bộ test ba module**

Run: `./mvnw -q -pl residence-service,access-service,api-gateway -am test`
Expected: PASS toàn bộ. Nếu đỏ, dừng lại và sửa trước khi đi tiếp.

- [ ] **Step 2: Dựng hệ thống**

Gọi skill `run-smart-apartment-platform` để dựng hạ tầng Docker, các dịch vụ Java và gateway. Lấy ba token đăng nhập (SECURITY, RESIDENT có hồ sơ cư dân ở căn `$CAN`, MANAGER) theo hướng dẫn trong skill, rồi đặt biến `$GW` (gốc gateway), `$TOKEN_BV`, `$TOKEN_CD`, `$TOKEN_QL`, `$CAN`.

- [ ] **Step 3: Luồng khách vãng lai**

```bash
# 1. Bao ve tao khach vang lai -> 201, status CHO_DUYET
VID=$(curl -s -X POST "$GW/api/v1/residence/visitors" -H "Authorization: Bearer $TOKEN_BV" \
  -H 'Content-Type: application/json' \
  -d "{\"fullName\":\"Khach E2E\",\"phone\":\"0909000000\",\"apartmentCode\":\"$CAN\",
       \"validFrom\":\"$(date -u +%Y-%m-%dT%H:%M:%SZ)\",\"validTo\":\"$(date -u -v+4H +%Y-%m-%dT%H:%M:%SZ)\"}" \
  | tee /dev/stderr | jq -r .id)
CODE=$(curl -s "$GW/api/v1/residence/visitors?createdBy=BAO_VE&status=CHO_DUYET" \
  -H "Authorization: Bearer $TOKEN_BV" | jq -r ".content[] | select(.id==\"$VID\") | .code")

# 2. Quet truoc khi duyet -> allowed=false, reason "chua duoc duyet"
sleep 2
curl -s -X POST "$GW/api/v1/access/security/gate/scan" -H "Authorization: Bearer $TOKEN_BV" \
  -H 'Content-Type: application/json' -d "{\"code\":\"$CODE\",\"direction\":\"IN\",\"gate\":\"CONG_CHINH\"}"

# 3. Cu dan thay khach vang lai trong /toi va xac nhan -> status HIEU_LUC, approvalMethod CU_DAN
curl -s "$GW/api/v1/residence/visitors/toi" -H "Authorization: Bearer $TOKEN_CD" | jq ".content[] | select(.id==\"$VID\")"
curl -s -X PATCH "$GW/api/v1/residence/visitors/$VID/decision" -H "Authorization: Bearer $TOKEN_CD" \
  -H 'Content-Type: application/json' -d '{"decision":"DUYET"}'

# 4. Bao ve ghi de sau khi cu dan da duyet -> 409 "luot da duoc xu ly"
curl -s -o /dev/null -w '%{http_code}\n' -X PATCH "$GW/api/v1/residence/visitors/$VID/decision" \
  -H "Authorization: Bearer $TOKEN_BV" -H 'Content-Type: application/json' -d '{"decision":"DUYET","note":"da goi"}'

# 5. Quet VAO -> allowed=true kem fullName/apartmentCode; danh sach dang trong toa co $CODE
sleep 2
curl -s -X POST "$GW/api/v1/access/security/gate/scan" -H "Authorization: Bearer $TOKEN_BV" \
  -H 'Content-Type: application/json' -d "{\"code\":\"$CODE\",\"direction\":\"IN\",\"gate\":\"CONG_CHINH\"}"
curl -s "$GW/api/v1/access/security/gate/inside" -H "Authorization: Bearer $TOKEN_BV" | jq ".[] | select(.code==\"$CODE\")"

# 6. Quet RA -> allowed=true; danh sach khong con $CODE
curl -s -X POST "$GW/api/v1/access/security/gate/scan" -H "Authorization: Bearer $TOKEN_BV" \
  -H 'Content-Type: application/json' -d "{\"code\":\"$CODE\",\"direction\":\"OUT\",\"gate\":\"CONG_CHINH\"}"
curl -s "$GW/api/v1/access/security/gate/inside" -H "Authorization: Bearer $TOKEN_BV" | jq "[.[] | select(.code==\"$CODE\")] | length"
```

Expected theo đúng chú thích từng bước. Cuối cùng in ra `0`. Ngoài ra, chuông thông báo của cư dân (`GET $GW/api/v1/residence/resident/notifications`) có một mục `VISITOR_CONFIRMATION`.

- [ ] **Step 4: Luồng khách đăng ký trước**

```bash
# Cu dan tao -> CHO_DUYET; quan ly duyet -> HIEU_LUC, approvalMethod QUAN_LY
VID2=$(curl -s -X POST "$GW/api/v1/residence/visitors" -H "Authorization: Bearer $TOKEN_CD" \
  -H 'Content-Type: application/json' \
  -d "{\"fullName\":\"Khach Hen Truoc\",\"validFrom\":\"$(date -u +%Y-%m-%dT%H:%M:%SZ)\",
       \"validTo\":\"$(date -u -v+2H +%Y-%m-%dT%H:%M:%SZ)\"}" | jq -r .id)
curl -s -o /dev/null -w '%{http_code}\n' -X PATCH "$GW/api/v1/residence/visitors/$VID2/decision" \
  -H "Authorization: Bearer $TOKEN_BV" -H 'Content-Type: application/json' -d '{"decision":"DUYET","note":"x"}'
curl -s -X PATCH "$GW/api/v1/residence/visitors/$VID2/decision" -H "Authorization: Bearer $TOKEN_QL" \
  -H 'Content-Type: application/json' -d '{"decision":"DUYET"}' | jq '{status, approvalMethod}'
```

Expected: lệnh thứ hai in `403` (bảo vệ không được duyệt khách đăng ký trước). Lệnh thứ ba in `{"status":"HIEU_LUC","approvalMethod":"QUAN_LY"}`.

- [ ] **Step 5: Báo cáo**

Ghi lại kết quả từng bước. Bước nào lệch so với Expected thì báo nguyên văn output, không tự kết luận là đạt.
