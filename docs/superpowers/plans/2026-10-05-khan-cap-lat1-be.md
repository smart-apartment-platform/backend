# Khẩn cấp — Lát 1: Backend (residence-service + gateway) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Cư dân tạo/hủy ca khẩn cấp; bảo vệ tiếp nhận/đóng ca; bảo vệ + quản lý đọc danh sách ca đang mở (poll 3s) và lịch sử kèm thời gian phản hồi/xử lý.

**Architecture:** Bảng `emergency` mới trong residence-service (biết sẵn cư dân/căn hộ). Một `EmergencyService` giữ toàn bộ luật chuyển trạng thái; một `EmergencyController` phục vụ hai nhóm đường dẫn (`/resident/emergencies/**` cho cư dân, `/emergencies/**` cho bảo vệ/quản lý). Gateway phân quyền theo đường dẫn + phương thức. Mỗi lần chuyển trạng thái ghi outbox event lên topic mới `emergency.events` (chưa có consumer).

**Tech Stack:** Java 21, Spring Boot, Spring Data JPA, Flyway, Postgres, Kafka outbox (`common-lib`), Spring Cloud Gateway (WebFlux security), JUnit 5 + Mockito + `@WebMvcTest` + `@DataJpaTest` (Postgres dev thật).

**Spec:** `docs/superpowers/specs/2026-10-05-khan-cap-design.md`

## Global Constraints

- Loại: `FIRE`, `MEDICAL`, `SECURITY`, `GAS_LEAK`, `OTHER`. Trạng thái: `NEW`, `ACKNOWLEDGED`, `RESOLVED`, `CANCELLED`.
- `apartment_code`, `block`, `floor`, `reporter_name`, `reporter_phone` lấy từ hồ sơ phía server theo `X-User-Id` — **không bao giờ** đọc từ thân request.
- Một người tối đa một ca NEW/ACKNOWLEDGED (kiểm ở service + partial unique index ở DB).
- Cư dân chỉ hủy ca của chính mình khi `NEW`. Chỉ `SECURITY` tiếp nhận (`NEW→ACKNOWLEDGED`) và đóng ca (`ACKNOWLEDGED→RESOLVED`).
- Gateway: `GET /api/v1/residence/emergencies/**` cho `ADMIN, MANAGER, SECURITY`; mọi phương thức khác ở đó chỉ `SECURITY`. Đặt TRƯỚC luật `/api/v1/residence/**` tổng quát.
- Topic mới: `emergency.events`.
- Migration residence tiếp theo: `V27__khan_cap.sql`.
- Code comment tiếng Việt không dấu, theo phong cách file xung quanh. Không Lombok. Entity: UUID tự sinh, constructor protected không tham số.
- Commit: `<type>:[BE][Residence|Gateway] <tóm tắt không dấu>` + dòng `Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>`.
- Git trong worktree này: dùng `/usr/bin/git` (hook rtk chặn `git` trần).
- Lệnh Maven chạy từ `backend/`. Test `@DataJpaTest` cần Postgres dev ở `localhost:55432` (dựng bằng skill `run-smart-apartment-platform` hoặc `docker compose -f infra/docker-compose.infra.yml up -d postgres`).

## File Structure

| File | Trách nhiệm |
|---|---|
| Create `backend/residence-service/src/main/resources/db/migration/V27__khan_cap.sql` | Bảng `emergency`, check constraints, chỉ mục, partial unique index |
| Create `backend/residence-service/src/main/java/vn/edu/srp/residence/EmergencyType.java` | Enum loại |
| Create `backend/residence-service/src/main/java/vn/edu/srp/residence/EmergencyStatus.java` | Enum trạng thái + `OPEN` |
| Create `backend/residence-service/src/main/java/vn/edu/srp/residence/Emergency.java` | Entity + chuyển trạng thái (ném `ApiException` 409 khi sai) |
| Create `backend/residence-service/src/main/java/vn/edu/srp/residence/EmergencyRepository.java` | Truy vấn |
| Create `backend/residence-service/src/main/java/vn/edu/srp/residence/EmergencyEvent.java` | Outbox event |
| Create `backend/residence-service/src/main/java/vn/edu/srp/residence/EmergencyService.java` | Nghiệp vụ |
| Create `backend/residence-service/src/main/java/vn/edu/srp/residence/EmergencyController.java` | REST |
| Create `backend/residence-service/src/main/java/vn/edu/srp/residence/dto/CreateEmergencyRequest.java`, `ResolveEmergencyRequest.java`, `EmergencyResponse.java` | DTO |
| Modify `backend/common-lib/src/main/java/vn/edu/srp/common/event/Topics.java` | `EMERGENCY_EVENTS` |
| Modify `infra/kafka/create-topics.sh` | Tạo topic |
| Modify `backend/api-gateway/src/main/java/vn/edu/srp/gateway/config/SecurityConfig.java` | Luật phân quyền |
| Test `backend/residence-service/src/test/java/vn/edu/srp/residence/EmergencyTest.java` | Chuyển trạng thái của entity |
| Test `.../EmergencyServiceTest.java`, `.../EmergencyControllerTest.java`, `.../EmergencyPersistenceTest.java`, `.../EmergencyEventTest.java` | |
| Modify test `backend/api-gateway/src/test/java/vn/edu/srp/gateway/GatewayErrorTest.java` | Luật gateway |

---

### Task 1: Migration + entity + repository

**Files:**
- Create: `backend/residence-service/src/main/resources/db/migration/V27__khan_cap.sql`
- Create: `backend/residence-service/src/main/java/vn/edu/srp/residence/EmergencyType.java`
- Create: `backend/residence-service/src/main/java/vn/edu/srp/residence/EmergencyStatus.java`
- Create: `backend/residence-service/src/main/java/vn/edu/srp/residence/Emergency.java`
- Create: `backend/residence-service/src/main/java/vn/edu/srp/residence/EmergencyRepository.java`
- Test: `backend/residence-service/src/test/java/vn/edu/srp/residence/EmergencyTest.java`
- Test: `backend/residence-service/src/test/java/vn/edu/srp/residence/EmergencyPersistenceTest.java`

**Interfaces:**
- Produces:
  - `enum EmergencyType { FIRE, MEDICAL, SECURITY, GAS_LEAK, OTHER }`
  - `enum EmergencyStatus { NEW, ACKNOWLEDGED, RESOLVED, CANCELLED; static final Set<EmergencyStatus> OPEN }`
  - `Emergency(EmergencyType type, String note, String apartmentCode, String block, Short floor, UUID reporterUserId, String reporterName, String reporterPhone)`
  - `void acknowledge(UUID by)`, `void resolve(UUID by, String note)`, `void cancel()` — sai trạng thái → `ApiException(CONFLICT, ...)`
  - `Long responseSeconds()`, `Long handleSeconds()` (null khi chưa có mốc)
  - getters: `getId, getType, getNote, getApartmentCode, getBlock, getFloor, getReporterUserId, getReporterName, getReporterPhone, getStatus, getCreatedAt, getAcknowledgedAt, getAcknowledgedBy, getResolvedAt, getResolvedBy, getResolutionNote, getCancelledAt`
  - `EmergencyRepository`: `existsByReporterUserIdAndStatusIn(UUID, Collection<EmergencyStatus>)`, `Optional<Emergency> findFirstByReporterUserIdOrderByCreatedAtDesc(UUID)`, `List<Emergency> findAllByStatusIn(Collection<EmergencyStatus>)`, `Page<Emergency> findAllBy(Pageable)`, `Page<Emergency> findAllByStatus(EmergencyStatus, Pageable)`, `Optional<Emergency> findByIdForUpdate(UUID)` (khóa hàng)

- [ ] **Step 1: Viết test entity (đỏ)**

`backend/residence-service/src/test/java/vn/edu/srp/residence/EmergencyTest.java`:

```java
package vn.edu.srp.residence;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Luat chuyen trang thai cua mot ca khan cap (spec muc 4). */
class EmergencyTest {

    private static Emergency moi() {
        return new Emergency(EmergencyType.FIRE, "bep chay", "A1-101", "A1", (short) 1,
                UUID.randomUUID(), "Nguyen Van A", "0901111111");
    }

    @Test
    void caMoiLaNewVaChuaCoThoiGian() {
        Emergency e = moi();
        assertThat(e.getStatus()).isEqualTo(EmergencyStatus.NEW);
        assertThat(e.responseSeconds()).isNull();
        assertThat(e.handleSeconds()).isNull();
    }

    @Test
    void tiepNhanRoiDongCaGhiDuMoc() {
        Emergency e = moi();
        UUID guard = UUID.randomUUID();

        e.acknowledge(guard);
        assertThat(e.getStatus()).isEqualTo(EmergencyStatus.ACKNOWLEDGED);
        assertThat(e.getAcknowledgedBy()).isEqualTo(guard);
        assertThat(e.responseSeconds()).isNotNull().isGreaterThanOrEqualTo(0);

        e.resolve(guard, "da dap tat");
        assertThat(e.getStatus()).isEqualTo(EmergencyStatus.RESOLVED);
        assertThat(e.getResolvedBy()).isEqualTo(guard);
        assertThat(e.getResolutionNote()).isEqualTo("da dap tat");
        assertThat(e.handleSeconds()).isNotNull().isGreaterThanOrEqualTo(0);
    }

    @Test
    void tiepNhanHaiLan_409() {
        Emergency e = moi();
        e.acknowledge(UUID.randomUUID());
        assertThatThrownBy(() -> e.acknowledge(UUID.randomUUID()))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void dongCaKhiChuaTiepNhan_409() {
        Emergency e = moi();
        assertThatThrownBy(() -> e.resolve(UUID.randomUUID(), null))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void huyChiKhiNew() {
        Emergency e = moi();
        e.cancel();
        assertThat(e.getStatus()).isEqualTo(EmergencyStatus.CANCELLED);
        assertThat(e.getCancelledAt()).isNotNull();

        Emergency daTiepNhan = moi();
        daTiepNhan.acknowledge(UUID.randomUUID());
        assertThatThrownBy(daTiepNhan::cancel)
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void ghiChuRongThanhNull() {
        Emergency e = new Emergency(EmergencyType.OTHER, "   ", "A1-101", "A1", null,
                UUID.randomUUID(), "Nguyen Van A", null);
        assertThat(e.getNote()).isNull();
    }
}
```

- [ ] **Step 2: Chạy để thấy đỏ**

Run: `cd backend && ./mvnw -q -pl residence-service -am test -Dtest=EmergencyTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: FAIL biên dịch — `cannot find symbol: class Emergency`.

- [ ] **Step 3: Migration**

`backend/residence-service/src/main/resources/db/migration/V27__khan_cap.sql`:

```sql
-- Khan cap (spec 2026-10-05): cu dan bao, bao ve tiep nhan va dong ca.
-- Can ho/tang/ten/SDT chup lai luc bao: ho so cu dan doi ve sau khong lam sai lich su.
CREATE TABLE emergency (
    id               UUID PRIMARY KEY,
    type             VARCHAR(20)  NOT NULL,
    note             VARCHAR(500),
    apartment_code   VARCHAR(20)  NOT NULL,
    block            VARCHAR(10),
    floor            SMALLINT,
    reporter_user_id UUID         NOT NULL,
    reporter_name    VARCHAR(150) NOT NULL,
    reporter_phone   VARCHAR(20),
    status           VARCHAR(20)  NOT NULL DEFAULT 'NEW',
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    acknowledged_at  TIMESTAMPTZ,
    acknowledged_by  UUID,
    resolved_at      TIMESTAMPTZ,
    resolved_by      UUID,
    resolution_note  VARCHAR(1000),
    cancelled_at     TIMESTAMPTZ,
    CONSTRAINT emergency_loai CHECK (type IN ('FIRE', 'MEDICAL', 'SECURITY', 'GAS_LEAK', 'OTHER')),
    CONSTRAINT emergency_trang_thai CHECK (status IN ('NEW', 'ACKNOWLEDGED', 'RESOLVED', 'CANCELLED')),
    -- Da qua buoc tiep nhan thi phai biet ai va luc nao — khong thi khong do duoc thoi gian phan hoi.
    CONSTRAINT emergency_tiep_nhan_co_moc CHECK (
        status NOT IN ('ACKNOWLEDGED', 'RESOLVED')
        OR (acknowledged_at IS NOT NULL AND acknowledged_by IS NOT NULL)),
    CONSTRAINT emergency_dong_ca_co_moc CHECK (
        status <> 'RESOLVED' OR (resolved_at IS NOT NULL AND resolved_by IS NOT NULL)),
    CONSTRAINT emergency_huy_co_moc CHECK (status <> 'CANCELLED' OR cancelled_at IS NOT NULL)
);

-- Poll 3 giay cua bao ve: "moi ca dang mo, ca moi nhat/cu nhat".
CREATE INDEX emergency_trang_thai_tao_luc ON emergency (status, created_at);

-- Chot chan cho "mot nguoi mot ca dang mo": bam dup hai request song song thi kiem tra
-- trong service khong chan duoc, rang buoc nay moi chan.
CREATE UNIQUE INDEX emergency_mot_ca_mo_moi_nguoi ON emergency (reporter_user_id)
    WHERE status IN ('NEW', 'ACKNOWLEDGED');
```

- [ ] **Step 4: Enum + entity + repository**

`EmergencyType.java`:

```java
package vn.edu.srp.residence;

/** Loai khan cap cu dan chon khi bam (spec muc 3). Ten la gia tri luu DB va hop dong JSON. */
public enum EmergencyType {
    FIRE, MEDICAL, SECURITY, GAS_LEAK, OTHER
}
```

`EmergencyStatus.java`:

```java
package vn.edu.srp.residence;

import java.util.Set;

/** Vong doi mot ca khan cap: NEW -> ACKNOWLEDGED -> RESOLVED, hoac NEW -> CANCELLED. */
public enum EmergencyStatus {
    NEW, ACKNOWLEDGED, RESOLVED, CANCELLED;

    /** Ca "dang mo": con hien tren banner bao ve va chan cu dan bao them ca thu hai. */
    public static final Set<EmergencyStatus> OPEN = Set.of(NEW, ACKNOWLEDGED);
}
```

`Emergency.java`:

```java
package vn.edu.srp.residence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.springframework.http.HttpStatus;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Mot ca khan cap do cu dan bao (spec 2026-10-05).
 *
 * <p>Luat chuyen trang thai nam o day chu khong nam trong service: moi duong goi (bao ve,
 * cu dan, test) deu phai qua cung mot cua, khong ai set thang status duoc.
 */
@Entity
@Table(name = "emergency")
public class Emergency {

    @Id private UUID id;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private EmergencyType type;
    private String note;
    @Column(name = "apartment_code", nullable = false) private String apartmentCode;
    private String block;
    private Short floor;
    @Column(name = "reporter_user_id", nullable = false) private UUID reporterUserId;
    @Column(name = "reporter_name", nullable = false) private String reporterName;
    @Column(name = "reporter_phone") private String reporterPhone;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private EmergencyStatus status;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @Column(name = "acknowledged_at") private Instant acknowledgedAt;
    @Column(name = "acknowledged_by") private UUID acknowledgedBy;
    @Column(name = "resolved_at") private Instant resolvedAt;
    @Column(name = "resolved_by") private UUID resolvedBy;
    @Column(name = "resolution_note") private String resolutionNote;
    @Column(name = "cancelled_at") private Instant cancelledAt;

    protected Emergency() {
        // JPA
    }

    Emergency(EmergencyType type, String note, String apartmentCode, String block, Short floor,
              UUID reporterUserId, String reporterName, String reporterPhone) {
        this.id = UUID.randomUUID();
        this.type = type;
        this.note = blankToNull(note);
        this.apartmentCode = apartmentCode;
        this.block = block;
        this.floor = floor;
        this.reporterUserId = reporterUserId;
        this.reporterName = reporterName;
        this.reporterPhone = reporterPhone;
        this.status = EmergencyStatus.NEW;
        this.createdAt = Instant.now();
    }

    void acknowledge(UUID by) {
        requireStatus(EmergencyStatus.NEW, "ca nay da duoc tiep nhan hoac da dong");
        this.status = EmergencyStatus.ACKNOWLEDGED;
        this.acknowledgedAt = Instant.now();
        this.acknowledgedBy = by;
    }

    void resolve(UUID by, String note) {
        requireStatus(EmergencyStatus.ACKNOWLEDGED, "chi dong duoc ca da tiep nhan");
        this.status = EmergencyStatus.RESOLVED;
        this.resolvedAt = Instant.now();
        this.resolvedBy = by;
        this.resolutionNote = blankToNull(note);
    }

    void cancel() {
        requireStatus(EmergencyStatus.NEW, "bao ve da tiep nhan, khong huy duoc nua");
        this.status = EmergencyStatus.CANCELLED;
        this.cancelledAt = Instant.now();
    }

    /** Thoi gian phan hoi: tu luc bao den luc bao ve tiep nhan. */
    public Long responseSeconds() {
        return acknowledgedAt == null ? null : Duration.between(createdAt, acknowledgedAt).toSeconds();
    }

    /** Thoi gian xu ly: tu luc bao den luc dong ca. */
    public Long handleSeconds() {
        return resolvedAt == null ? null : Duration.between(createdAt, resolvedAt).toSeconds();
    }

    private void requireStatus(EmergencyStatus expected, String message) {
        if (status != expected) {
            throw new ApiException(HttpStatus.CONFLICT, message);
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    public UUID getId() { return id; }
    public EmergencyType getType() { return type; }
    public String getNote() { return note; }
    public String getApartmentCode() { return apartmentCode; }
    public String getBlock() { return block; }
    public Short getFloor() { return floor; }
    public UUID getReporterUserId() { return reporterUserId; }
    public String getReporterName() { return reporterName; }
    public String getReporterPhone() { return reporterPhone; }
    public EmergencyStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getAcknowledgedAt() { return acknowledgedAt; }
    public UUID getAcknowledgedBy() { return acknowledgedBy; }
    public Instant getResolvedAt() { return resolvedAt; }
    public UUID getResolvedBy() { return resolvedBy; }
    public String getResolutionNote() { return resolutionNote; }
    public Instant getCancelledAt() { return cancelledAt; }
}
```

`EmergencyRepository.java`:

```java
package vn.edu.srp.residence;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmergencyRepository extends JpaRepository<Emergency, UUID> {

    boolean existsByReporterUserIdAndStatusIn(UUID reporterUserId, Collection<EmergencyStatus> statuses);

    Optional<Emergency> findFirstByReporterUserIdOrderByCreatedAtDesc(UUID reporterUserId);

    List<Emergency> findAllByStatusIn(Collection<EmergencyStatus> statuses);

    Page<Emergency> findAllBy(Pageable pageable);

    Page<Emergency> findAllByStatus(EmergencyStatus status, Pageable pageable);

    /**
     * Doc co KHOA HANG cho tiep nhan/dong ca: hai bao ve bam "Tiep nhan" cung luc thi nguoi
     * sau phai cho nguoi truoc commit roi moi thay ACKNOWLEDGED va nhan 409 — khong khoa thi
     * ca hai deu thay NEW va nguoi sau ghi de moc tiep nhan cua nguoi truoc.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Emergency e where e.id = :id")
    Optional<Emergency> findByIdForUpdate(@Param("id") UUID id);
}
```

- [ ] **Step 5: Chạy test entity (xanh)**

Run: `cd backend && ./mvnw -q -pl residence-service -am test -Dtest=EmergencyTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: PASS, 6 tests.

- [ ] **Step 6: Viết test persistence**

`backend/residence-service/src/test/java/vn/edu/srp/residence/EmergencyPersistenceTest.java` — chép nguyên khối `@DynamicPropertySource datasourceProps` từ `VisitorPersistenceTest` (dòng 27–44), phần còn lại:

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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Rang buoc cua V27__khan_cap.sql tren Postgres THAT. Moi test tu rollback; dung
 * reporter_user_id ngau nhien nen khong dung du lieu chung cua DB dev.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class EmergencyPersistenceTest {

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

    @Autowired EmergencyRepository emergencies;
    @Autowired JdbcTemplate jdbc;

    private static Emergency ca(UUID reporter) {
        return new Emergency(EmergencyType.MEDICAL, null, "A1-101", "A1", (short) 1,
                reporter, "Nguyen Van A", "0901111111");
    }

    @Test
    @DisplayName("hai ca dang mo cua cung mot nguoi -> DB tu choi")
    void secondOpenCaseRejected() {
        UUID reporter = UUID.randomUUID();
        emergencies.saveAndFlush(ca(reporter));

        assertThatThrownBy(() -> emergencies.saveAndFlush(ca(reporter)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("ca cu da huy thi bao ca moi duoc")
    void newCaseAfterCancelAllowed() {
        UUID reporter = UUID.randomUUID();
        Emergency cu = ca(reporter);
        cu.cancel();
        emergencies.saveAndFlush(cu);

        emergencies.saveAndFlush(ca(reporter));

        assertThat(emergencies.existsByReporterUserIdAndStatusIn(reporter, EmergencyStatus.OPEN)).isTrue();
    }

    @Test
    @DisplayName("RESOLVED ma thieu moc dong ca -> DB tu choi")
    void resolvedWithoutTimestampRejected() {
        Emergency e = emergencies.saveAndFlush(ca(UUID.randomUUID()));

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE residence.emergency SET status = 'RESOLVED' WHERE id = ?", e.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("findAllByStatusIn tra ca moi tao (dem tuong doi)")
    void openQueryIncludesNewCase() {
        long truoc = emergencies.findAllByStatusIn(EmergencyStatus.OPEN).size();
        emergencies.saveAndFlush(ca(UUID.randomUUID()));

        assertThat(emergencies.findAllByStatusIn(EmergencyStatus.OPEN)).hasSize((int) truoc + 1);
    }
}
```

- [ ] **Step 7: Chạy persistence test (Postgres dev phải đang chạy)**

Run: `cd backend && ./mvnw -q -pl residence-service -am test -Dtest='EmergencyTest,EmergencyPersistenceTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: PASS, 10 tests. Nếu lỗi `Schema-validation` → sửa entity cho khớp migration, không sửa migration đã chạy ở nơi khác (V25 chưa có ở đâu khác nên sửa migration cũng được trong task này).

- [ ] **Step 8: Commit**

```bash
/usr/bin/git add backend/residence-service/src/main/resources/db/migration/V27__khan_cap.sql backend/residence-service/src/main/java/vn/edu/srp/residence/Emergency*.java backend/residence-service/src/test/java/vn/edu/srp/residence/EmergencyTest.java backend/residence-service/src/test/java/vn/edu/srp/residence/EmergencyPersistenceTest.java
/usr/bin/git commit -m "feat:[BE][Residence] Bang khan cap va luat chuyen trang thai

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 2: Outbox event + topic

**Files:**
- Modify: `backend/common-lib/src/main/java/vn/edu/srp/common/event/Topics.java`
- Modify: `infra/kafka/create-topics.sh:31-32`
- Create: `backend/residence-service/src/main/java/vn/edu/srp/residence/EmergencyEvent.java`
- Test: `backend/residence-service/src/test/java/vn/edu/srp/residence/EmergencyEventTest.java`

**Interfaces:**
- Consumes: `Emergency` (Task 1).
- Produces: `Topics.EMERGENCY_EVENTS = "emergency.events"`; `EmergencyEvent.raised(Emergency)`, `.acknowledged(Emergency)`, `.resolved(Emergency)`, `.cancelled(Emergency)` — `eventType` lần lượt `emergency.raised|acknowledged|resolved|cancelled`, `aggregateId` = id ca.

- [ ] **Step 1: Test (đỏ)**

```java
package vn.edu.srp.residence;

import org.junit.jupiter.api.Test;
import vn.edu.srp.common.event.Topics;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class EmergencyEventTest {

    @Test
    void suKienMangDungTopicLoaiVaTrangThaiSauChuyen() {
        Emergency e = new Emergency(EmergencyType.GAS_LEAK, null, "B2-305", "B2", (short) 3,
                UUID.randomUUID(), "Tran Thi B", null);

        EmergencyEvent raised = EmergencyEvent.raised(e);
        assertThat(raised.topic()).isEqualTo(Topics.EMERGENCY_EVENTS);
        assertThat(raised.aggregateId()).isEqualTo(e.getId().toString());
        assertThat(raised.eventType()).isEqualTo("emergency.raised");

        e.acknowledge(UUID.randomUUID());
        assertThat(EmergencyEvent.acknowledged(e).eventType()).isEqualTo("emergency.acknowledged");
        assertThat(EmergencyEvent.acknowledged(e).data()).hasFieldOrPropertyWithValue("status", "ACKNOWLEDGED");
        assertThat(EmergencyEvent.resolved(e).eventType()).isEqualTo("emergency.resolved");
        assertThat(EmergencyEvent.cancelled(e).eventType()).isEqualTo("emergency.cancelled");
    }
}
```

- [ ] **Step 2: Chạy, thấy đỏ**

Run: `cd backend && ./mvnw -q -pl residence-service -am test -Dtest=EmergencyEventTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: FAIL biên dịch — `EMERGENCY_EVENTS` / `EmergencyEvent` không tồn tại.

- [ ] **Step 3: Cài đặt**

`Topics.java` — thêm sau `IDENTITY_EVENTS`:

```java
    public static final String EMERGENCY_EVENTS = "emergency.events";
```

`infra/kafka/create-topics.sh` — sửa hai dòng 31–32:

```sh
# Muc 5.3 — 10 topic (emergency.events: spec 2026-10-05 khan cap)
TOPICS="resident.events vehicle.events visitor.events apartment.events ai.recognition access.events security.alerts billing.events identity.events emergency.events"
```

`EmergencyEvent.java`:

```java
package vn.edu.srp.residence;

import vn.edu.srp.common.event.DomainEvent;
import vn.edu.srp.common.event.Topics;

import java.time.Instant;

/**
 * Su kien chuyen trang thai ca khan cap, day len {@code emergency.events}.
 *
 * <p>Chua co consumer: day la cho noi san cho WebSocket/access-service sau nay (spec muc 4.6),
 * de luc do khong phai sua lai nghiep vu ghi.
 */
public record EmergencyEvent(String aggregateId, String eventType, Object data) implements DomainEvent {

    public static EmergencyEvent raised(Emergency e) { return of(e, "emergency.raised"); }
    public static EmergencyEvent acknowledged(Emergency e) { return of(e, "emergency.acknowledged"); }
    public static EmergencyEvent resolved(Emergency e) { return of(e, "emergency.resolved"); }
    public static EmergencyEvent cancelled(Emergency e) { return of(e, "emergency.cancelled"); }

    private static EmergencyEvent of(Emergency e, String eventType) {
        return new EmergencyEvent(e.getId().toString(), eventType, new Summary(e.getType().name(),
                e.getApartmentCode(), e.getBlock(), e.getFloor(), e.getStatus().name(), e.getCreatedAt()));
    }

    // `status` la trang thai SAU khi chuyen, cung y voi VisitorEvent.Summary.
    record Summary(String type, String apartmentCode, String block, Short floor, String status,
                   Instant createdAt) {}

    @Override
    public String topic() {
        return Topics.EMERGENCY_EVENTS;
    }
}
```

- [ ] **Step 4: Chạy, thấy xanh**

Run: `cd backend && ./mvnw -q -pl residence-service -am test -Dtest=EmergencyEventTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
/usr/bin/git add backend/common-lib/src/main/java/vn/edu/srp/common/event/Topics.java infra/kafka/create-topics.sh backend/residence-service/src/main/java/vn/edu/srp/residence/EmergencyEvent.java backend/residence-service/src/test/java/vn/edu/srp/residence/EmergencyEventTest.java
/usr/bin/git commit -m "feat:[BE][Residence] Su kien khan cap len topic emergency.events

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 3: DTO + EmergencyService

**Files:**
- Create: `backend/residence-service/src/main/java/vn/edu/srp/residence/dto/CreateEmergencyRequest.java`
- Create: `backend/residence-service/src/main/java/vn/edu/srp/residence/dto/ResolveEmergencyRequest.java`
- Create: `backend/residence-service/src/main/java/vn/edu/srp/residence/dto/EmergencyResponse.java`
- Create: `backend/residence-service/src/main/java/vn/edu/srp/residence/EmergencyService.java`
- Test: `backend/residence-service/src/test/java/vn/edu/srp/residence/EmergencyServiceTest.java`

**Interfaces:**
- Consumes: Task 1 (`Emergency`, `EmergencyRepository`, enums), Task 2 (`EmergencyEvent`), có sẵn `ResidentRepository.findByUserId`, `ApartmentRepository.findByCode`, `OutboxRecorder.record(DomainEvent)`, `Paging.read`, `PageResponse.from`.
- Produces:
  - `record CreateEmergencyRequest(@NotNull EmergencyType type, @Size(max = 500) String note)`
  - `record ResolveEmergencyRequest(@Size(max = 1000) String note)`
  - `record EmergencyResponse(UUID id, EmergencyType type, String note, String apartmentCode, String block, Short floor, String reporterName, String reporterPhone, EmergencyStatus status, Instant createdAt, Instant acknowledgedAt, Instant resolvedAt, Instant cancelledAt, String resolutionNote, Long responseSeconds, Long handleSeconds)` + `static EmergencyResponse from(Emergency)`
  - `EmergencyService`:
    - `EmergencyResponse raise(UUID userId, CreateEmergencyRequest req)`
    - `Optional<EmergencyResponse> current(UUID userId)`
    - `EmergencyResponse cancel(UUID id, UUID userId)`
    - `List<EmergencyResponse> active()`
    - `PageResponse<EmergencyResponse> history(EmergencyStatus status, Integer page, Integer size)`
    - `EmergencyResponse acknowledge(UUID id, UUID guardId)`
    - `EmergencyResponse resolve(UUID id, UUID guardId, String note)`

- [ ] **Step 1: DTO**

`dto/CreateEmergencyRequest.java`:

```java
package vn.edu.srp.residence.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import vn.edu.srp.residence.EmergencyType;

/** Chi loai + ghi chu: can ho/vi tri server tu tra tu ho so cu dan (spec muc 4.1). */
public record CreateEmergencyRequest(@NotNull EmergencyType type, @Size(max = 500) String note) {}
```

`dto/ResolveEmergencyRequest.java`:

```java
package vn.edu.srp.residence.dto;

import jakarta.validation.constraints.Size;

public record ResolveEmergencyRequest(@Size(max = 1000) String note) {}
```

`dto/EmergencyResponse.java`:

```java
package vn.edu.srp.residence.dto;

import vn.edu.srp.residence.Emergency;
import vn.edu.srp.residence.EmergencyStatus;
import vn.edu.srp.residence.EmergencyType;

import java.time.Instant;
import java.util.UUID;

public record EmergencyResponse(UUID id, EmergencyType type, String note, String apartmentCode,
                                String block, Short floor, String reporterName, String reporterPhone,
                                EmergencyStatus status, Instant createdAt, Instant acknowledgedAt,
                                Instant resolvedAt, Instant cancelledAt, String resolutionNote,
                                Long responseSeconds, Long handleSeconds) {

    public static EmergencyResponse from(Emergency e) {
        return new EmergencyResponse(e.getId(), e.getType(), e.getNote(), e.getApartmentCode(),
                e.getBlock(), e.getFloor(), e.getReporterName(), e.getReporterPhone(), e.getStatus(),
                e.getCreatedAt(), e.getAcknowledgedAt(), e.getResolvedAt(), e.getCancelledAt(),
                e.getResolutionNote(), e.responseSeconds(), e.handleSeconds());
    }
}
```

- [ ] **Step 2: Test service (đỏ)**

`EmergencyServiceTest.java`:

```java
package vn.edu.srp.residence;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.residence.dto.CreateEmergencyRequest;
import vn.edu.srp.residence.dto.EmergencyResponse;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Trong tam: can ho PHAI lay tu ho so server (khong tin client), mot nguoi mot ca dang mo,
 * va chi dung nguoi/dung trang thai moi chuyen duoc ca.
 */
@ExtendWith(MockitoExtension.class)
class EmergencyServiceTest {

    @Mock EmergencyRepository emergencies;
    @Mock ResidentRepository residents;
    @Mock ApartmentRepository apartments;
    @Mock OutboxRecorder outbox;
    @InjectMocks EmergencyService service;

    private final UUID userId = UUID.randomUUID();
    private final Resident residentA1101 = new Resident(
            "Nguyen Van A", "A1", "A1-101", "0901111111", null,
            "001234567890", "MALE", "ACTIVE", LocalDate.of(2022, 3, 15), null);
    private final Apartment apartmentA1101 = new Apartment("A1-101", "A1", (short) 1,
            new BigDecimal("70"), (short) 2, (short) 2, "OCCUPIED", 0L, null);

    private Emergency caCua(UUID reporter) {
        return new Emergency(EmergencyType.FIRE, null, "A1-101", "A1", (short) 1,
                reporter, "Nguyen Van A", "0901111111");
    }

    @Test
    void baoKhanCapLayCanHoTangTenSdtTuHoSo() {
        when(residents.findByUserId(userId)).thenReturn(Optional.of(residentA1101));
        when(apartments.findByCode("A1-101")).thenReturn(Optional.of(apartmentA1101));
        when(emergencies.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        EmergencyResponse r = service.raise(userId, new CreateEmergencyRequest(EmergencyType.FIRE, " bep "));

        assertThat(r.apartmentCode()).isEqualTo("A1-101");
        assertThat(r.block()).isEqualTo("A1");
        assertThat(r.floor()).isEqualTo((short) 1);
        assertThat(r.reporterName()).isEqualTo("Nguyen Van A");
        assertThat(r.reporterPhone()).isEqualTo("0901111111");
        assertThat(r.note()).isEqualTo("bep");
        assertThat(r.status()).isEqualTo(EmergencyStatus.NEW);
        verify(outbox).record(argThat(ev -> ev.eventType().equals("emergency.raised")));
    }

    @Test
    void khongCoHoSoCuDan_400() {
        when(residents.findByUserId(userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.raise(userId, new CreateEmergencyRequest(EmergencyType.FIRE, null)))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void hoSoKhongConHieuLuc_403() {
        Resident daChuyenDi = new Resident("Nguyen Van A", "A1", "A1-101", "0901111111", null,
                "001234567890", "MALE", "MOVED_OUT", LocalDate.of(2022, 3, 15), null);
        when(residents.findByUserId(userId)).thenReturn(Optional.of(daChuyenDi));

        assertThatThrownBy(() -> service.raise(userId, new CreateEmergencyRequest(EmergencyType.FIRE, null)))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void daCoCaDangMo_409KhongGhiGi() {
        when(residents.findByUserId(userId)).thenReturn(Optional.of(residentA1101));
        when(emergencies.existsByReporterUserIdAndStatusIn(userId, EmergencyStatus.OPEN)).thenReturn(true);

        assertThatThrownBy(() -> service.raise(userId, new CreateEmergencyRequest(EmergencyType.FIRE, null)))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT));
        verify(emergencies, never()).saveAndFlush(any());
        verify(outbox, never()).record(any());
    }

    @Test
    void huyCaCuaNguoiKhac_404() {
        Emergency e = caCua(UUID.randomUUID());
        when(emergencies.findByIdForUpdate(e.getId())).thenReturn(Optional.of(e));

        assertThatThrownBy(() -> service.cancel(e.getId(), userId))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        assertThat(e.getStatus()).isEqualTo(EmergencyStatus.NEW);
    }

    @Test
    void huyCaCuaMinhGhiSuKien() {
        Emergency e = caCua(userId);
        when(emergencies.findByIdForUpdate(e.getId())).thenReturn(Optional.of(e));

        EmergencyResponse r = service.cancel(e.getId(), userId);

        assertThat(r.status()).isEqualTo(EmergencyStatus.CANCELLED);
        verify(outbox).record(argThat(ev -> ev.eventType().equals("emergency.cancelled")));
    }

    @Test
    void tiepNhanRoiDongCa() {
        Emergency e = caCua(userId);
        UUID guard = UUID.randomUUID();
        when(emergencies.findByIdForUpdate(e.getId())).thenReturn(Optional.of(e));

        assertThat(service.acknowledge(e.getId(), guard).status()).isEqualTo(EmergencyStatus.ACKNOWLEDGED);
        EmergencyResponse r = service.resolve(e.getId(), guard, "xong");

        assertThat(r.status()).isEqualTo(EmergencyStatus.RESOLVED);
        assertThat(r.responseSeconds()).isNotNull();
        assertThat(r.handleSeconds()).isNotNull();
        ArgumentCaptor<EmergencyEvent> ev = ArgumentCaptor.forClass(EmergencyEvent.class);
        verify(outbox, org.mockito.Mockito.times(2)).record(ev.capture());
        assertThat(ev.getAllValues()).extracting(EmergencyEvent::eventType)
                .containsExactly("emergency.acknowledged", "emergency.resolved");
    }

    @Test
    void tiepNhanCaKhongTonTai_404() {
        UUID id = UUID.randomUUID();
        when(emergencies.findByIdForUpdate(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.acknowledge(id, UUID.randomUUID()))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void danhSachDangMo_NewTruocRoiCaChoLauNhatTruoc() throws Exception {
        Emergency cuNhat = caCua(UUID.randomUUID());
        Thread.sleep(5);
        Emergency daTiepNhan = caCua(UUID.randomUUID());
        daTiepNhan.acknowledge(UUID.randomUUID());
        Thread.sleep(5);
        Emergency moiNhat = caCua(UUID.randomUUID());
        when(emergencies.findAllByStatusIn(EmergencyStatus.OPEN))
                .thenReturn(List.of(moiNhat, daTiepNhan, cuNhat));

        List<EmergencyResponse> r = service.active();

        assertThat(r).extracting(EmergencyResponse::id)
                .containsExactly(cuNhat.getId(), moiNhat.getId(), daTiepNhan.getId());
    }

    @Test
    void caHienTaiCuaCuDan_caDaDongLauHon30PhutThiKhongTra() {
        Emergency e = caCua(userId);
        e.cancel();
        when(emergencies.findFirstByReporterUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.of(e));

        assertThat(service.current(userId)).isPresent(); // vua huy xong -> van hien

        assertThat(EmergencyService.stillVisible(e, e.getCancelledAt().plusSeconds(31 * 60))).isFalse();
    }
}
```

- [ ] **Step 3: Chạy, thấy đỏ**

Run: `cd backend && ./mvnw -q -pl residence-service -am test -Dtest=EmergencyServiceTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: FAIL biên dịch — `EmergencyService` không tồn tại.

- [ ] **Step 4: Cài đặt service**

`EmergencyService.java`:

```java
package vn.edu.srp.residence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.common.web.PageResponse;
import vn.edu.srp.common.web.Paging;
import vn.edu.srp.residence.dto.CreateEmergencyRequest;
import vn.edu.srp.residence.dto.EmergencyResponse;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Nghiep vu ca khan cap (spec 2026-10-05 muc 4).
 *
 * <p>Phan quyen theo VAI TRO nam o gateway (chi SECURITY goi duoc tiep nhan/dong ca). O day
 * chi kiem phan quyen theo BAN GHI: cu dan chi huy duoc ca cua chinh minh.
 */
@Service
public class EmergencyService {

    /** Ca da dong/huy van hien tren the trang thai cua cu dan them chung nay (spec muc 5). */
    static final Duration HIEN_SAU_KHI_DONG = Duration.ofMinutes(30);

    // NEW truoc ACKNOWLEDGED, trong cung nhom thi ca cho lau nhat truoc: bao ve xu ly tu tren xuong.
    private static final Comparator<Emergency> UU_TIEN = Comparator
            .comparing((Emergency e) -> e.getStatus() == EmergencyStatus.NEW ? 0 : 1)
            .thenComparing(Emergency::getCreatedAt);

    private final EmergencyRepository emergencies;
    private final ResidentRepository residents;
    private final ApartmentRepository apartments;
    private final OutboxRecorder outbox;

    EmergencyService(EmergencyRepository emergencies, ResidentRepository residents,
                     ApartmentRepository apartments, OutboxRecorder outbox) {
        this.emergencies = emergencies;
        this.residents = residents;
        this.apartments = apartments;
        this.outbox = outbox;
    }

    @Transactional
    public EmergencyResponse raise(UUID userId, CreateEmergencyRequest req) {
        // Can ho tra tu ho so theo X-User-Id, KHONG tu than request: bao ve se chay toi dung
        // cho nay, client gui sai la dieu nguoi toi sai noi.
        Resident resident = residents.findByUserId(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST,
                        "tai khoan chua gan voi ho so cu dan"));
        if (!"ACTIVE".equals(resident.getStatus())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ho so cu dan khong con hieu luc");
        }
        if (emergencies.existsByReporterUserIdAndStatusIn(userId, EmergencyStatus.OPEN)) {
            throw new ApiException(HttpStatus.CONFLICT, "ban dang co mot ca khan cap chua xu ly xong");
        }
        Short floor = apartments.findByCode(resident.getApartmentCode())
                .map(Apartment::getFloor).orElse(null);

        Emergency e = new Emergency(req.type(), req.note(), resident.getApartmentCode(),
                resident.getBlock(), floor, userId, resident.getFullName(), resident.getPhone());
        // saveAndFlush: de partial unique index no NGAY trong transaction nay neu hai request
        // song song cung lot qua kiem tra o tren -> ApiExceptionHandler doi thanh 409.
        emergencies.saveAndFlush(e);
        outbox.record(EmergencyEvent.raised(e));
        return EmergencyResponse.from(e);
    }

    @Transactional(readOnly = true)
    public Optional<EmergencyResponse> current(UUID userId) {
        return emergencies.findFirstByReporterUserIdOrderByCreatedAtDesc(userId)
                .filter(e -> stillVisible(e, Instant.now()))
                .map(EmergencyResponse::from);
    }

    static boolean stillVisible(Emergency e, Instant now) {
        if (EmergencyStatus.OPEN.contains(e.getStatus())) {
            return true;
        }
        Instant closedAt = e.getStatus() == EmergencyStatus.RESOLVED ? e.getResolvedAt() : e.getCancelledAt();
        return closedAt != null && closedAt.plus(HIEN_SAU_KHI_DONG).isAfter(now);
    }

    @Transactional
    public EmergencyResponse cancel(UUID id, UUID userId) {
        Emergency e = lockOrNotFound(id);
        // Ca cua nguoi khac tra 404 chu khong 403: khong cho do id ca cua can khac.
        if (!e.getReporterUserId().equals(userId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "khong tim thay ca khan cap");
        }
        e.cancel();
        outbox.record(EmergencyEvent.cancelled(e));
        return EmergencyResponse.from(e);
    }

    @Transactional(readOnly = true)
    public List<EmergencyResponse> active() {
        return emergencies.findAllByStatusIn(EmergencyStatus.OPEN).stream()
                .sorted(UU_TIEN)
                .map(EmergencyResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<EmergencyResponse> history(EmergencyStatus status, Integer page, Integer size) {
        var pageable = Paging.read(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Emergency> result = status == null
                ? emergencies.findAllBy(pageable)
                : emergencies.findAllByStatus(status, pageable);
        return PageResponse.from(result, EmergencyResponse::from);
    }

    @Transactional
    public EmergencyResponse acknowledge(UUID id, UUID guardId) {
        Emergency e = lockOrNotFound(id);
        e.acknowledge(guardId);
        outbox.record(EmergencyEvent.acknowledged(e));
        return EmergencyResponse.from(e);
    }

    @Transactional
    public EmergencyResponse resolve(UUID id, UUID guardId, String note) {
        Emergency e = lockOrNotFound(id);
        e.resolve(guardId, note);
        outbox.record(EmergencyEvent.resolved(e));
        return EmergencyResponse.from(e);
    }

    private Emergency lockOrNotFound(UUID id) {
        return emergencies.findByIdForUpdate(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay ca khan cap"));
    }
}
```

- [ ] **Step 5: Chạy, thấy xanh**

Run: `cd backend && ./mvnw -q -pl residence-service -am test -Dtest=EmergencyServiceTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: PASS, 10 tests. (Nếu Mockito báo `UnnecessaryStubbingException` ở test 409 do `apartments` chưa được gọi — đúng ý, không stub `apartments` ở test đó.)

- [ ] **Step 6: Commit**

```bash
/usr/bin/git add backend/residence-service/src/main/java/vn/edu/srp/residence/EmergencyService.java backend/residence-service/src/main/java/vn/edu/srp/residence/dto/*Emergency*.java backend/residence-service/src/test/java/vn/edu/srp/residence/EmergencyServiceTest.java
/usr/bin/git commit -m "feat:[BE][Residence] Nghiep vu bao, huy, tiep nhan, dong ca khan cap

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 4: EmergencyController

**Files:**
- Create: `backend/residence-service/src/main/java/vn/edu/srp/residence/EmergencyController.java`
- Test: `backend/residence-service/src/test/java/vn/edu/srp/residence/EmergencyControllerTest.java`

**Interfaces:**
- Consumes: `EmergencyService` (Task 3) — đúng chữ ký đã nêu.
- Produces (đường dẫn trong service; gateway thêm tiền tố `/api/v1/residence`):
  - `POST /resident/emergencies` → 201 `EmergencyResponse`
  - `GET /resident/emergencies/active` → 200 `EmergencyResponse` hoặc 204
  - `POST /resident/emergencies/{id}/cancel` → 200
  - `GET /emergencies/active` → 200 `EmergencyResponse[]`
  - `GET /emergencies?status=&page=&size=` → 200 `PageResponse<EmergencyResponse>`
  - `POST /emergencies/{id}/acknowledge` → 200
  - `POST /emergencies/{id}/resolve` body `{note?}` → 200

- [ ] **Step 1: Test (đỏ)**

```java
package vn.edu.srp.residence;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import vn.edu.srp.residence.dto.EmergencyResponse;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(EmergencyController.class)
@ContextConfiguration(classes = { EmergencyController.class, ApiExceptionHandler.class })
class EmergencyControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean EmergencyService service;

    private final UUID userId = UUID.randomUUID();

    private static EmergencyResponse response(EmergencyStatus status) {
        return new EmergencyResponse(UUID.randomUUID(), EmergencyType.FIRE, null, "A1-101", "A1",
                (short) 1, "Nguyen Van A", "0901111111", status, Instant.parse("2026-10-05T01:00:00Z"),
                null, null, null, null, null, null);
    }

    @Test
    void cuDanBaoKhanCap_201() throws Exception {
        when(service.raise(eq(userId), any())).thenReturn(response(EmergencyStatus.NEW));

        mockMvc.perform(post("/resident/emergencies").header("X-User-Id", userId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"FIRE\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.apartmentCode").value("A1-101"))
                .andExpect(jsonPath("$.status").value("NEW"));
    }

    @Test
    void thieuLoai_400KhongGoiService() throws Exception {
        mockMvc.perform(post("/resident/emergencies").header("X-User-Id", userId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"x\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void loaiKhongHopLe_400() throws Exception {
        mockMvc.perform(post("/resident/emergencies").header("X-User-Id", userId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"EARTHQUAKE\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void daCoCaDangMo_409() throws Exception {
        when(service.raise(eq(userId), any()))
                .thenThrow(new ApiException(HttpStatus.CONFLICT, "ban dang co mot ca khan cap chua xu ly xong"));

        mockMvc.perform(post("/resident/emergencies").header("X-User-Id", userId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"MEDICAL\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void caHienTai_khongCo_204() throws Exception {
        when(service.current(userId)).thenReturn(Optional.empty());

        mockMvc.perform(get("/resident/emergencies/active").header("X-User-Id", userId))
                .andExpect(status().isNoContent());
    }

    @Test
    void danhSachDangMoChoBaoVe() throws Exception {
        when(service.active()).thenReturn(List.of(response(EmergencyStatus.NEW)));

        mockMvc.perform(get("/emergencies/active"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].type").value("FIRE"))
                .andExpect(jsonPath("$[0].floor").value(1));
    }

    @Test
    void baoVeTiepNhanTruyenDungNguoi() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.acknowledge(id, userId)).thenReturn(response(EmergencyStatus.ACKNOWLEDGED));

        mockMvc.perform(post("/emergencies/" + id + "/acknowledge").header("X-User-Id", userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACKNOWLEDGED"));
        verify(service).acknowledge(id, userId);
    }

    @Test
    void dongCaKhongCanThan() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.resolve(id, userId, null)).thenReturn(response(EmergencyStatus.RESOLVED));

        mockMvc.perform(post("/emergencies/" + id + "/resolve").header("X-User-Id", userId))
                .andExpect(status().isOk());
        verify(service).resolve(id, userId, null);
    }
}
```

- [ ] **Step 2: Chạy, thấy đỏ**

Run: `cd backend && ./mvnw -q -pl residence-service -am test -Dtest=EmergencyControllerTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: FAIL biên dịch — `EmergencyController` không tồn tại.

- [ ] **Step 3: Cài đặt controller**

```java
package vn.edu.srp.residence;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.common.web.PageResponse;
import vn.edu.srp.residence.dto.CreateEmergencyRequest;
import vn.edu.srp.residence.dto.EmergencyResponse;
import vn.edu.srp.residence.dto.ResolveEmergencyRequest;

import java.util.List;
import java.util.UUID;

/**
 * Ca khan cap (spec 2026-10-05 muc 5). Hai nhom duong dan, phan quyen o gateway:
 * {@code /resident/emergencies/**} cho cu dan, {@code /emergencies/**} cho bao ve (ghi) va
 * bao ve + quan ly (doc).
 */
@RestController
public class EmergencyController {

    private final EmergencyService service;

    EmergencyController(EmergencyService service) {
        this.service = service;
    }

    @PostMapping("/resident/emergencies")
    @ResponseStatus(HttpStatus.CREATED)
    EmergencyResponse raise(@RequestHeader("X-User-Id") UUID userId,
                            @Valid @RequestBody CreateEmergencyRequest req) {
        return service.raise(userId, req);
    }

    @GetMapping("/resident/emergencies/active")
    ResponseEntity<EmergencyResponse> current(@RequestHeader("X-User-Id") UUID userId) {
        return service.current(userId).map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/resident/emergencies/{id}/cancel")
    EmergencyResponse cancel(@PathVariable UUID id, @RequestHeader("X-User-Id") UUID userId) {
        return service.cancel(id, userId);
    }

    @GetMapping("/emergencies/active")
    List<EmergencyResponse> active() {
        return service.active();
    }

    @GetMapping("/emergencies")
    PageResponse<EmergencyResponse> history(@RequestParam(required = false) EmergencyStatus status,
                                            @RequestParam(required = false) Integer page,
                                            @RequestParam(required = false) Integer size) {
        return service.history(status, page, size);
    }

    @PostMapping("/emergencies/{id}/acknowledge")
    EmergencyResponse acknowledge(@PathVariable UUID id, @RequestHeader("X-User-Id") UUID userId) {
        return service.acknowledge(id, userId);
    }

    @PostMapping("/emergencies/{id}/resolve")
    EmergencyResponse resolve(@PathVariable UUID id, @RequestHeader("X-User-Id") UUID userId,
                              @Valid @RequestBody(required = false) ResolveEmergencyRequest req) {
        return service.resolve(id, userId, req == null ? null : req.note());
    }
}
```

- [ ] **Step 4: Chạy, thấy xanh**

Run: `cd backend && ./mvnw -q -pl residence-service -am test -Dtest=EmergencyControllerTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: PASS, 8 tests. Nếu `loaiKhongHopLe_400` ra 500 vì `ApiExceptionHandler` bắt chung `Exception` — kiểm tra file; hiện handler chỉ bắt 4 loại cụ thể nên `HttpMessageNotReadableException` rơi về resolver mặc định của Spring (400).

- [ ] **Step 5: Chạy toàn bộ test residence để chắc không vỡ gì**

Run: `cd backend && ./mvnw -q -pl residence-service -am test`
Expected: BUILD SUCCESS.

- [ ] **Step 6: Commit**

```bash
/usr/bin/git add backend/residence-service/src/main/java/vn/edu/srp/residence/EmergencyController.java backend/residence-service/src/test/java/vn/edu/srp/residence/EmergencyControllerTest.java
/usr/bin/git commit -m "feat:[BE][Residence] API khan cap cho cu dan, bao ve, quan ly

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 5: Luật gateway

**Files:**
- Modify: `backend/api-gateway/src/main/java/vn/edu/srp/gateway/config/SecurityConfig.java` (chèn ngay SAU khối luật `/api/v1/residence/visitors` và TRƯỚC `/api/v1/residence/resident/internal/**`)
- Test: `backend/api-gateway/src/test/java/vn/edu/srp/gateway/GatewayErrorTest.java`

**Interfaces:**
- Consumes: đường dẫn ở Task 4.
- Produces: luật RBAC (xem Global Constraints).

- [ ] **Step 1: Test (đỏ)**

Trong `GatewayErrorTest.FakeDecoderConfig.reactiveJwtDecoder()` thêm một nhánh `case` (trước `default`):

```java
                case "hop-le-quanly" -> Mono.just(jwt("quanly", List.of("MANAGER")));
```

Thêm các test vào cuối lớp (trước dấu `}` đóng lớp):

```java
    @Test
    @DisplayName("cu dan doc danh sach khan cap cua bao ve -> 403")
    void residentReadsEmergencyBoard() {
        client.get().uri("/api/v1/residence/emergencies/active")
                .header("Authorization", "Bearer hop-le-cudan")
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    @DisplayName("quan ly tiep nhan ca khan cap -> 403 (chi bao ve thao tac)")
    void managerAcknowledgesEmergency() {
        client.post().uri("/api/v1/residence/emergencies/" + java.util.UUID.randomUUID() + "/acknowledge")
                .header("Authorization", "Bearer hop-le-quanly")
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    @DisplayName("bao ve va quan ly doc danh sach khan cap -> qua tang phan quyen")
    void guardAndManagerReadEmergencyBoard() {
        for (String token : List.of("hop-le-baove", "hop-le-quanly")) {
            client.get().uri("/api/v1/residence/emergencies/active")
                    .header("Authorization", "Bearer " + token)
                    .exchange()
                    .expectStatus().value(status -> org.assertj.core.api.Assertions
                            .assertThat(status).isNotIn(401, 403));
        }
    }

    @Test
    @DisplayName("bao ve tiep nhan ca khan cap -> qua tang phan quyen")
    void guardAcknowledgesEmergency() {
        client.post().uri("/api/v1/residence/emergencies/" + java.util.UUID.randomUUID() + "/acknowledge")
                .header("Authorization", "Bearer hop-le-baove")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions
                        .assertThat(status).isNotIn(401, 403));
    }

    @Test
    @DisplayName("cu dan bao khan cap -> qua tang phan quyen")
    void residentRaisesEmergency() {
        client.post().uri("/api/v1/residence/resident/emergencies")
                .header("Authorization", "Bearer hop-le-cudan")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions
                        .assertThat(status).isNotIn(401, 403));
    }
```

(`List` đã được import trong file vì `FakeDecoderConfig` dùng; kiểm tra lại bằng `grep -n "import java.util.List" backend/api-gateway/src/test/java/vn/edu/srp/gateway/GatewayErrorTest.java`.)

- [ ] **Step 2: Chạy, thấy đỏ**

Run: `cd backend && ./mvnw -q -pl api-gateway -am test -Dtest=GatewayErrorTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: FAIL — `guardAndManagerReadEmergencyBoard` (bảo vệ bị 403 vì rơi vào luật `GET /residence/**` không có SECURITY) và `guardAcknowledgesEmergency` (403). `residentReadsEmergencyBoard` cũng FAIL (luật GET tổng quát đang cho RESIDENT đọc).

- [ ] **Step 3: Cài đặt luật**

Trong `SecurityConfig.java`, ngay sau dòng `.hasAnyRole(...)` của khối `/api/v1/residence/visitors` và trước `.pathMatchers("/api/v1/residence/resident/internal/**").denyAll()`, chèn:

```java
                        // Khan cap (spec 2026-10-05 muc 5): bao ve + quan ly DOC bang ca dang mo/lich su,
                        // chi BAO VE tiep nhan va dong ca. Cu dan bao/huy qua /residence/resident/emergencies
                        // (luat /residence/resident/** ben duoi). Phai dat TRUOC luat GET /residence/**
                        // tong quat — luat do cho RESIDENT doc va khong co SECURITY.
                        .pathMatchers(HttpMethod.GET, "/api/v1/residence/emergencies",
                                      "/api/v1/residence/emergencies/**")
                                .hasAnyRole("ADMIN", "MANAGER", "SECURITY")
                        .pathMatchers("/api/v1/residence/emergencies",
                                      "/api/v1/residence/emergencies/**")
                                .hasRole("SECURITY")
```

- [ ] **Step 4: Chạy, thấy xanh**

Run: `cd backend && ./mvnw -q -pl api-gateway -am test`
Expected: BUILD SUCCESS (mọi test gateway cũ vẫn xanh).

- [ ] **Step 5: Commit**

```bash
/usr/bin/git add backend/api-gateway/src/main/java/vn/edu/srp/gateway/config/SecurityConfig.java backend/api-gateway/src/test/java/vn/edu/srp/gateway/GatewayErrorTest.java
/usr/bin/git commit -m "feat:[BE][Gateway] Phan quyen khan cap: bao ve xu ly, quan ly chi doc

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 6: Kiểm chứng e2e qua gateway

**Files:** không sửa code (trừ khi phát hiện lỗi — khi đó sửa ở task tương ứng và commit `fix:`).

- [ ] **Step 1: Dựng hệ thống** bằng skill `run-smart-apartment-platform` (Postgres, Kafka, Redis, các service, gateway). Kafka đang chạy từ trước chưa có topic mới → chạy lại kafka-init:

Run: `docker compose -f infra/docker-compose.infra.yml up kafka-init`
Expected: dòng `[kafka-init] OK: emergency.events`.

- [ ] **Step 2: Lấy token** cư dân, bảo vệ, quản lý theo tài khoản seed mà skill run ghi (đăng nhập `POST /api/v1/identity/auth/login`), lưu vào `$RES`, `$SEC`, `$MAN`.

- [ ] **Step 3: Chạy kịch bản**

```bash
G=http://localhost:8080/api/v1
# cu dan bao chay
ID=$(curl -s -X POST $G/residence/resident/emergencies -H "Authorization: Bearer $RES" -H 'Content-Type: application/json' -d '{"type":"FIRE","note":"bep"}' | jq -r .id)
# bam lan hai -> 409
curl -s -o /dev/null -w '%{http_code}\n' -X POST $G/residence/resident/emergencies -H "Authorization: Bearer $RES" -H 'Content-Type: application/json' -d '{"type":"MEDICAL"}'
# bao ve thay ca
curl -s $G/residence/emergencies/active -H "Authorization: Bearer $SEC" | jq '.[] | {id,type,apartmentCode,floor,status}'
# quan ly thay nhung khong tiep nhan duoc
curl -s -o /dev/null -w '%{http_code}\n' -X POST $G/residence/emergencies/$ID/acknowledge -H "Authorization: Bearer $MAN"
# bao ve tiep nhan, dong ca
curl -s -X POST $G/residence/emergencies/$ID/acknowledge -H "Authorization: Bearer $SEC" | jq .status
curl -s -X POST $G/residence/emergencies/$ID/resolve -H "Authorization: Bearer $SEC" -H 'Content-Type: application/json' -d '{"note":"da xu ly"}' | jq '{status,responseSeconds,handleSeconds}'
# cu dan thay ket qua
curl -s $G/residence/resident/emergencies/active -H "Authorization: Bearer $RES" | jq .status
# lich su
curl -s "$G/residence/emergencies?size=5" -H "Authorization: Bearer $MAN" | jq '.items[0] | {status,handleSeconds}'
```

Expected lần lượt: một UUID; `409`; ca vừa tạo với `apartmentCode` đúng của tài khoản cư dân, `status: "NEW"`; `403`; `"ACKNOWLEDGED"`; `"RESOLVED"` kèm hai số ≥ 0; `"RESOLVED"`; ca vừa đóng ở đầu lịch sử.

- [ ] **Step 4: Kiểm outbox đã đẩy lên Kafka**

Run: `docker exec $(docker ps -qf name=kafka | head -1) /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka:9092 --topic emergency.events --from-beginning --timeout-ms 5000 | tail -4`
Expected: 3 message `emergency.raised`, `emergency.acknowledged`, `emergency.resolved` của ca vừa chạy.
