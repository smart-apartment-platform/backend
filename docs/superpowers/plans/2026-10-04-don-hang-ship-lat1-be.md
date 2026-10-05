# Đơn hàng ship — Lát 1 (Backend) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** residence-service có API đơn hàng ship: bảo vệ tìm cư dân, ghi nhận N kiện; cư dân xem và xác nhận lấy; bảo vệ giao hoặc hủy; cư dân nhận thông báo.

**Architecture:** Bảng mới `parcel` trong schema `residence`, entity `Parcel`, `ParcelRepository` có các lệnh chuyển trạng thái nguyên tử (`UPDATE … WHERE status …`), `ParcelService` kiểm quyền theo `X-Roles`/`X-User-Id`, `ParcelController` ở `/parcels`. Gateway mở `/api/v1/residence/parcels/**` cho ADMIN, MANAGER, SECURITY, RESIDENT. Thông báo ghi vào `resident_notification` sẵn có.

**Tech Stack:** Java 21, Spring Boot 3, Spring Data JPA (Hibernate 6), Flyway, PostgreSQL, Spring Cloud Gateway (WebFlux), JUnit 5, Mockito, AssertJ.

**Spec:** `docs/superpowers/specs/2026-10-04-don-hang-ship-design.md`

## Global Constraints

- Giá trị `status` lưu DB: `WAITING | REQUESTED | PICKED_UP | CANCELLED` (chính xác, viết hoa).
- Loại thông báo: `PARCEL_ARRIVED`, `PARCEL_PICKED_UP`.
- Thông báo đơn hàng: `audience = 'PERSONAL'`, `user_id = recipient_user_id`, **`apartment_code = NULL`** — `findVisible` hiện khớp PERSONAL theo `apartment_code`, đặt mã căn sẽ lộ đơn cho cả căn.
- `quantity` từ 1 đến 99. `note` tối đa 255 ký tự.
- Tên khóa JSON tiếng Anh: `residentId, recipientUserId, residentName, apartmentCode, quantity, note, status, receivedAt, requestedAt, closedAt, fullName, phone, block`.
- Mã lỗi: role sai → 403; đơn không có hoặc không phải của cư dân gọi → 404; chuyển trạng thái không hợp lệ → 409; cư dân không ACTIVE hoặc không có tài khoản → 422; thiếu `X-User-Id` hoặc `status` lạ → 400.
- Migration mới: residence `V25__don_hang.sql`. Không sửa migration cũ.
- Test chạm DB: `@DataJpaTest` + `@AutoConfigureTestDatabase(replace = Replace.NONE)`, cấu hình trong `@DynamicPropertySource` của chính lớp test. **Không** tạo `src/test/resources/application.yml`.
- DB test mặc định `jdbc:postgresql://localhost:55432/srp`. Bật hạ tầng trước: `docker compose -f docker-compose.infra.yml up -d` (ở gốc repo).
- Lệnh Maven chạy trong thư mục `backend/`.
- Commit theo mẫu `feat:[BE][<Dich vu>] <mo ta khong dau>`, kết thúc bằng dòng `Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>`.
- Làm trên nhánh `feat/don-hang-ship`.

**Chênh với spec (Task 1 sửa lại spec cho khớp):**
- Thêm cột `resident_name` (chụp lúc tạo, giống `apartment_code`) để danh sách và ô tìm không phải join.
- `resident_id` **không** đặt khóa ngoại — đơn là bản ghi lịch sử, cùng lý do với `visitor.nguoi_moi_id`; khóa ngoại sẽ làm xóa cư dân trả 409 "dữ liệu đã tồn tại".
- `GET /parcels?status=` nhận **nhiều giá trị** (`status=WAITING,REQUESTED`) để tab "Chưa nhận" của cư dân gọi một lần.

---

## File Structure

| File | Trách nhiệm |
|---|---|
| Create `backend/residence-service/src/main/resources/db/migration/V25__don_hang.sql` | Bảng `parcel`, CHECK, index |
| Create `backend/residence-service/src/main/java/vn/edu/srp/residence/Parcel.java` | Entity, hằng trạng thái |
| Create `backend/residence-service/src/main/java/vn/edu/srp/residence/ParcelRepository.java` | Danh sách theo người nhận / cho nhân viên, 3 lệnh chuyển trạng thái nguyên tử |
| Modify `backend/residence-service/src/main/java/vn/edu/srp/residence/ResidentRepository.java` | `searchParcelRecipients` |
| Create `backend/residence-service/src/main/java/vn/edu/srp/residence/ParcelService.java` | Nghiệp vụ + phân quyền + thông báo |
| Create `backend/residence-service/src/main/java/vn/edu/srp/residence/ParcelController.java` | REST `/parcels` |
| Create `backend/residence-service/src/main/java/vn/edu/srp/residence/dto/CreateParcelRequest.java` | Body tạo đơn |
| Create `backend/residence-service/src/main/java/vn/edu/srp/residence/dto/ParcelResponse.java` | Đơn trả về |
| Create `backend/residence-service/src/main/java/vn/edu/srp/residence/dto/ParcelRecipientResponse.java` | Kết quả tìm người nhận |
| Modify `backend/api-gateway/src/main/java/vn/edu/srp/gateway/config/SecurityConfig.java` | Luật `/residence/parcels/**` |
| Test `backend/residence-service/src/test/java/vn/edu/srp/residence/ParcelPersistenceTest.java` | CHECK, truy vấn, tìm người nhận trên Postgres thật |
| Test `backend/residence-service/src/test/java/vn/edu/srp/residence/ParcelHandOverConcurrencyTest.java` | Hai bảo vệ cùng giao |
| Test `backend/residence-service/src/test/java/vn/edu/srp/residence/ParcelServiceTest.java` | Phân quyền, chuyển trạng thái, thông báo |
| Test `backend/residence-service/src/test/java/vn/edu/srp/residence/ParcelControllerTest.java` | Header, validation, mã lỗi |
| Modify `backend/api-gateway/src/test/java/vn/edu/srp/gateway/GatewayErrorTest.java` | Role qua được `/parcels` |

---

### Task 1: Bảng `parcel` + entity + kiểm CHECK trên Postgres

**Files:**
- Create: `backend/residence-service/src/main/resources/db/migration/V25__don_hang.sql`
- Create: `backend/residence-service/src/main/java/vn/edu/srp/residence/Parcel.java`
- Create: `backend/residence-service/src/main/java/vn/edu/srp/residence/ParcelRepository.java` (rỗng, chỉ `JpaRepository`)
- Modify: `docs/superpowers/specs/2026-10-04-don-hang-ship-design.md` (mục 3 và mục 4, theo "Chênh với spec")
- Test: `backend/residence-service/src/test/java/vn/edu/srp/residence/ParcelPersistenceTest.java`

**Interfaces:**
- Consumes: `Resident` (`getId()`, `getUserId()`, `getFullName()`, `getApartmentCode()`).
- Produces:
  - `Parcel` với hằng `static final String WAITING, REQUESTED, PICKED_UP, CANCELLED`
  - Constructor `Parcel(Resident recipient, int quantity, String note, UUID receivedBy)`, ném `IllegalArgumentException` nếu `recipient.getUserId() == null`
  - Getter `getId(), getResidentId(), getRecipientUserId(), getResidentName(), getApartmentCode(), getQuantity(), getNote(), getStatus(), getReceivedBy(), getReceivedAt(), getRequestedAt(), getClosedBy(), getClosedAt()`
  - `interface ParcelRepository extends JpaRepository<Parcel, UUID>`

- [ ] **Step 1: Viết test hỏng**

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

import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Rang buoc cua V25__don_hang.sql tren Postgres THAT, va cac truy van cua ParcelRepository /
 * ResidentRepository.searchParcelRecipients. Moi test tu rollback.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class ParcelPersistenceTest {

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

    @Autowired ParcelRepository parcels;
    @Autowired ResidentRepository residents;
    @Autowired JdbcTemplate jdbc;

    /** CCCD ngau nhien: DB dev dung chung, idCard la UNIQUE. */
    private Resident saveResident(String fullName, String apartmentCode, String phone, String status, boolean withAccount) {
        String idCard = String.valueOf(ThreadLocalRandom.current().nextLong(100_000_000_000L, 999_999_999_999L));
        Resident r = new Resident(fullName, apartmentCode.substring(0, 2), apartmentCode, phone, null,
                idCard, "MALE", status, LocalDate.of(2024, 1, 1), null);
        if (withAccount) r.setUserId(UUID.randomUUID());
        return residents.saveAndFlush(r);
    }

    private Parcel saveParcel(Resident r) {
        return parcels.saveAndFlush(new Parcel(r, 2, "Shopee", UUID.randomUUID()));
    }

    @Test
    @DisplayName("don moi o trang thai WAITING, chup ten va ma can cua nguoi nhan")
    void newParcelIsWaiting() {
        Resident r = saveResident("Tran Thi Nhan", "A1-101", "0901000001", "ACTIVE", true);
        Parcel p = saveParcel(r);

        var row = jdbc.queryForMap("SELECT status, resident_name, apartment_code, recipient_user_id "
                + "FROM residence.parcel WHERE id = ?", p.getId());
        assertThat(row.get("status")).isEqualTo("WAITING");
        assertThat(row.get("resident_name")).isEqualTo("Tran Thi Nhan");
        assertThat(row.get("apartment_code")).isEqualTo("A1-101");
        assertThat(row.get("recipient_user_id")).isEqualTo(r.getUserId());
    }

    @Test
    @DisplayName("quantity = 0 -> DB tu choi")
    void zeroQuantityRejected() {
        Parcel p = saveParcel(saveResident("Tran Thi Nhan", "A1-101", "0901000001", "ACTIVE", true));

        assertThatThrownBy(() -> jdbc.update("UPDATE residence.parcel SET quantity = 0 WHERE id = ?", p.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("status la -> DB tu choi")
    void unknownStatusRejected() {
        Parcel p = saveParcel(saveResident("Tran Thi Nhan", "A1-101", "0901000001", "ACTIVE", true));

        assertThatThrownBy(() -> jdbc.update("UPDATE residence.parcel SET status = 'LOST' WHERE id = ?", p.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("PICKED_UP ma thieu closed_by -> DB tu choi")
    void pickedUpWithoutCloserRejected() {
        Parcel p = saveParcel(saveResident("Tran Thi Nhan", "A1-101", "0901000001", "ACTIVE", true));

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE residence.parcel SET status = 'PICKED_UP', closed_at = now() WHERE id = ?", p.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("REQUESTED ma thieu requested_at -> DB tu choi")
    void requestedWithoutTimestampRejected() {
        Parcel p = saveParcel(saveResident("Tran Thi Nhan", "A1-101", "0901000001", "ACTIVE", true));

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE residence.parcel SET status = 'REQUESTED' WHERE id = ?", p.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
```

- [ ] **Step 2: Chạy test, xác nhận hỏng**

Run: `./mvnw -q -pl residence-service -am test -Dtest=ParcelPersistenceTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: FAIL biên dịch — `cannot find symbol: class ParcelRepository` / `class Parcel`.

- [ ] **Step 3: Viết migration**

`backend/residence-service/src/main/resources/db/migration/V25__don_hang.sql`:

```sql
-- Don hang ship bao ve nhan ho (spec 2026-10-04-don-hang-ship-design.md muc 3).
-- Mot dong = mot lan bao ve nhan hang cho MOT cu dan, kem so kien.

CREATE TABLE parcel (
    id                UUID PRIMARY KEY,
    -- Khong dat khoa ngoai toi resident: don la ban ghi lich su, xoa cu dan khong duoc xoa
    -- theo dau vet ai da nhan hang gi (cung ly do visitor.nguoi_moi_id).
    resident_id       UUID         NOT NULL,
    recipient_user_id UUID         NOT NULL,   -- tai khoan nguoi nhan, chup luc tao
    resident_name     VARCHAR(100) NOT NULL,   -- chup luc tao, de liet ke/tim khong phai join
    apartment_code    VARCHAR(20)  NOT NULL,   -- chup luc tao
    quantity          INT          NOT NULL,
    note              VARCHAR(255),
    status            VARCHAR(20)  NOT NULL DEFAULT 'WAITING',
    received_by       UUID         NOT NULL,   -- user id bao ve tao
    received_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    requested_at      TIMESTAMPTZ,             -- luc cu dan bam "Xac nhan lay hang"
    closed_by         UUID,                    -- bao ve giao hoac huy
    closed_at         TIMESTAMPTZ,
    CONSTRAINT parcel_quantity_hop_le CHECK (quantity BETWEEN 1 AND 99),
    CONSTRAINT parcel_status_hop_le
        CHECK (status IN ('WAITING', 'REQUESTED', 'PICKED_UP', 'CANCELLED')),
    CONSTRAINT parcel_requested_phai_co_luc
        CHECK (status <> 'REQUESTED' OR requested_at IS NOT NULL),
    -- Don da dong phai biet ai dong va luc nao.
    CONSTRAINT parcel_dong_phai_co_nguoi
        CHECK (status NOT IN ('PICKED_UP', 'CANCELLED') OR (closed_by IS NOT NULL AND closed_at IS NOT NULL))
);

-- Cu dan xem don cua minh theo trang thai.
CREATE INDEX idx_parcel_recipient_status ON parcel (recipient_user_id, status);
-- Bao ve hoi don REQUESTED moi 5 giay.
CREATE INDEX idx_parcel_status_received ON parcel (status, received_at);
```

- [ ] **Step 4: Viết entity và repository**

`backend/residence-service/src/main/java/vn/edu/srp/residence/Parcel.java`:

```java
package vn.edu.srp.residence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Mot lan bao ve nhan hang ship cho mot cu dan (bang `residence.parcel` — xem V25__don_hang.sql). */
@Entity
@Table(name = "parcel")
public class Parcel {

    static final String WAITING = "WAITING";
    static final String REQUESTED = "REQUESTED";
    static final String PICKED_UP = "PICKED_UP";
    static final String CANCELLED = "CANCELLED";

    @Id
    private UUID id;

    @Column(name = "resident_id", nullable = false)
    private UUID residentId;

    @Column(name = "recipient_user_id", nullable = false)
    private UUID recipientUserId;

    @Column(name = "resident_name", nullable = false)
    private String residentName;

    @Column(name = "apartment_code", nullable = false)
    private String apartmentCode;

    @Column(name = "quantity", nullable = false)
    private int quantity;

    @Column(name = "note")
    private String note;

    /** WAITING | REQUESTED | PICKED_UP | CANCELLED. Chi doi qua cac lenh nguyen tu cua ParcelRepository. */
    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "received_by", nullable = false)
    private UUID receivedBy;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt = Instant.now();

    @Column(name = "requested_at")
    private Instant requestedAt;

    @Column(name = "closed_by")
    private UUID closedBy;

    @Column(name = "closed_at")
    private Instant closedAt;

    protected Parcel() {
        // JPA
    }

    /** Chup ten, ma can va tai khoan cua nguoi nhan TAI LUC NHAN — cu dan chuyen can sau do khong lam doi don cu. */
    Parcel(Resident recipient, int quantity, String note, UUID receivedBy) {
        if (recipient.getUserId() == null) {
            throw new IllegalArgumentException("nguoi nhan phai co tai khoan");
        }
        this.id = UUID.randomUUID();
        this.residentId = recipient.getId();
        this.recipientUserId = recipient.getUserId();
        this.residentName = recipient.getFullName();
        this.apartmentCode = recipient.getApartmentCode();
        this.quantity = quantity;
        this.note = note;
        this.status = WAITING;
        this.receivedBy = receivedBy;
    }

    public UUID getId() { return id; }
    public UUID getResidentId() { return residentId; }
    public UUID getRecipientUserId() { return recipientUserId; }
    public String getResidentName() { return residentName; }
    public String getApartmentCode() { return apartmentCode; }
    public int getQuantity() { return quantity; }
    public String getNote() { return note; }
    public String getStatus() { return status; }
    public UUID getReceivedBy() { return receivedBy; }
    public Instant getReceivedAt() { return receivedAt; }
    public Instant getRequestedAt() { return requestedAt; }
    public UUID getClosedBy() { return closedBy; }
    public Instant getClosedAt() { return closedAt; }
}
```

`backend/residence-service/src/main/java/vn/edu/srp/residence/ParcelRepository.java`:

```java
package vn.edu.srp.residence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ParcelRepository extends JpaRepository<Parcel, UUID> {
}
```

- [ ] **Step 5: Chạy test, xác nhận qua**

Run: `./mvnw -q -pl residence-service -am test -Dtest=ParcelPersistenceTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: PASS, 5 test.

- [ ] **Step 6: Sửa spec cho khớp**

Trong `docs/superpowers/specs/2026-10-04-don-hang-ship-design.md`, sửa bảng mục 3:
- dòng `resident_id`: thay `FK resident(id)` bằng `không khóa ngoại — bản ghi lịch sử, như visitor.nguoi_moi_id`
- thêm dòng sau `recipient_user_id`: `| resident_name | VARCHAR(100) NOT NULL | chụp tại lúc tạo |`

Trong bảng mục 4, dòng `GET /?status=&query=&page=&size=`, thêm vào cột Hành vi: `status nhận nhiều giá trị, cách nhau dấu phẩy`.

- [ ] **Step 7: Commit**

```bash
git add backend/residence-service/src/main/resources/db/migration/V25__don_hang.sql \
  backend/residence-service/src/main/java/vn/edu/srp/residence/Parcel.java \
  backend/residence-service/src/main/java/vn/edu/srp/residence/ParcelRepository.java \
  backend/residence-service/src/test/java/vn/edu/srp/residence/ParcelPersistenceTest.java \
  docs/superpowers/specs/2026-10-04-don-hang-ship-design.md
git commit -m "feat:[BE][Residence] Bang parcel cho don hang ship (V25)

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 2: Truy vấn danh sách, tìm người nhận, chuyển trạng thái nguyên tử

**Files:**
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/ParcelRepository.java`
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/ResidentRepository.java`
- Test: `backend/residence-service/src/test/java/vn/edu/srp/residence/ParcelPersistenceTest.java` (thêm test)
- Test: `backend/residence-service/src/test/java/vn/edu/srp/residence/ParcelHandOverConcurrencyTest.java`

**Interfaces:**
- Consumes: `Parcel`, `ParcelRepository` từ Task 1.
- Produces (trên `ParcelRepository`):
  - `Page<Parcel> findForRecipient(UUID userId, Collection<String> statuses, Pageable pageable)`
  - `Page<Parcel> findForStaff(Collection<String> statuses, String query, Pageable pageable)`: `query` là mẫu LIKE **đã viết thường và bọc `%`**, hoặc `null` (không lọc)
  - `int requestPickupIfWaiting(UUID id, UUID userId, Instant at)`
  - `int handOverIfOpen(UUID id, UUID by, Instant at)`
  - `int cancelIfWaiting(UUID id, UUID by, Instant at)`
  - Cả hai danh sách sắp `REQUESTED` trước, rồi `receivedAt` giảm dần. Pageable truyền vào phải **unsorted**.
- Produces (trên `ResidentRepository`): `List<Resident> searchParcelRecipients(String pattern, Pageable pageable)`, với `pattern` viết thường, bọc `%`.

- [ ] **Step 1: Thêm test hỏng vào `ParcelPersistenceTest`**

Thêm import:

```java
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.time.Instant;
import java.util.List;
```

Thêm vào thân lớp:

```java
    @Test
    @DisplayName("tim nguoi nhan theo SDT: chi cu dan ACTIVE co tai khoan")
    void searchRecipientsByPhone() {
        String phone = "09" + ThreadLocalRandom.current().nextInt(10_000_000, 99_999_999);
        Resident ok = saveResident("Le Van Co", "B2-305", phone, "ACTIVE", true);
        saveResident("Le Van KhongTk", "B2-305", phone, "ACTIVE", false);
        saveResident("Le Van DaDi", "B2-305", phone, "MOVED_OUT", true);

        List<Resident> found = residents.searchParcelRecipients("%" + phone + "%", PageRequest.of(0, 20));

        assertThat(found).extracting(Resident::getId).containsExactly(ok.getId());
    }

    @Test
    @DisplayName("tim nguoi nhan theo ten va ma can, khong phan biet hoa thuong")
    void searchRecipientsByNameAndApartment() {
        String tag = "Zq" + ThreadLocalRandom.current().nextInt(100_000, 999_999);
        Resident r = saveResident("Pham " + tag, "C3-909", "0901000002", "ACTIVE", true);

        assertThat(residents.searchParcelRecipients("%" + tag.toLowerCase() + "%", PageRequest.of(0, 20)))
                .extracting(Resident::getId).contains(r.getId());
        assertThat(residents.searchParcelRecipients("%c3-909%", PageRequest.of(0, 20)))
                .extracting(Resident::getId).contains(r.getId());
    }

    @Test
    @DisplayName("danh sach cua nguoi nhan: REQUESTED len dau, loc theo trang thai")
    void recipientListOrdersRequestedFirst() {
        Resident r = saveResident("Tran Thi Nhan", "A1-101", "0901000001", "ACTIVE", true);
        Parcel older = saveParcel(r);
        Parcel newer = saveParcel(r);
        Parcel picked = saveParcel(r);
        assertThat(parcels.requestPickupIfWaiting(older.getId(), r.getUserId(), Instant.now())).isEqualTo(1);
        assertThat(parcels.handOverIfOpen(picked.getId(), UUID.randomUUID(), Instant.now())).isEqualTo(1);

        var page = parcels.findForRecipient(r.getUserId(), List.of("WAITING", "REQUESTED"),
                PageRequest.of(0, 20, Sort.unsorted()));

        assertThat(page.getContent()).extracting(Parcel::getId).containsExactly(older.getId(), newer.getId());
        assertThat(page.getTotalElements()).isEqualTo(2);
    }

    @Test
    @DisplayName("danh sach nhan vien loc theo ma can / ten")
    void staffListFiltersByQuery() {
        String tag = "Qx" + ThreadLocalRandom.current().nextInt(100_000, 999_999);
        Resident r = saveResident("Vo " + tag, "D4-404", "0901000003", "ACTIVE", true);
        Parcel p = saveParcel(r);

        var page = parcels.findForStaff(List.of("WAITING"), "%" + tag.toLowerCase() + "%",
                PageRequest.of(0, 20, Sort.unsorted()));

        assertThat(page.getContent()).extracting(Parcel::getId).containsExactly(p.getId());
    }

    @Test
    @DisplayName("xac nhan lay: dung chu don va WAITING moi doi duoc")
    void requestPickupOnlyByOwnerWhileWaiting() {
        Resident r = saveResident("Tran Thi Nhan", "A1-101", "0901000001", "ACTIVE", true);
        Parcel p = saveParcel(r);

        assertThat(parcels.requestPickupIfWaiting(p.getId(), UUID.randomUUID(), Instant.now())).isZero();
        assertThat(parcels.requestPickupIfWaiting(p.getId(), r.getUserId(), Instant.now())).isEqualTo(1);
        assertThat(parcels.requestPickupIfWaiting(p.getId(), r.getUserId(), Instant.now())).isZero();
    }

    @Test
    @DisplayName("huy chi tu WAITING; giao duoc tu WAITING hoac REQUESTED, mot lan")
    void cancelAndHandOverTransitions() {
        Resident r = saveResident("Tran Thi Nhan", "A1-101", "0901000001", "ACTIVE", true);
        Parcel requested = saveParcel(r);
        parcels.requestPickupIfWaiting(requested.getId(), r.getUserId(), Instant.now());
        UUID guard = UUID.randomUUID();

        assertThat(parcels.cancelIfWaiting(requested.getId(), guard, Instant.now())).isZero();
        assertThat(parcels.handOverIfOpen(requested.getId(), guard, Instant.now())).isEqualTo(1);
        assertThat(parcels.handOverIfOpen(requested.getId(), guard, Instant.now())).isZero();

        Parcel waiting = saveParcel(r);
        assertThat(parcels.cancelIfWaiting(waiting.getId(), guard, Instant.now())).isEqualTo(1);
        assertThat(parcels.handOverIfOpen(waiting.getId(), guard, Instant.now())).isZero();
    }
```

- [ ] **Step 2: Chạy test, xác nhận hỏng**

Run: `./mvnw -q -pl residence-service -am test -Dtest=ParcelPersistenceTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: FAIL biên dịch — `cannot find symbol: method searchParcelRecipients` / `requestPickupIfWaiting`.

- [ ] **Step 3: Viết repository**

Thay toàn bộ `ParcelRepository.java`:

```java
package vn.edu.srp.residence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.UUID;

public interface ParcelRepository extends JpaRepository<Parcel, UUID> {

    /**
     * Don cua MOT nguoi nhan. REQUESTED len dau (dang cho bao ve), roi moi nhat truoc. Thu tu
     * nam trong JPQL nen Pageable truyen vao phai unsorted — Sort cua Pageable se bi noi them
     * vao sau CASE va lam roi thu tu.
     */
    @Query(value = """
            SELECT p FROM Parcel p
            WHERE p.recipientUserId = :userId AND p.status IN :statuses
            ORDER BY CASE WHEN p.status = 'REQUESTED' THEN 0 ELSE 1 END, p.receivedAt DESC
            """,
            countQuery = "SELECT COUNT(p) FROM Parcel p WHERE p.recipientUserId = :userId AND p.status IN :statuses")
    Page<Parcel> findForRecipient(@Param("userId") UUID userId,
                                  @Param("statuses") Collection<String> statuses,
                                  Pageable pageable);

    /**
     * Moi don, cho SECURITY/MANAGER/ADMIN. {@code query} la mau LIKE da viet thuong va boc %,
     * hoac null = khong loc (String null thi Postgres suy ra kieu duoc, khac timestamp — xem
     * VisitorRepository.findByFilter).
     */
    @Query(value = """
            SELECT p FROM Parcel p
            WHERE p.status IN :statuses
              AND (:query IS NULL OR LOWER(p.apartmentCode) LIKE :query OR LOWER(p.residentName) LIKE :query)
            ORDER BY CASE WHEN p.status = 'REQUESTED' THEN 0 ELSE 1 END, p.receivedAt DESC
            """,
            countQuery = """
            SELECT COUNT(p) FROM Parcel p
            WHERE p.status IN :statuses
              AND (:query IS NULL OR LOWER(p.apartmentCode) LIKE :query OR LOWER(p.residentName) LIKE :query)
            """)
    Page<Parcel> findForStaff(@Param("statuses") Collection<String> statuses,
                              @Param("query") String query,
                              Pageable pageable);

    /**
     * WAITING -> REQUESTED, chi khi nguoi goi la chu don. Tra ve 0 khi don khong ton tai, khong
     * phai cua nguoi goi, hoac da roi WAITING — ben goi tu phan biet 404/409.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Parcel p SET p.status = 'REQUESTED', p.requestedAt = :at
            WHERE p.id = :id AND p.recipientUserId = :userId AND p.status = 'WAITING'
            """)
    int requestPickupIfWaiting(@Param("id") UUID id, @Param("userId") UUID userId, @Param("at") Instant at);

    /**
     * WAITING | REQUESTED -> PICKED_UP MOT CACH NGUYEN TU: hai bao ve cung bam "Da giao" thi
     * dong thu hai doi khoa dong, danh gia lai WHERE sau khi dong thu nhat commit, va khong con
     * khop (cung co che VisitorRepository.decideIfPending).
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Parcel p SET p.status = 'PICKED_UP', p.closedBy = :by, p.closedAt = :at
            WHERE p.id = :id AND p.status IN ('WAITING', 'REQUESTED')
            """)
    int handOverIfOpen(@Param("id") UUID id, @Param("by") UUID by, @Param("at") Instant at);

    /** WAITING -> CANCELLED. Don REQUESTED khong huy duoc: cu dan dang xuong lay. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Parcel p SET p.status = 'CANCELLED', p.closedBy = :by, p.closedAt = :at
            WHERE p.id = :id AND p.status = 'WAITING'
            """)
    int cancelIfWaiting(@Param("id") UUID id, @Param("by") UUID by, @Param("at") Instant at);
}
```

Thêm vào `ResidentRepository.java` (thêm import `org.springframework.data.jpa.repository.Query` và `org.springframework.data.repository.query.Param`):

```java
    /**
     * Tim nguoi nhan don hang: chi cu dan ACTIVE CO tai khoan (khong tai khoan thi khong
     * nhan duoc thong bao, khong xac nhan lay duoc). {@code pattern} da viet thuong va boc %.
     */
    @Query("""
            SELECT r FROM Resident r
            WHERE r.status = 'ACTIVE' AND r.userId IS NOT NULL
              AND (LOWER(r.fullName) LIKE :pattern OR r.phone LIKE :pattern OR LOWER(r.apartmentCode) LIKE :pattern)
            ORDER BY r.fullName
            """)
    List<Resident> searchParcelRecipients(@Param("pattern") String pattern, Pageable pageable);
```

- [ ] **Step 4: Chạy test, xác nhận qua**

Run: `./mvnw -q -pl residence-service -am test -Dtest=ParcelPersistenceTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: PASS, 11 test.

- [ ] **Step 5: Viết test đồng thời**

`backend/residence-service/src/test/java/vn/edu/srp/residence/ParcelHandOverConcurrencyTest.java`:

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
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Hai bao ve cung bam "Da giao" cho mot don: chi MOT lan giao duoc ghi (va chi mot thong bao
 * gui di o tang service). Postgres THAT vi day la hanh vi khoa dong duoi READ COMMITTED.
 * Propagation.NOT_SUPPORTED: cung khuon VisitorDecisionConcurrencyTest.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ParcelHandOverConcurrencyTest {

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

    @Autowired ParcelRepository parcels;
    @Autowired ResidentRepository residents;
    @Autowired PlatformTransactionManager txManager;
    @Autowired JdbcTemplate jdbc;

    private UUID parcelId;
    private UUID residentId;

    /** Tat rollback nen du lieu O LAI that trong DB dev dung chung — don di. */
    @AfterEach
    void cleanUp() {
        if (parcelId != null) jdbc.update("DELETE FROM residence.parcel WHERE id = ?", parcelId);
        if (residentId != null) jdbc.update("DELETE FROM residence.resident WHERE id = ?", residentId);
        parcelId = null;
        residentId = null;
    }

    @Test
    @DisplayName("hai bao ve cung giao -> dung MOT ben doi duoc trang thai")
    void twoGuardsRace_onlyOneWins() throws Exception {
        String idCard = String.valueOf(ThreadLocalRandom.current().nextLong(100_000_000_000L, 999_999_999_999L));
        Resident r = new Resident("Tran Thi Nhan", "A1", "A1-101", "0901000001", null,
                idCard, "FEMALE", "ACTIVE", LocalDate.of(2024, 1, 1), null);
        r.setUserId(UUID.randomUUID());
        residentId = residents.saveAndFlush(r).getId();
        parcelId = parcels.saveAndFlush(new Parcel(r, 1, null, UUID.randomUUID())).getId();

        TransactionTemplate tx = new TransactionTemplate(txManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        var start = new CountDownLatch(1);
        var done = new CountDownLatch(2);
        var updatedTotal = new AtomicInteger();
        var errors = new ConcurrentLinkedQueue<Throwable>();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int i = 0; i < 2; i++) {
                UUID guard = UUID.randomUUID();
                pool.submit(() -> {
                    try {
                        start.await();
                        updatedTotal.addAndGet(tx.execute(s -> parcels.handOverIfOpen(parcelId, guard, Instant.now())));
                    } catch (Throwable t) {
                        errors.add(t);
                    } finally {
                        done.countDown();
                    }
                });
            }
            start.countDown();
            assertThat(done.await(10, TimeUnit.SECONDS)).isTrue();
        } finally {
            pool.shutdownNow();
        }

        assertThat(errors).isEmpty();
        assertThat(updatedTotal.get()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM residence.parcel WHERE id = ?", String.class, parcelId))
                .isEqualTo("PICKED_UP");
    }
}
```

- [ ] **Step 6: Chạy test, xác nhận qua**

Run: `./mvnw -q -pl residence-service -am test -Dtest='ParcelPersistenceTest,ParcelHandOverConcurrencyTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: PASS, 12 test.

- [ ] **Step 7: Commit**

```bash
git add backend/residence-service/src/main/java/vn/edu/srp/residence/ParcelRepository.java \
  backend/residence-service/src/main/java/vn/edu/srp/residence/ResidentRepository.java \
  backend/residence-service/src/test/java/vn/edu/srp/residence/ParcelPersistenceTest.java \
  backend/residence-service/src/test/java/vn/edu/srp/residence/ParcelHandOverConcurrencyTest.java
git commit -m "feat:[BE][Residence] Truy van don hang, tim nguoi nhan theo SDT, chuyen trang thai nguyen tu

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 3: `ParcelService` — phân quyền, chuyển trạng thái, thông báo

**Files:**
- Create: `backend/residence-service/src/main/java/vn/edu/srp/residence/ParcelService.java`
- Create: `backend/residence-service/src/main/java/vn/edu/srp/residence/dto/CreateParcelRequest.java`
- Create: `backend/residence-service/src/main/java/vn/edu/srp/residence/dto/ParcelResponse.java`
- Create: `backend/residence-service/src/main/java/vn/edu/srp/residence/dto/ParcelRecipientResponse.java`
- Test: `backend/residence-service/src/test/java/vn/edu/srp/residence/ParcelServiceTest.java`

**Interfaces:**
- Consumes: `ParcelRepository` (Task 2), `ResidentRepository.searchParcelRecipients` / `findById`, `ResidentNotificationRepository.save`, `ResidentNotification(String audience, UUID userId, String apartmentCode, String title, String content, String type)`, `Paging.read`, `PageResponse.from`.
- Produces:
  - `record CreateParcelRequest(@NotNull UUID residentId, @NotNull @Min(1) @Max(99) Integer quantity, @Size(max = 255) String note)`
  - `record ParcelResponse(UUID id, UUID residentId, UUID recipientUserId, String residentName, String apartmentCode, int quantity, String note, String status, Instant receivedAt, Instant requestedAt, Instant closedAt)`
  - `record ParcelRecipientResponse(UUID residentId, String fullName, String phone, String apartmentCode, String block)`
  - Trên `ParcelService`:
    - `List<ParcelRecipientResponse> recipients(String query, String role)`
    - `ParcelResponse create(CreateParcelRequest req, String role, UUID userId)`
    - `PageResponse<ParcelResponse> list(String role, UUID userId, List<String> status, String query, Integer page, Integer size)`
    - `ParcelResponse requestPickup(UUID id, String role, UUID userId)`
    - `ParcelResponse handOver(UUID id, String role, UUID userId)`
    - `ParcelResponse cancel(UUID id, String role, UUID userId)`

- [ ] **Step 1: Viết DTO**

`backend/residence-service/src/main/java/vn/edu/srp/residence/dto/CreateParcelRequest.java`:

```java
package vn.edu.srp.residence.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** Bao ve ghi nhan hang cho MOT cu dan (spec 2026-10-04 muc 4). Khop CHECK cua V25. */
public record CreateParcelRequest(
        @NotNull UUID residentId,
        @NotNull @Min(1) @Max(99) Integer quantity,
        @Size(max = 255) String note) {
}
```

`backend/residence-service/src/main/java/vn/edu/srp/residence/dto/ParcelResponse.java`:

```java
package vn.edu.srp.residence.dto;

import java.time.Instant;
import java.util.UUID;

/** Mot don hang ship. Ten truong la khoa JSON ma frontend dung (spec 2026-10-04 muc 4). */
public record ParcelResponse(
        UUID id,
        UUID residentId,
        UUID recipientUserId,
        String residentName,
        String apartmentCode,
        int quantity,
        String note,
        String status,
        Instant receivedAt,
        Instant requestedAt,
        Instant closedAt) {
}
```

`backend/residence-service/src/main/java/vn/edu/srp/residence/dto/ParcelRecipientResponse.java`:

```java
package vn.edu.srp.residence.dto;

import java.util.UUID;

/** Mot dong trong ket qua tim nguoi nhan cua bao ve. */
public record ParcelRecipientResponse(
        UUID residentId,
        String fullName,
        String phone,
        String apartmentCode,
        String block) {
}
```

- [ ] **Step 2: Viết test hỏng**

`backend/residence-service/src/test/java/vn/edu/srp/residence/ParcelServiceTest.java`:

```java
package vn.edu.srp.residence;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.HttpStatus;
import vn.edu.srp.residence.dto.CreateParcelRequest;
import vn.edu.srp.residence.dto.ParcelResponse;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Nghiep vu don hang ship. Trong tam: cu dan chi thay va xac nhan duoc don CUA MINH, thong bao
 * di dung MOT nguoi (apartment_code = null, neu khong ca can se thay — xem findVisible).
 */
@ExtendWith(MockitoExtension.class)
class ParcelServiceTest {

    @Mock ParcelRepository parcels;
    @Mock ResidentRepository residents;
    @Mock ResidentNotificationRepository notifications;
    @InjectMocks ParcelService service;

    private final UUID guardId = UUID.randomUUID();
    private final UUID residentUserId = UUID.randomUUID();

    private Resident resident(String status, UUID userId) {
        Resident r = new Resident("Tran Thi Nhan", "A1", "A1-101", "0901000001", null,
                "001234567890", "FEMALE", status, LocalDate.of(2024, 1, 1), null);
        r.setUserId(userId);
        return r;
    }

    private Parcel parcel() {
        return new Parcel(resident("ACTIVE", residentUserId), 3, "Shopee", guardId);
    }

    private static ApiException apiError(Runnable call) {
        try {
            call.run();
        } catch (ApiException e) {
            return e;
        }
        throw new AssertionError("expected ApiException");
    }

    // --- recipients ---------------------------------------------------------------------

    @Test
    void recipients_guardSearchesWithLowercasedLikePattern() {
        Resident r = resident("ACTIVE", residentUserId);
        when(residents.searchParcelRecipients(eq("%a1-101%"), any())).thenReturn(List.of(r));

        var found = service.recipients("  A1-101 ", "SECURITY");

        assertThat(found).singleElement().satisfies(x -> {
            assertThat(x.residentId()).isEqualTo(r.getId());
            assertThat(x.phone()).isEqualTo("0901000001");
            assertThat(x.apartmentCode()).isEqualTo("A1-101");
        });
    }

    @Test
    void recipients_blankQueryReturnsEmptyWithoutQuery() {
        assertThat(service.recipients("  ", "SECURITY")).isEmpty();
        verify(residents, never()).searchParcelRecipients(anyString(), any());
    }

    @Test
    void recipients_residentForbidden() {
        assertThat(apiError(() -> service.recipients("a", "RESIDENT")).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    // --- create -------------------------------------------------------------------------

    @Test
    void create_savesWaitingParcelAndNotifiesOnlyRecipient() {
        Resident r = resident("ACTIVE", residentUserId);
        when(residents.findById(r.getId())).thenReturn(Optional.of(r));
        when(parcels.save(any(Parcel.class))).thenAnswer(inv -> inv.getArgument(0));

        ParcelResponse res = service.create(new CreateParcelRequest(r.getId(), 3, "  "), "SECURITY", guardId);

        assertThat(res.status()).isEqualTo("WAITING");
        assertThat(res.quantity()).isEqualTo(3);
        assertThat(res.note()).isNull();
        assertThat(res.recipientUserId()).isEqualTo(residentUserId);
        ArgumentCaptor<ResidentNotification> n = ArgumentCaptor.forClass(ResidentNotification.class);
        verify(notifications).save(n.capture());
        assertThat(n.getValue().getAudience()).isEqualTo("PERSONAL");
        assertThat(n.getValue().getUserId()).isEqualTo(residentUserId);
        assertThat(n.getValue().getApartmentCode()).isNull();
        assertThat(n.getValue().getType()).isEqualTo("PARCEL_ARRIVED");
        assertThat(n.getValue().getContent()).contains("3 kiện");
    }

    @Test
    void create_movedOutResidentIs422() {
        Resident r = resident("MOVED_OUT", residentUserId);
        when(residents.findById(r.getId())).thenReturn(Optional.of(r));

        assertThat(apiError(() -> service.create(new CreateParcelRequest(r.getId(), 1, null), "SECURITY", guardId))
                .getStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        verify(parcels, never()).save(any());
    }

    @Test
    void create_residentWithoutAccountIs422() {
        Resident r = resident("ACTIVE", null);
        when(residents.findById(r.getId())).thenReturn(Optional.of(r));

        assertThat(apiError(() -> service.create(new CreateParcelRequest(r.getId(), 1, null), "SECURITY", guardId))
                .getStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    }

    @Test
    void create_unknownResidentIs404() {
        UUID id = UUID.randomUUID();
        when(residents.findById(id)).thenReturn(Optional.empty());

        assertThat(apiError(() -> service.create(new CreateParcelRequest(id, 1, null), "SECURITY", guardId))
                .getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void create_residentRoleForbidden() {
        assertThat(apiError(() -> service.create(new CreateParcelRequest(UUID.randomUUID(), 1, null),
                "RESIDENT", residentUserId)).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void create_guardWithoutUserIdIs400() {
        assertThat(apiError(() -> service.create(new CreateParcelRequest(UUID.randomUUID(), 1, null),
                "SECURITY", null)).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    // --- list ---------------------------------------------------------------------------

    @Test
    void list_residentSeesOnlyOwnAndNeverCancelled() {
        when(parcels.findForRecipient(eq(residentUserId), eq(List.of("WAITING")), any()))
                .thenReturn(new PageImpl<>(List.of(parcel())));

        var page = service.list("RESIDENT", residentUserId, List.of("WAITING", "CANCELLED"), "ignored", null, null);

        assertThat(page.items()).hasSize(1);
        verify(parcels, never()).findForStaff(any(), any(), any());
    }

    @Test
    void list_residentAskingOnlyCancelledGetsEmptyPage() {
        var page = service.list("RESIDENT", residentUserId, List.of("CANCELLED"), null, null, null);

        assertThat(page.items()).isEmpty();
        verify(parcels, never()).findForRecipient(any(), any(), any());
    }

    @Test
    void list_staffDefaultsToAllStatusesAndLowercasedQuery() {
        when(parcels.findForStaff(eq(List.of("WAITING", "REQUESTED", "PICKED_UP", "CANCELLED")), eq("%b2%"), any()))
                .thenReturn(new PageImpl<>(List.of()));

        service.list("MANAGER", null, null, "B2", null, null);

        verify(parcels).findForStaff(eq(List.of("WAITING", "REQUESTED", "PICKED_UP", "CANCELLED")), eq("%b2%"), any());
    }

    @Test
    void list_staffBlankQueryMeansNoFilter() {
        when(parcels.findForStaff(eq(List.of("REQUESTED")), isNull(), any())).thenReturn(new PageImpl<>(List.of()));

        service.list("SECURITY", guardId, List.of("REQUESTED"), " ", null, null);

        verify(parcels).findForStaff(eq(List.of("REQUESTED")), isNull(), any());
    }

    @Test
    void list_unknownStatusIs400() {
        assertThat(apiError(() -> service.list("SECURITY", guardId, List.of("LOST"), null, null, null))
                .getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void list_otherRoleForbidden() {
        assertThat(apiError(() -> service.list("ACCOUNTANT", null, null, null, null, null))
                .getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    // --- request-pickup -----------------------------------------------------------------

    @Test
    void requestPickup_ownerWhileWaitingSucceeds() {
        Parcel p = parcel();
        when(parcels.requestPickupIfWaiting(eq(p.getId()), eq(residentUserId), any())).thenReturn(1);
        when(parcels.findById(p.getId())).thenReturn(Optional.of(p));

        assertThat(service.requestPickup(p.getId(), "RESIDENT", residentUserId).id()).isEqualTo(p.getId());
        verify(notifications, never()).save(any());
    }

    @Test
    void requestPickup_someoneElsesParcelIs404() {
        Parcel p = parcel();
        UUID stranger = UUID.randomUUID();
        when(parcels.requestPickupIfWaiting(eq(p.getId()), eq(stranger), any())).thenReturn(0);
        when(parcels.findById(p.getId())).thenReturn(Optional.of(p));

        assertThat(apiError(() -> service.requestPickup(p.getId(), "RESIDENT", stranger)).getStatus())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void requestPickup_ownParcelNoLongerWaitingIs409() {
        Parcel p = parcel();
        when(parcels.requestPickupIfWaiting(eq(p.getId()), eq(residentUserId), any())).thenReturn(0);
        when(parcels.findById(p.getId())).thenReturn(Optional.of(p));

        assertThat(apiError(() -> service.requestPickup(p.getId(), "RESIDENT", residentUserId)).getStatus())
                .isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void requestPickup_guardForbidden() {
        assertThat(apiError(() -> service.requestPickup(UUID.randomUUID(), "SECURITY", guardId)).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    // --- hand-over / cancel -------------------------------------------------------------

    @Test
    void handOver_notifiesRecipientOnce() {
        Parcel p = parcel();
        when(parcels.handOverIfOpen(eq(p.getId()), eq(guardId), any())).thenReturn(1);
        when(parcels.findById(p.getId())).thenReturn(Optional.of(p));

        service.handOver(p.getId(), "SECURITY", guardId);

        ArgumentCaptor<ResidentNotification> n = ArgumentCaptor.forClass(ResidentNotification.class);
        verify(notifications).save(n.capture());
        assertThat(n.getValue().getUserId()).isEqualTo(residentUserId);
        assertThat(n.getValue().getApartmentCode()).isNull();
        assertThat(n.getValue().getType()).isEqualTo("PARCEL_PICKED_UP");
    }

    @Test
    void handOver_alreadyClosedIs409AndNoNotification() {
        UUID id = UUID.randomUUID();
        when(parcels.handOverIfOpen(eq(id), eq(guardId), any())).thenReturn(0);
        when(parcels.existsById(id)).thenReturn(true);

        assertThat(apiError(() -> service.handOver(id, "SECURITY", guardId)).getStatus()).isEqualTo(HttpStatus.CONFLICT);
        verify(notifications, never()).save(any());
    }

    @Test
    void handOver_unknownIs404() {
        UUID id = UUID.randomUUID();
        when(parcels.handOverIfOpen(eq(id), eq(guardId), any())).thenReturn(0);
        when(parcels.existsById(id)).thenReturn(false);

        assertThat(apiError(() -> service.handOver(id, "SECURITY", guardId)).getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void handOver_residentForbidden() {
        assertThat(apiError(() -> service.handOver(UUID.randomUUID(), "RESIDENT", residentUserId)).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void cancel_waitingSucceedsWithoutNotification() {
        Parcel p = parcel();
        when(parcels.cancelIfWaiting(eq(p.getId()), eq(guardId), any())).thenReturn(1);
        when(parcels.findById(p.getId())).thenReturn(Optional.of(p));

        service.cancel(p.getId(), "SECURITY", guardId);

        verify(notifications, never()).save(any());
    }

    @Test
    void cancel_requestedIs409() {
        UUID id = UUID.randomUUID();
        when(parcels.cancelIfWaiting(eq(id), eq(guardId), any())).thenReturn(0);
        when(parcels.existsById(id)).thenReturn(true);

        assertThat(apiError(() -> service.cancel(id, "SECURITY", guardId)).getStatus()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void cancel_managerForbidden() {
        assertThatThrownBy(() -> service.cancel(UUID.randomUUID(), "MANAGER", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
    }
}
```

- [ ] **Step 3: Chạy test, xác nhận hỏng**

Run: `./mvnw -q -pl residence-service -am test -Dtest=ParcelServiceTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: FAIL biên dịch — `cannot find symbol: class ParcelService`.

- [ ] **Step 4: Viết service**

`backend/residence-service/src/main/java/vn/edu/srp/residence/ParcelService.java`:

```java
package vn.edu.srp.residence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.web.PageResponse;
import vn.edu.srp.common.web.Paging;
import vn.edu.srp.residence.dto.CreateParcelRequest;
import vn.edu.srp.residence.dto.ParcelRecipientResponse;
import vn.edu.srp.residence.dto.ParcelResponse;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Don hang ship bao ve nhan ho (spec 2026-10-04-don-hang-ship-design.md).
 *
 * <p>Gateway chi chan theo duong dan; ai duoc lam gi voi don NAO kiem o day theo
 * {@code X-Roles} va {@code X-User-Id} — cung cach VisitorService.
 */
@Service
public class ParcelService {

    private static final Set<String> STAFF_ROLES = Set.of("ADMIN", "MANAGER", "SECURITY");
    private static final List<String> ALL_STATUSES =
            List.of(Parcel.WAITING, Parcel.REQUESTED, Parcel.PICKED_UP, Parcel.CANCELLED);
    private static final int MAX_RECIPIENTS = 20;

    private final ParcelRepository parcels;
    private final ResidentRepository residents;
    private final ResidentNotificationRepository notifications;

    ParcelService(ParcelRepository parcels, ResidentRepository residents,
                  ResidentNotificationRepository notifications) {
        this.parcels = parcels;
        this.residents = residents;
        this.notifications = notifications;
    }

    public List<ParcelRecipientResponse> recipients(String query, String role) {
        requireRole(role, "SECURITY");
        String pattern = likePattern(query);
        if (pattern == null) return List.of();
        return residents.searchParcelRecipients(pattern, PageRequest.of(0, MAX_RECIPIENTS)).stream()
                .map(r -> new ParcelRecipientResponse(r.getId(), r.getFullName(), r.getPhone(),
                        r.getApartmentCode(), r.getBlock()))
                .toList();
    }

    @Transactional
    public ParcelResponse create(CreateParcelRequest req, String role, UUID userId) {
        requireRole(role, "SECURITY");
        requireUser(userId);
        Resident recipient = residents.findById(req.residentId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay cu dan"));
        // Khong tai khoan thi khong ai nhan thong bao va khong ai bam "xac nhan lay" duoc.
        if (!"ACTIVE".equals(recipient.getStatus()) || recipient.getUserId() == null) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "cu dan khong con o hoac chua co tai khoan");
        }
        Parcel p = parcels.save(new Parcel(recipient, req.quantity(), blankToNull(req.note()), userId));
        notifyRecipient(p, "Có hàng tại chốt bảo vệ",
                "Bạn có " + p.getQuantity() + " kiện hàng tại chốt bảo vệ. Mở mục Đơn hàng để xác nhận lấy hàng.",
                "PARCEL_ARRIVED");
        return toResponse(p);
    }

    /**
     * @param status null/rong = moi trang thai. RESIDENT khong bao gio thay CANCELLED (don nhap
     *               nham, khong phai cua ho) va chi thay don co recipient_user_id = minh.
     */
    public PageResponse<ParcelResponse> list(String role, UUID userId, List<String> status, String query,
                                             Integer page, Integer size) {
        List<String> roles = parseRoles(role);
        List<String> statuses = status == null || status.isEmpty() ? ALL_STATUSES : status;
        if (!ALL_STATUSES.containsAll(statuses)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "trang thai khong hop le");
        }
        // Thu tu nam trong JPQL (REQUESTED len dau) — xem ParcelRepository.findForRecipient.
        Pageable pageable = Paging.read(page, size, Sort.unsorted());

        if (roles.stream().anyMatch(STAFF_ROLES::contains)) {
            return PageResponse.from(parcels.findForStaff(statuses, likePattern(query), pageable),
                    ParcelService::toResponse);
        }
        if (roles.contains("RESIDENT")) {
            requireUser(userId);
            List<String> visible = statuses.stream().filter(s -> !Parcel.CANCELLED.equals(s)).toList();
            // IN () rong la loi cu phap SQL, nen tra trang rong ngay.
            Page<Parcel> result = visible.isEmpty()
                    ? Page.empty(pageable)
                    : parcels.findForRecipient(userId, visible, pageable);
            return PageResponse.from(result, ParcelService::toResponse);
        }
        throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen xem don hang");
    }

    @Transactional
    public ParcelResponse requestPickup(UUID id, String role, UUID userId) {
        requireRole(role, "RESIDENT");
        requireUser(userId);
        if (parcels.requestPickupIfWaiting(id, userId, Instant.now()) == 0) {
            // Don cua nguoi khac tra 404, khong 403: khong xac nhan cho nguoi doan ID rang don ton tai.
            parcels.findById(id).filter(p -> userId.equals(p.getRecipientUserId()))
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay don hang"));
            throw new ApiException(HttpStatus.CONFLICT, "don hang khong con o trang thai cho nhan");
        }
        return toResponse(load(id));
    }

    @Transactional
    public ParcelResponse handOver(UUID id, String role, UUID userId) {
        requireRole(role, "SECURITY");
        requireUser(userId);
        if (parcels.handOverIfOpen(id, userId, Instant.now()) == 0) {
            throw notFoundOrConflict(id, "don hang da duoc giao hoac da huy");
        }
        Parcel p = load(id);
        notifyRecipient(p, "Đã nhận hàng",
                "Bạn đã nhận " + p.getQuantity() + " kiện hàng tại chốt bảo vệ.", "PARCEL_PICKED_UP");
        return toResponse(p);
    }

    @Transactional
    public ParcelResponse cancel(UUID id, String role, UUID userId) {
        requireRole(role, "SECURITY");
        requireUser(userId);
        if (parcels.cancelIfWaiting(id, userId, Instant.now()) == 0) {
            throw notFoundOrConflict(id, "chi huy duoc don dang cho nhan");
        }
        return toResponse(load(id));
    }

    private Parcel load(UUID id) {
        return parcels.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay don hang"));
    }

    private ApiException notFoundOrConflict(UUID id, String conflictMessage) {
        return parcels.existsById(id)
                ? new ApiException(HttpStatus.CONFLICT, conflictMessage)
                : new ApiException(HttpStatus.NOT_FOUND, "khong tim thay don hang");
    }

    /**
     * apartment_code PHAI null: findVisible khop PERSONAL theo apartment_code, dat ma can se
     * hien thong bao cho ca can, trai voi "don thuoc ve dung cu dan duoc chon" (spec muc 2).
     */
    private void notifyRecipient(Parcel p, String title, String content, String type) {
        notifications.save(new ResidentNotification("PERSONAL", p.getRecipientUserId(), null, title, content, type));
    }

    private static void requireRole(String role, String required) {
        if (!parseRoles(role).contains(required)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "vai tro nay khong duoc thao tac don hang");
        }
    }

    private static void requireUser(UUID userId) {
        if (userId == null) throw new ApiException(HttpStatus.BAD_REQUEST, "thieu X-User-Id");
    }

    /** null khi rong — ben goi hieu la "khong loc". */
    private static String likePattern(String query) {
        if (query == null || query.isBlank()) return null;
        return "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static List<String> parseRoles(String header) {
        if (header == null || header.isBlank()) return List.of();
        return Arrays.stream(header.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    private static ParcelResponse toResponse(Parcel p) {
        return new ParcelResponse(p.getId(), p.getResidentId(), p.getRecipientUserId(), p.getResidentName(),
                p.getApartmentCode(), p.getQuantity(), p.getNote(), p.getStatus(), p.getReceivedAt(),
                p.getRequestedAt(), p.getClosedAt());
    }
}
```

Kiểm tra `Resident` có `getBlock()` và `getPhone()`: `grep -n "getBlock\|getPhone" backend/residence-service/src/main/java/vn/edu/srp/residence/Resident.java` phải ra 2 dòng.

- [ ] **Step 5: Chạy test, xác nhận qua**

Run: `./mvnw -q -pl residence-service -am test -Dtest=ParcelServiceTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: PASS, 26 test. Nếu Mockito báo `UnnecessaryStubbingException`, nghĩa là service đã gọi khác thứ tự hoặc khác tham số so với test. Sửa service cho khớp test; đừng sửa test.

- [ ] **Step 6: Commit**

```bash
git add backend/residence-service/src/main/java/vn/edu/srp/residence/ParcelService.java \
  backend/residence-service/src/main/java/vn/edu/srp/residence/dto/CreateParcelRequest.java \
  backend/residence-service/src/main/java/vn/edu/srp/residence/dto/ParcelResponse.java \
  backend/residence-service/src/main/java/vn/edu/srp/residence/dto/ParcelRecipientResponse.java \
  backend/residence-service/src/test/java/vn/edu/srp/residence/ParcelServiceTest.java
git commit -m "feat:[BE][Residence] ParcelService: bao ve ghi nhan, cu dan xac nhan lay, bao ve giao/huy

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 4: `ParcelController` — REST `/parcels`

**Files:**
- Create: `backend/residence-service/src/main/java/vn/edu/srp/residence/ParcelController.java`
- Test: `backend/residence-service/src/test/java/vn/edu/srp/residence/ParcelControllerTest.java`

**Interfaces:**
- Consumes: các method của `ParcelService` ở Task 3.
- Produces (đường dẫn trong service; gateway thêm tiền tố `/api/v1/residence`):

| Method | Đường dẫn | Mã OK |
|---|---|---|
| GET | `/parcels/recipients?query=` | 200, `ParcelRecipientResponse[]` |
| POST | `/parcels` | 201, `ParcelResponse` |
| GET | `/parcels?status=&query=&page=&size=` | 200, `PageResponse<ParcelResponse>` |
| POST | `/parcels/{id}/request-pickup` | 200, `ParcelResponse` |
| POST | `/parcels/{id}/hand-over` | 200, `ParcelResponse` |
| POST | `/parcels/{id}/cancel` | 200, `ParcelResponse` |

- [ ] **Step 1: Viết test hỏng**

`backend/residence-service/src/test/java/vn/edu/srp/residence/ParcelControllerTest.java`:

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
import vn.edu.srp.common.web.PageResponse;
import vn.edu.srp.residence.dto.CreateParcelRequest;
import vn.edu.srp.residence.dto.ParcelResponse;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ParcelController.class)
@ContextConfiguration(classes = { ParcelController.class, ApiExceptionHandler.class })
class ParcelControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean ParcelService service;

    private final UUID guardId = UUID.randomUUID();

    private static ParcelResponse sample(String status) {
        return new ParcelResponse(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "Tran Thi Nhan",
                "A1-101", 3, "Shopee", status, Instant.parse("2026-10-04T07:00:00Z"), null, null);
    }

    @Test
    void create_returns201WithBody() throws Exception {
        UUID residentId = UUID.randomUUID();
        when(service.create(eq(new CreateParcelRequest(residentId, 3, "Shopee")), eq("SECURITY"), eq(guardId)))
                .thenReturn(sample("WAITING"));

        mockMvc.perform(post("/parcels")
                        .header("X-Roles", "SECURITY").header("X-User-Id", guardId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"residentId\":\"" + residentId + "\",\"quantity\":3,\"note\":\"Shopee\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("WAITING"))
                .andExpect(jsonPath("$.quantity").value(3))
                .andExpect(jsonPath("$.residentName").value("Tran Thi Nhan"));
    }

    @Test
    void create_zeroQuantityIs400AndServiceNotCalled() throws Exception {
        mockMvc.perform(post("/parcels")
                        .header("X-Roles", "SECURITY").header("X-User-Id", guardId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"residentId\":\"" + UUID.randomUUID() + "\",\"quantity\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.quantity").exists());
        verify(service, never()).create(any(), any(), any());
    }

    @Test
    void list_bindsCommaSeparatedStatuses() throws Exception {
        UUID userId = UUID.randomUUID();
        when(service.list(eq("RESIDENT"), eq(userId), eq(List.of("WAITING", "REQUESTED")), isNull(), isNull(), isNull()))
                .thenReturn(new PageResponse<>(List.of(sample("REQUESTED")), 0, 20, 1, 1));

        mockMvc.perform(get("/parcels").param("status", "WAITING,REQUESTED")
                        .header("X-Roles", "RESIDENT").header("X-User-Id", userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].status").value("REQUESTED"))
                .andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void recipients_passesQuery() throws Exception {
        when(service.recipients("0901", "SECURITY")).thenReturn(List.of());

        mockMvc.perform(get("/parcels/recipients").param("query", "0901").header("X-Roles", "SECURITY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    @Test
    void handOver_conflictMapsTo409ProblemDetail() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.handOver(id, "SECURITY", guardId))
                .thenThrow(new ApiException(HttpStatus.CONFLICT, "don hang da duoc giao hoac da huy"));

        mockMvc.perform(post("/parcels/" + id + "/hand-over").header("X-Roles", "SECURITY").header("X-User-Id", guardId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("don hang da duoc giao hoac da huy"));
    }

    @Test
    void requestPickupAndCancel_routeToService() throws Exception {
        UUID id = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(service.requestPickup(id, "RESIDENT", userId)).thenReturn(sample("REQUESTED"));
        when(service.cancel(id, "SECURITY", guardId)).thenReturn(sample("CANCELLED"));

        mockMvc.perform(post("/parcels/" + id + "/request-pickup").header("X-Roles", "RESIDENT").header("X-User-Id", userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REQUESTED"));
        mockMvc.perform(post("/parcels/" + id + "/cancel").header("X-Roles", "SECURITY").header("X-User-Id", guardId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }
}
```

- [ ] **Step 2: Chạy test, xác nhận hỏng**

Run: `./mvnw -q -pl residence-service -am test -Dtest=ParcelControllerTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: FAIL biên dịch — `cannot find symbol: class ParcelController`.

- [ ] **Step 3: Viết controller**

`backend/residence-service/src/main/java/vn/edu/srp/residence/ParcelController.java`:

```java
package vn.edu.srp.residence;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.common.web.PageResponse;
import vn.edu.srp.residence.dto.CreateParcelRequest;
import vn.edu.srp.residence.dto.ParcelRecipientResponse;
import vn.edu.srp.residence.dto.ParcelResponse;

import java.util.List;
import java.util.UUID;

/**
 * Don hang ship (spec 2026-10-04 muc 4). Ai duoc lam gi do ParcelService kiem theo
 * {@code X-Roles}; {@code X-User-Id} khong bat buoc o tang nay de service tra 400 ro nghia.
 */
@RestController
@RequestMapping("/parcels")
public class ParcelController {

    private final ParcelService parcelService;

    ParcelController(ParcelService parcelService) {
        this.parcelService = parcelService;
    }

    @GetMapping("/recipients")
    List<ParcelRecipientResponse> recipients(@RequestHeader("X-Roles") String role,
                                             @RequestParam(required = false) String query) {
        return parcelService.recipients(query, role);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ParcelResponse create(@RequestHeader("X-Roles") String role,
                          @RequestHeader(value = "X-User-Id", required = false) UUID userId,
                          @Valid @RequestBody CreateParcelRequest req) {
        return parcelService.create(req, role, userId);
    }

    /** {@code status} nhan nhieu gia tri: {@code ?status=WAITING,REQUESTED}. */
    @GetMapping
    PageResponse<ParcelResponse> list(@RequestHeader("X-Roles") String role,
                                      @RequestHeader(value = "X-User-Id", required = false) UUID userId,
                                      @RequestParam(required = false) List<String> status,
                                      @RequestParam(required = false) String query,
                                      @RequestParam(required = false) Integer page,
                                      @RequestParam(required = false) Integer size) {
        return parcelService.list(role, userId, status, query, page, size);
    }

    @PostMapping("/{id}/request-pickup")
    ParcelResponse requestPickup(@PathVariable UUID id,
                                 @RequestHeader("X-Roles") String role,
                                 @RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        return parcelService.requestPickup(id, role, userId);
    }

    @PostMapping("/{id}/hand-over")
    ParcelResponse handOver(@PathVariable UUID id,
                            @RequestHeader("X-Roles") String role,
                            @RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        return parcelService.handOver(id, role, userId);
    }

    @PostMapping("/{id}/cancel")
    ParcelResponse cancel(@PathVariable UUID id,
                          @RequestHeader("X-Roles") String role,
                          @RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        return parcelService.cancel(id, role, userId);
    }
}
```

- [ ] **Step 4: Chạy test, xác nhận qua**

Run: `./mvnw -q -pl residence-service -am test -Dtest=ParcelControllerTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: PASS, 6 test.

- [ ] **Step 5: Chạy toàn bộ test residence-service (không vỡ test cũ)**

Run: `./mvnw -q -pl residence-service -am test`
Expected: BUILD SUCCESS.

- [ ] **Step 6: Commit**

```bash
git add backend/residence-service/src/main/java/vn/edu/srp/residence/ParcelController.java \
  backend/residence-service/src/test/java/vn/edu/srp/residence/ParcelControllerTest.java
git commit -m "feat:[BE][Residence] REST /parcels cho don hang ship

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 5: Gateway mở `/residence/parcels/**`

**Files:**
- Modify: `backend/api-gateway/src/main/java/vn/edu/srp/gateway/config/SecurityConfig.java` (ngay sau luật `/api/v1/residence/visitors`)
- Test: `backend/api-gateway/src/test/java/vn/edu/srp/gateway/GatewayErrorTest.java`

**Interfaces:**
- Consumes: token giả trong `GatewayErrorTest`: `hop-le-admin` (ADMIN), `hop-le-cudan` (RESIDENT), `hop-le-baove` (SECURITY).
- Produces: `/api/v1/residence/parcels` và `/api/v1/residence/parcels/**` cho `ADMIN, MANAGER, SECURITY, RESIDENT`.

- [ ] **Step 1: Viết test hỏng**

Thêm vào cuối lớp `GatewayErrorTest` (trước dấu `}` cuối):

```java
    @Test
    @DisplayName("bao ve ghi nhan don hang qua /residence/parcels -> qua duoc tang phan quyen")
    void guardCreatesParcel() {
        client.post().uri("/api/v1/residence/parcels")
                .header("Authorization", "Bearer hop-le-baove")
                .header("Content-Type", "application/json")
                .bodyValue("{}")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions
                        .assertThat(status).isNotEqualTo(403));
    }

    @Test
    @DisplayName("cu dan xac nhan lay hang -> qua duoc tang phan quyen")
    void residentRequestsPickup() {
        client.post().uri("/api/v1/residence/parcels/00000000-0000-0000-0000-000000000001/request-pickup")
                .header("Authorization", "Bearer hop-le-cudan")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions
                        .assertThat(status).isNotEqualTo(403));
    }

    @Test
    @DisplayName("admin xem danh sach don hang -> qua duoc tang phan quyen")
    void adminListsParcels() {
        client.get().uri("/api/v1/residence/parcels")
                .header("Authorization", "Bearer hop-le-admin")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions
                        .assertThat(status).isNotEqualTo(403));
    }
```

- [ ] **Step 2: Chạy test, xác nhận hỏng**

Run: `./mvnw -q -pl api-gateway -am test -Dtest=GatewayErrorTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: FAIL ở `guardCreatesParcel` và `residentRequestsPickup`, vì status là 403 (luật `/residence/**` chỉ cho ADMIN/MANAGER ghi). `adminListsParcels` có thể đã qua.

- [ ] **Step 3: Thêm luật**

Trong `SecurityConfig.java`, ngay sau khối:

```java
                        .pathMatchers("/api/v1/residence/visitors", "/api/v1/residence/visitors/**")
                                .hasAnyRole("ADMIN", "MANAGER", "SECURITY", "RESIDENT")
```

thêm:

```java
                        // Don hang ship (spec 2026-10-04 muc 4): bao ve ghi nhan/giao, cu dan xem
                        // va xac nhan lay don CUA MINH, quan ly xem. Loc theo ban ghi nam trong
                        // ParcelService. Phai dat TRUOC luat /residence/** tong quat.
                        .pathMatchers("/api/v1/residence/parcels", "/api/v1/residence/parcels/**")
                                .hasAnyRole("ADMIN", "MANAGER", "SECURITY", "RESIDENT")
```

- [ ] **Step 4: Chạy test, xác nhận qua**

Run: `./mvnw -q -pl api-gateway -am test -Dtest=GatewayErrorTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: PASS, kể cả `guardStillBlockedFromResidentDirectory` có sẵn.

- [ ] **Step 5: Commit**

```bash
git add backend/api-gateway/src/main/java/vn/edu/srp/gateway/config/SecurityConfig.java \
  backend/api-gateway/src/test/java/vn/edu/srp/gateway/GatewayErrorTest.java
git commit -m "feat:[BE][Gateway] Mo /residence/parcels cho bao ve, cu dan, quan ly

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 6: Kiểm chứng đầu cuối qua gateway

**Files:** không sửa file nào. Nếu phát hiện lỗi, quay lại task tương ứng, viết test đỏ tái hiện lỗi trước rồi mới sửa.

**Interfaces:**
- Consumes: toàn bộ API của Task 4 và Task 5.

- [ ] **Step 1: Chạy toàn bộ build**

Run (trong `backend/`): `./mvnw -q verify`
Expected: BUILD SUCCESS.

- [ ] **Step 2: Dựng hệ thống**

Gọi skill `run-smart-apartment-platform` để dựng hạ tầng Docker, các dịch vụ Java và gateway. Lấy hai token theo hướng dẫn trong skill:
- SECURITY → `$TOKEN_BV`
- RESIDENT có hồ sơ cư dân ACTIVE, đã liên kết tài khoản → `$TOKEN_CD`

Đặt thêm `$GW` (gốc gateway) và `$SDT` (SĐT trong hồ sơ của cư dân đó).

- [ ] **Step 3: Đi trọn luồng**

```bash
# Bao ve tim theo SDT -> lay residentId
RID=$(curl -s "$GW/api/v1/residence/parcels/recipients?query=$SDT" -H "Authorization: Bearer $TOKEN_BV" | jq -r '.[0].residentId')
echo "$RID"                                                  # Expected: mot UUID

# Bao ve ghi nhan 3 kien
PID=$(curl -s -X POST "$GW/api/v1/residence/parcels" -H "Authorization: Bearer $TOKEN_BV" \
  -H 'Content-Type: application/json' -d "{\"residentId\":\"$RID\",\"quantity\":3,\"note\":\"Shopee\"}" | jq -r '.id')

# Cu dan thay thong bao va don WAITING
curl -s "$GW/api/v1/residence/resident/notifications" -H "Authorization: Bearer $TOKEN_CD" \
  | jq '[.[] | select(.type=="PARCEL_ARRIVED")][0].content'  # Expected: "Bạn có 3 kiện hàng tại chốt bảo vệ. ..."
curl -s "$GW/api/v1/residence/parcels?status=WAITING,REQUESTED" -H "Authorization: Bearer $TOKEN_CD" \
  | jq ".items[] | select(.id==\"$PID\") | .status"          # Expected: "WAITING"

# Cu dan khong goi duoc hand-over
curl -s -o /dev/null -w '%{http_code}\n' -X POST "$GW/api/v1/residence/parcels/$PID/hand-over" \
  -H "Authorization: Bearer $TOKEN_CD"                       # Expected: 403

# Cu dan xac nhan lay -> bao ve thay trong REQUESTED
curl -s -X POST "$GW/api/v1/residence/parcels/$PID/request-pickup" -H "Authorization: Bearer $TOKEN_CD" | jq -r '.status'   # Expected: REQUESTED
curl -s "$GW/api/v1/residence/parcels?status=REQUESTED" -H "Authorization: Bearer $TOKEN_BV" \
  | jq "[.items[] | select(.id==\"$PID\")] | length"         # Expected: 1

# Bao ve khong huy duoc don REQUESTED, giao duoc mot lan
curl -s -o /dev/null -w '%{http_code}\n' -X POST "$GW/api/v1/residence/parcels/$PID/cancel" -H "Authorization: Bearer $TOKEN_BV"     # Expected: 409
curl -s -X POST "$GW/api/v1/residence/parcels/$PID/hand-over" -H "Authorization: Bearer $TOKEN_BV" | jq -r '.status'                # Expected: PICKED_UP
curl -s -o /dev/null -w '%{http_code}\n' -X POST "$GW/api/v1/residence/parcels/$PID/hand-over" -H "Authorization: Bearer $TOKEN_BV"  # Expected: 409

# Cu dan thay o tab Da nhan
curl -s "$GW/api/v1/residence/parcels?status=PICKED_UP" -H "Authorization: Bearer $TOKEN_CD" \
  | jq ".items[] | select(.id==\"$PID\") | .status"          # Expected: "PICKED_UP"
```

Mọi dòng phải ra đúng `Expected`. Dòng nào lệch thì dừng lại, ghi kết quả thực tế, rồi sửa theo hướng dẫn ở mục **Files**.

- [ ] **Step 4: Báo cáo**

Ghi kết quả chạy (dán output) vào mô tả PR của lát 1. Không commit gì ở task này.
