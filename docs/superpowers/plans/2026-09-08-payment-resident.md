# Payment cho cư dân + nền tảng thanh toán an toàn — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Cư dân xem được khoản phí của căn hộ mình, thanh toán MoMo an toàn (không thể bị trừ tiền hai lần), và xem lịch sử giao dịch.

**Architecture:** Nối tài khoản đăng nhập với căn hộ bằng read model đồng bộ qua Kafka (`resident.events` → `billing.resident_read`), giống hệt `ApartmentRead` đang chạy. Chống trừ tiền hai lần bằng ba lớp: partial unique index ở DB, tái dùng đơn MoMo đang chờ, và `Idempotency-Key` tầng HTTP. Tách lời gọi HTTP ra MoMo khỏi transaction, và dùng khóa bi quan `SELECT ... FOR UPDATE` trên đường settle.

**Tech Stack:** Java 21, Spring Boot 3.5, Spring Data JPA, Flyway, Kafka (spring-kafka), PostgreSQL 17, JUnit 5 + Mockito + AssertJ, React 19 + TypeScript + Vite.

**Spec:** `docs/superpowers/specs/2026-09-08-payment-resident-design.md`

## Global Constraints

- JDK **đúng 21**. Không nâng, không hạ.
- Mọi thay đổi schema đi qua **Flyway migration mới**, không sửa file `V*.sql` đã tồn tại.
- Mã định danh trong code Java/SQL viết **không dấu** (`taoTuTaiKhoan`, `canHoCuaToi`); comment có dấu là được — theo đúng phong cách repo hiện tại.
- `OutboxRecorder.record()` là `@Transactional(propagation = MANDATORY)` — **bắt buộc** gọi bên trong transaction nghiệp vụ đang mở, gọi ngoài sẽ ném lỗi.
- Sự kiện chỉ gửi trường consumer thực sự cần, **không gửi cả bản ghi** (xem javadoc `ResidentEvent.tomTat`).
- Số tiền là `long`, đơn vị VND đầy đủ (không chia 1000).
- Test tích hợp chạy trên **Postgres thật**, không H2: `@DataJpaTest` + `@AutoConfigureTestDatabase(replace = Replace.NONE)` + `@DynamicPropertySource` đọc `TEST_DB_URL` / `TEST_DB_USER` / `TEST_DB_PASSWORD`.
- Lệnh test: `cd backend && ./mvnw -pl <module> test -Dtest=<TenTest>`.
- Sau khi sửa `common-lib` hoặc `common-web` phải chạy lại `.claude/skills/run-smart-apartment-platform/dev.sh up --rebuild`.
- Thứ tự khóa cố định ở mọi đường đi: **payment trước, invoice sau**. Khóa ngược thứ tự gây deadlock.

---

### Task 1: residence — cột `resident.user_id` và `userId` trong sự kiện

Nối bản ghi cư dân với tài khoản đăng nhập. `resident.events` **đã được phát sẵn** (`ResidentService` gọi `outbox.record(ResidentEvent.daTao(r))`), payload chỉ thiếu `userId`.

**Files:**
- Create: `backend/residence-service/src/main/resources/db/migration/V5__resident_user_link.sql`
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/Resident.java`
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/ResidentEvent.java`
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/ResidentService.java`
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/ResidentRepository.java`
- Test: `backend/residence-service/src/test/java/vn/edu/srp/residence/ResidentUserLinkTest.java`

**Interfaces:**
- Produces: `Resident.getUserId(): UUID`, `Resident.setUserId(UUID)`, `ResidentService.taoTuTaiKhoan(CreateResidentRequest req, UUID userId): ResidentResponse`, `ResidentRepository.findByUserId(UUID): Optional<Resident>`. Payload `resident.events` có thêm trường `userId` (chuỗi, có thể null).

- [ ] **Step 1: Viết test thất bại**

Tạo `backend/residence-service/src/test/java/vn/edu/srp/residence/ResidentUserLinkTest.java`:

```java
package vn.edu.srp.residence;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.residence.dto.CreateResidentRequest;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ResidentUserLinkTest {

    ResidentRepository residents = mock(ResidentRepository.class);
    ApartmentRepository apartments = mock(ApartmentRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);
    ResidentService service = new ResidentService(residents, apartments, outbox);
    ObjectMapper json = new ObjectMapper();

    CreateResidentRequest req() {
        return new CreateResidentRequest("Nguyen Van A", "A1", "A1-101", null,
                "a@srp.local", "012345678901", "MALE", "ACTIVE", LocalDate.now(), null);
    }

    @BeforeEach
    void setUp() {
        when(apartments.existsByCode("A1-101")).thenReturn(true);
        when(residents.existsByIdCard(any())).thenReturn(false);
        when(residents.save(any(Resident.class))).thenAnswer(a -> a.getArgument(0));
    }

    @Test
    @DisplayName("taoTuTaiKhoan gan userId vao ban ghi cu dan")
    void taoTuTaiKhoan_gan_userId() {
        UUID userId = UUID.randomUUID();

        service.taoTuTaiKhoan(req(), userId);

        ArgumentCaptor<Resident> captor = ArgumentCaptor.forClass(Resident.class);
        verify(residents).save(captor.capture());
        assertThat(captor.getValue().getUserId()).isEqualTo(userId);
    }

    @Test
    @DisplayName("payload resident.events mang userId de billing dung lam khoa")
    void su_kien_mang_userId() throws Exception {
        UUID userId = UUID.randomUUID();

        service.taoTuTaiKhoan(req(), userId);

        ArgumentCaptor<ResidentEvent> captor = ArgumentCaptor.forClass(ResidentEvent.class);
        verify(outbox).record(captor.capture());
        String payload = json.writeValueAsString(captor.getValue().data());
        assertThat(json.readTree(payload).path("userId").asText()).isEqualTo(userId.toString());
    }

    @Test
    @DisplayName("create() thuong khong co userId -> null, khong vo")
    void create_khong_userId() {
        service.create(req());

        ArgumentCaptor<Resident> captor = ArgumentCaptor.forClass(Resident.class);
        verify(residents).save(captor.capture());
        assertThat(captor.getValue().getUserId()).isNull();
    }
}
```

- [ ] **Step 2: Chạy test để xác nhận nó hỏng**

Run: `cd backend && ./mvnw -pl residence-service test -Dtest=ResidentUserLinkTest`
Expected: FAIL — biên dịch lỗi `cannot find symbol: method taoTuTaiKhoan` và `getUserId`.

- [ ] **Step 3: Viết migration**

Tạo `backend/residence-service/src/main/resources/db/migration/V5__resident_user_link.sql`:

```sql
-- Noi ban ghi cu dan voi tai khoan dang nhap ben identity-service.
-- UNIQUE: mot tai khoan chi gan duoc mot ho so cu dan. Chu nhieu can ho chua ho tro.
-- NULL duoc phep: ho so do quan tri tao tay chua co tai khoan tuong ung.
ALTER TABLE residence.resident ADD COLUMN user_id UUID;

CREATE UNIQUE INDEX idx_resident_user_id ON residence.resident (user_id)
    WHERE user_id IS NOT NULL;

-- Su kien identity hong (thieu CCCD / gioi tinh / ma can ho) truoc day bi vut im lang,
-- khien tai khoan khong bao gio co ho so cu dan ma khong ai biet. Ghi vao day de doi soat.
CREATE TABLE residence.identity_event_dlq (
    id          UUID PRIMARY KEY,
    payload     JSONB        NOT NULL,
    reason      VARCHAR(200) NOT NULL,
    received_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
```

- [ ] **Step 4: Thêm trường `userId` vào entity**

Trong `Resident.java`, thêm ngay sau trường `avatarUrl`:

```java
    /** Tai khoan dang nhap tuong ung ben identity-service. Null neu ho so tao tay. */
    @Column(name = "user_id")
    private UUID userId;
```

Thêm getter/setter cạnh các getter khác:

```java
    public UUID getUserId() { return userId; }
    void setUserId(UUID userId) { this.userId = userId; }
```

- [ ] **Step 5: Thêm `userId` vào payload sự kiện**

Trong `ResidentEvent.java`, sửa `tomTat` và `TomTat`, và sửa `daXoa` cho khớp số tham số:

```java
    private static Object tomTat(Resident r) {
        return new TomTat(r.getId().toString(), nullAnToan(r.getUserId()),
                r.getFullName(), r.getApartmentCode(), r.getStatus());
    }

    private static String nullAnToan(java.util.UUID v) { return v == null ? null : v.toString(); }

    private record TomTat(String residentId, String userId, String fullName,
                          String apartmentCode, String status) {}
```

Và trong `daXoa`, đổi lời gọi `new TomTat(...)`:

```java
    public static ResidentEvent daXoa(Resident r) {
        return new ResidentEvent(r.getId().toString(), "resident.deleted",
                new TomTat(r.getId().toString(), nullAnToan(r.getUserId()),
                        r.getFullName(), r.getApartmentCode(), "MOVED_OUT"));
    }
```

- [ ] **Step 6: Thêm `taoTuTaiKhoan` vào service**

Trong `ResidentService.java`, đổi `create` thành uỷ quyền và thêm phương thức mới:

```java
    @Transactional
    public ResidentResponse create(CreateResidentRequest req) {
        return taoTuTaiKhoan(req, null);
    }

    /**
     * Tao ho so cu dan tu su kien identity, gan luon userId de billing-service
     * tra duoc "can ho cua toi". userId null nghia la ho so do quan tri tao tay.
     */
    @Transactional
    public ResidentResponse taoTuTaiKhoan(CreateResidentRequest req, UUID userId) {
        kiemTraGioiTinh(req.gender());
        kiemTraTrangThai(req.status());
        kiemTraMaCanHo(req.apartmentCode());
        if (residents.existsByIdCard(req.idCard())) {
            throw new ApiException(HttpStatus.CONFLICT, "CCCD nay da co trong danh ba");
        }
        Resident r = new Resident(
                req.fullName(), req.block(), req.apartmentCode(),
                rongThanhNull(req.phone()), rongThanhNull(req.email()), req.idCard(),
                req.gender(), req.status(), req.joinDate(), rongThanhNull(req.avatarUrl()));
        r.setUserId(userId);
        r = residents.save(r);

        // Cung transaction voi INSERT o tren — diem cot loi cua Outbox Pattern (muc 5.5).
        outbox.record(ResidentEvent.daTao(r));
        return toResponse(r);
    }
```

- [ ] **Step 7: Thêm truy vấn theo `userId`**

Trong `ResidentRepository.java`, thêm:

```java
    Optional<Resident> findByUserId(UUID userId);
```

- [ ] **Step 8: Chạy test để xác nhận nó xanh**

Run: `cd backend && ./mvnw -pl residence-service test -Dtest=ResidentUserLinkTest`
Expected: PASS — 3 test.

- [ ] **Step 9: Chạy toàn bộ test residence để chắc không vỡ chỗ khác**

Run: `cd backend && ./mvnw -pl residence-service test`
Expected: PASS toàn bộ (`ResidentServiceTest` dùng `ResidentEvent` nên phải xanh lại).

- [ ] **Step 10: Commit**

```bash
git add backend/residence-service/src/main/resources/db/migration/V5__resident_user_link.sql \
        backend/residence-service/src/main/java/vn/edu/srp/residence/Resident.java \
        backend/residence-service/src/main/java/vn/edu/srp/residence/ResidentEvent.java \
        backend/residence-service/src/main/java/vn/edu/srp/residence/ResidentService.java \
        backend/residence-service/src/main/java/vn/edu/srp/residence/ResidentRepository.java \
        backend/residence-service/src/test/java/vn/edu/srp/residence/ResidentUserLinkTest.java
git commit -m "feat:[BE][Residence] Noi ho so cu dan voi tai khoan qua resident.user_id"
```

---

### Task 2: residence — gán `userId` khi nhận sự kiện identity, và dead-letter cho sự kiện hỏng

`IdentityEventListener.java:73` đang **comment** dòng `UUID.fromString(userIdStr)` nên `userId` bị vứt. Sự kiện thiếu trường bắt buộc bị `return` im lặng, khiến tài khoản do admin tạo không bao giờ có hồ sơ cư dân.

**Files:**
- Create: `backend/residence-service/src/main/java/vn/edu/srp/residence/IdentityEventDlq.java`
- Create: `backend/residence-service/src/main/java/vn/edu/srp/residence/IdentityEventDlqRepository.java`
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/IdentityEventListener.java`
- Test: `backend/residence-service/src/test/java/vn/edu/srp/residence/IdentityEventListenerTest.java`

**Interfaces:**
- Consumes: `ResidentService.taoTuTaiKhoan(CreateResidentRequest, UUID)` (Task 1).
- Produces: bảng `residence.identity_event_dlq` có bản ghi cho mỗi sự kiện hỏng.

- [ ] **Step 1: Viết test thất bại**

Tạo `backend/residence-service/src/test/java/vn/edu/srp/residence/IdentityEventListenerTest.java`:

```java
package vn.edu.srp.residence;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class IdentityEventListenerTest {

    ResidentService residentService = mock(ResidentService.class);
    IdentityEventDlqRepository dlq = mock(IdentityEventDlqRepository.class);
    IdentityEventListener listener =
            new IdentityEventListener(new ObjectMapper(), residentService, dlq);

    String suKien(String userId, String idCard, String gender, String apartmentCode) {
        return """
               {"eventType":"UserRegisteredEvent","userId":"%s","fullName":"Nguyen Van A",
                "idCard":%s,"apartmentCode":%s,"block":"A1","gender":%s,"email":"a@srp.local"}
               """.formatted(userId, trichDan(idCard), trichDan(apartmentCode), trichDan(gender));
    }

    static String trichDan(String v) { return v == null ? "null" : "\"" + v + "\""; }

    @Test
    @DisplayName("su kien du truong -> tao ho so cu dan kem userId")
    void su_kien_du_truong() {
        UUID userId = UUID.randomUUID();

        listener.handle(suKien(userId.toString(), "012345678901", "MALE", "A1-101"));

        verify(residentService).taoTuTaiKhoan(any(), eq(userId));
        verify(dlq, never()).save(any());
    }

    @Test
    @DisplayName("thieu CCCD -> khong tao ho so, ghi dead-letter thay vi vut im lang")
    void thieu_cccd_ghi_dlq() {
        listener.handle(suKien(UUID.randomUUID().toString(), null, "MALE", "A1-101"));

        verify(residentService, never()).taoTuTaiKhoan(any(), any());
        ArgumentCaptor<IdentityEventDlq> captor = ArgumentCaptor.forClass(IdentityEventDlq.class);
        verify(dlq).save(captor.capture());
        assertThat(captor.getValue().getLyDo()).contains("CCCD");
    }

    @Test
    @DisplayName("thieu ma can ho -> ghi dead-letter")
    void thieu_can_ho_ghi_dlq() {
        listener.handle(suKien(UUID.randomUUID().toString(), "012345678901", "MALE", null));

        verify(residentService, never()).taoTuTaiKhoan(any(), any());
        verify(dlq).save(any(IdentityEventDlq.class));
    }

    @Test
    @DisplayName("userId khong phai UUID -> ghi dead-letter, khong nem ra ngoai consumer")
    void userId_hong_ghi_dlq() {
        listener.handle(suKien("khong-phai-uuid", "012345678901", "MALE", "A1-101"));

        verify(residentService, never()).taoTuTaiKhoan(any(), any());
        verify(dlq).save(any(IdentityEventDlq.class));
    }
}
```

- [ ] **Step 2: Chạy test để xác nhận nó hỏng**

Run: `cd backend && ./mvnw -pl residence-service test -Dtest=IdentityEventListenerTest`
Expected: FAIL — `cannot find symbol: class IdentityEventDlqRepository`.

- [ ] **Step 3: Tạo entity dead-letter**

Tạo `backend/residence-service/src/main/java/vn/edu/srp/residence/IdentityEventDlq.java`:

```java
package vn.edu.srp.residence;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

/** Su kien identity khong xu ly duoc — giu lai de doi soat thay vi vut im lang. */
@Entity
@Table(name = "identity_event_dlq")
public class IdentityEventDlq {

    @Id private UUID id;
    @JdbcTypeCode(SqlTypes.JSON) @Column(nullable = false) private String payload;
    @Column(name = "reason", nullable = false) private String lyDo;
    @Column(name = "received_at", nullable = false) private Instant receivedAt = Instant.now();

    protected IdentityEventDlq() { }

    public IdentityEventDlq(String payload, String lyDo) {
        this.id = UUID.randomUUID();
        this.payload = payload;
        this.lyDo = lyDo;
    }

    public UUID getId() { return id; }
    public String getPayload() { return payload; }
    public String getLyDo() { return lyDo; }
    public Instant getReceivedAt() { return receivedAt; }
}
```

- [ ] **Step 4: Tạo repository**

Tạo `backend/residence-service/src/main/java/vn/edu/srp/residence/IdentityEventDlqRepository.java`:

```java
package vn.edu.srp.residence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface IdentityEventDlqRepository extends JpaRepository<IdentityEventDlq, UUID> {
}
```

- [ ] **Step 5: Viết lại listener**

Thay toàn bộ nội dung `backend/residence-service/src/main/java/vn/edu/srp/residence/IdentityEventListener.java`:

```java
package vn.edu.srp.residence;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import vn.edu.srp.common.event.Topics;
import vn.edu.srp.residence.dto.CreateResidentRequest;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Lang nghe su kien tu identity-service de tu dong tao ho so Resident.
 *
 * <p>Su kien thieu truong bat buoc KHONG duoc vut im lang: tai khoan se khong bao gio
 * co ho so cu dan, va nguoi do dang nhap vao chi thay man hinh trong. Ghi vao
 * identity_event_dlq de doi soat.
 */
@Component
public class IdentityEventListener {

    private static final Logger log = LoggerFactory.getLogger(IdentityEventListener.class);

    private final ObjectMapper objectMapper;
    private final ResidentService residentService;
    private final IdentityEventDlqRepository dlq;

    public IdentityEventListener(ObjectMapper objectMapper, ResidentService residentService,
                                 IdentityEventDlqRepository dlq) {
        this.objectMapper = objectMapper;
        this.residentService = residentService;
        this.dlq = dlq;
    }

    @KafkaListener(topics = Topics.IDENTITY_EVENTS, groupId = "residence-service")
    public void handle(String payload) {
        try {
            JsonNode node = objectMapper.readTree(payload);
            if (!"UserRegisteredEvent".equals(node.path("eventType").asText())) return;

            String userIdStr = nonBlank(node.path("userId").asText(null));
            String fullName = node.path("fullName").asText(null);
            String idCard = nonBlank(node.path("idCard").asText(null));
            String apartmentCode = nonBlank(node.path("apartmentCode").asText(null));
            String block = nonBlank(node.path("block").asText(null));
            String gender = nonBlank(node.path("gender").asText(null));
            String email = nonBlank(node.path("email").asText(null));

            if (idCard == null) { boQua(payload, "thieu CCCD"); return; }
            if (gender == null) { boQua(payload, "thieu gioi tinh"); return; }
            if (apartmentCode == null) { boQua(payload, "thieu ma can ho"); return; }

            UUID userId;
            try {
                userId = UUID.fromString(userIdStr);
            } catch (IllegalArgumentException | NullPointerException e) {
                boQua(payload, "userId khong phai UUID hop le");
                return;
            }

            CreateResidentRequest req = new CreateResidentRequest(
                    fullName, block != null ? block : "", apartmentCode,
                    null, email, idCard, gender, "ACTIVE", LocalDate.now(), null);

            residentService.taoTuTaiKhoan(req, userId);
            log.info("Da tao ho so cu dan cho tai khoan {}", userId);
        } catch (Exception e) {
            // Khong nem tiep: mot message hong khong duoc chan ca consumer group.
            log.error("identity.events khong xu ly duoc: {}", payload, e);
            boQua(payload, "loi xu ly: " + e.getClass().getSimpleName());
        }
    }

    private void boQua(String payload, String lyDo) {
        log.warn("Bo qua su kien identity ({}): {}", lyDo, payload);
        dlq.save(new IdentityEventDlq(payload, lyDo));
    }

    /** Tra ve null neu chuoi rong, khoang trang, hoac la chuoi "null" tu Jackson. */
    private static String nonBlank(String s) {
        if (s == null || s.isBlank() || "null".equalsIgnoreCase(s)) return null;
        return s;
    }
}
```

- [ ] **Step 6: Chạy test để xác nhận nó xanh**

Run: `cd backend && ./mvnw -pl residence-service test -Dtest=IdentityEventListenerTest`
Expected: PASS — 4 test.

- [ ] **Step 7: Commit**

```bash
git add backend/residence-service/src/main/java/vn/edu/srp/residence/IdentityEventDlq.java \
        backend/residence-service/src/main/java/vn/edu/srp/residence/IdentityEventDlqRepository.java \
        backend/residence-service/src/main/java/vn/edu/srp/residence/IdentityEventListener.java \
        backend/residence-service/src/test/java/vn/edu/srp/residence/IdentityEventListenerTest.java
git commit -m "fix:[BE][Residence] Gan userId khi tao ho so tu identity.events, su kien hong vao DLQ"
```

---

### Task 3: billing — read model `resident_read` và chốt `canHoCuaToi`

Billing tự trả lời "căn hộ của tôi" mà không gọi chéo residence lúc chạy.

**Files:**
- Create: `backend/billing-service/src/main/resources/db/migration/V3__resident_read.sql`
- Create: `backend/billing-service/src/main/java/vn/edu/srp/billing/ResidentRead.java`
- Create: `backend/billing-service/src/main/java/vn/edu/srp/billing/ResidentReadRepository.java`
- Create: `backend/billing-service/src/main/java/vn/edu/srp/billing/ResidentEventListener.java`
- Create: `backend/billing-service/src/main/java/vn/edu/srp/billing/CuDanService.java`
- Test: `backend/billing-service/src/test/java/vn/edu/srp/billing/ResidentEventListenerTest.java`
- Test: `backend/billing-service/src/test/java/vn/edu/srp/billing/CuDanServiceTest.java`

**Interfaces:**
- Consumes: payload `resident.events` có `residentId`, `userId`, `fullName`, `apartmentCode`, `status` (Task 1).
- Produces: `CuDanService.canHoCuaToi(String userId): String` — trả mã căn hộ, ném `ApiException(403)` nếu không có bản ghi. `ResidentReadRepository.findById(UUID userId): Optional<ResidentRead>`.

- [ ] **Step 1: Viết test thất bại**

Tạo `backend/billing-service/src/test/java/vn/edu/srp/billing/ResidentEventListenerTest.java`:

```java
package vn.edu.srp.billing;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ResidentEventListenerTest {

    ResidentReadRepository repo = mock(ResidentReadRepository.class);
    ResidentEventListener listener = new ResidentEventListener(repo, new ObjectMapper());

    String suKien(String eventType, String userId, String apartmentCode, String status) {
        return """
               {"eventType":"%s","data":{"residentId":"%s","userId":%s,
                "fullName":"Nguyen Van A","apartmentCode":"%s","status":"%s"}}
               """.formatted(eventType, UUID.randomUUID(), userId == null ? "null" : "\"" + userId + "\"",
                             apartmentCode, status);
    }

    @Test
    @DisplayName("resident.registered -> luu ban doc cuc bo")
    void dang_ky_thi_luu() {
        UUID userId = UUID.randomUUID();
        when(repo.findById(userId)).thenReturn(Optional.empty());

        listener.onMessage(suKien("resident.registered", userId.toString(), "A1-101", "ACTIVE"));

        ArgumentCaptor<ResidentRead> captor = ArgumentCaptor.forClass(ResidentRead.class);
        verify(repo).save(captor.capture());
        assertThat(captor.getValue().getApartmentCode()).isEqualTo("A1-101");
        assertThat(captor.getValue().getUserId()).isEqualTo(userId);
    }

    @Test
    @DisplayName("resident.updated doi can ho -> cap nhat ban ghi da co")
    void doi_can_ho_thi_cap_nhat() {
        UUID userId = UUID.randomUUID();
        ResidentRead cu = new ResidentRead(userId, UUID.randomUUID(), "A1-101", "Nguyen Van A", "ACTIVE");
        when(repo.findById(userId)).thenReturn(Optional.of(cu));

        listener.onMessage(suKien("resident.updated", userId.toString(), "B2-202", "ACTIVE"));

        assertThat(cu.getApartmentCode()).isEqualTo("B2-202");
        verify(repo).save(cu);
    }

    @Test
    @DisplayName("resident.deleted -> xoa ban doc cuc bo")
    void xoa_thi_xoa() {
        UUID userId = UUID.randomUUID();

        listener.onMessage(suKien("resident.deleted", userId.toString(), "A1-101", "MOVED_OUT"));

        verify(repo).deleteById(userId);
        verify(repo, never()).save(any());
    }

    @Test
    @DisplayName("su kien khong co userId (ho so tao tay) -> bo qua, khong vo consumer")
    void khong_co_userId_thi_bo_qua() {
        listener.onMessage(suKien("resident.registered", null, "A1-101", "ACTIVE"));

        verify(repo, never()).save(any());
        verify(repo, never()).deleteById(any());
    }

    @Test
    @DisplayName("message rac -> nuot loi, khong nem ra chan consumer group")
    void message_rac_khong_nem() {
        listener.onMessage("{khong-phai-json");

        verify(repo, never()).save(any());
    }
}
```

Tạo `backend/billing-service/src/test/java/vn/edu/srp/billing/CuDanServiceTest.java`:

```java
package vn.edu.srp.billing;

import org.junit.jupiter.api.*;
import org.springframework.http.HttpStatus;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class CuDanServiceTest {

    ResidentReadRepository repo = mock(ResidentReadRepository.class);
    CuDanService service = new CuDanService(repo);

    @Test
    @DisplayName("co ban ghi -> tra ma can ho")
    void co_ban_ghi() {
        UUID userId = UUID.randomUUID();
        when(repo.findById(userId)).thenReturn(Optional.of(
                new ResidentRead(userId, UUID.randomUUID(), "A1-101", "Nguyen Van A", "ACTIVE")));

        assertThat(service.canHoCuaToi(userId.toString())).isEqualTo("A1-101");
    }

    @Test
    @DisplayName("chua co ho so cu dan -> 403 kem thong bao ro rang")
    void chua_co_ho_so() {
        when(repo.findById(any(UUID.class))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.canHoCuaToi(UUID.randomUUID().toString()))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    @DisplayName("header X-User-Id rong -> 403, khong ne UUID parse loi")
    void header_rong() {
        assertThatThrownBy(() -> service.canHoCuaToi(null))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }
}
```

- [ ] **Step 2: Chạy test để xác nhận nó hỏng**

Run: `cd backend && ./mvnw -pl billing-service test -Dtest=ResidentEventListenerTest,CuDanServiceTest`
Expected: FAIL — `cannot find symbol: class ResidentRead`.

- [ ] **Step 3: Viết migration**

Tạo `backend/billing-service/src/main/resources/db/migration/V3__resident_read.sql`:

```sql
-- Ban doc cuc bo cua danh ba cu dan, dong bo qua resident.events (CQRS-lite, giong
-- apartment_read). Khoa chinh la user_id vi cau hoi duy nhat can tra loi la
-- "tai khoan dang dang nhap thuoc can ho nao".
CREATE TABLE billing.resident_read (
    user_id        UUID PRIMARY KEY,
    resident_id    UUID         NOT NULL,
    apartment_code VARCHAR(20)  NOT NULL,
    full_name      VARCHAR(100),
    status         VARCHAR(20)  NOT NULL,
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_resident_read_apartment ON billing.resident_read (apartment_code);
```

- [ ] **Step 4: Tạo entity**

Tạo `backend/billing-service/src/main/java/vn/edu/srp/billing/ResidentRead.java`:

```java
package vn.edu.srp.billing;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

/** Ban doc cuc bo: tai khoan dang nhap -> can ho. Dong bo tu resident.events. */
@Entity
@Table(name = "resident_read")
public class ResidentRead {

    @Id @Column(name = "user_id") private UUID userId;
    @Column(name = "resident_id", nullable = false) private UUID residentId;
    @Column(name = "apartment_code", nullable = false) private String apartmentCode;
    @Column(name = "full_name") private String fullName;
    @Column(nullable = false) private String status;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt = Instant.now();

    protected ResidentRead() { }

    public ResidentRead(UUID userId, UUID residentId, String apartmentCode, String fullName, String status) {
        this.userId = userId; this.residentId = residentId;
        this.apartmentCode = apartmentCode; this.fullName = fullName; this.status = status;
    }

    public UUID getUserId() { return userId; }
    public UUID getResidentId() { return residentId; }
    public String getApartmentCode() { return apartmentCode; }
    public String getFullName() { return fullName; }
    public String getStatus() { return status; }

    public void apply(UUID residentId, String apartmentCode, String fullName, String status) {
        this.residentId = residentId; this.apartmentCode = apartmentCode;
        this.fullName = fullName; this.status = status; this.updatedAt = Instant.now();
    }
}
```

- [ ] **Step 5: Tạo repository**

Tạo `backend/billing-service/src/main/java/vn/edu/srp/billing/ResidentReadRepository.java`:

```java
package vn.edu.srp.billing;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ResidentReadRepository extends JpaRepository<ResidentRead, UUID> {
}
```

- [ ] **Step 6: Tạo listener**

Tạo `backend/billing-service/src/main/java/vn/edu/srp/billing/ResidentEventListener.java`:

```java
package vn.edu.srp.billing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.event.Topics;

import java.util.UUID;

/** Dung ban doc cuc bo tai khoan -> can ho tu resident.events. Cung khuon ApartmentEventListener. */
@Component
public class ResidentEventListener {

    private static final org.slf4j.Logger log =
            org.slf4j.LoggerFactory.getLogger(ResidentEventListener.class);

    private final ResidentReadRepository repo;
    private final ObjectMapper json;

    ResidentEventListener(ResidentReadRepository repo, ObjectMapper json) {
        this.repo = repo; this.json = json;
    }

    @KafkaListener(topics = Topics.RESIDENT_EVENTS, groupId = "billing-service")
    @Transactional
    public void onMessage(String message) {
        try {
            JsonNode root = json.readTree(message);
            JsonNode d = root.path("data");

            String userIdStr = d.path("userId").asText(null);
            // Ho so do quan tri tao tay khong co tai khoan gan kem — khong co gi de tra cuu.
            if (userIdStr == null || userIdStr.isBlank() || "null".equalsIgnoreCase(userIdStr)) return;
            UUID userId = UUID.fromString(userIdStr);

            if (root.path("eventType").asText("").endsWith("deleted")) {
                repo.deleteById(userId);
                return;
            }

            UUID residentId = UUID.fromString(d.path("residentId").asText());
            String apartmentCode = d.path("apartmentCode").asText();
            String fullName = d.path("fullName").asText(null);
            String status = d.path("status").asText("ACTIVE");

            ResidentRead r = repo.findById(userId).orElse(null);
            if (r == null) {
                repo.save(new ResidentRead(userId, residentId, apartmentCode, fullName, status));
            } else {
                r.apply(residentId, apartmentCode, fullName, status);
                repo.save(r);
            }
        } catch (Exception e) {
            // Mot message hong khong duoc chan ca consumer group.
            log.error("resident.events khong xu ly duoc, bo qua: {}", message, e);
        }
    }
}
```

- [ ] **Step 7: Tạo chốt quyền `CuDanService`**

Tạo `backend/billing-service/src/main/java/vn/edu/srp/billing/CuDanService.java`:

```java
package vn.edu.srp.billing;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Chot duy nhat tra loi "can ho cua toi".
 *
 * <p>MOI duong /toi phai di qua day. Khong duoc noi quyen tren endpoint san co roi loc tay:
 * chi can mot lan quen goi ham loc la cu dan xem duoc hoa don ca toa nha.
 */
@Service
public class CuDanService {

    private final ResidentReadRepository residents;

    CuDanService(ResidentReadRepository residents) { this.residents = residents; }

    @Transactional(readOnly = true)
    public String canHoCuaToi(String userIdHeader) {
        UUID userId;
        try {
            userId = UUID.fromString(userIdHeader);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new ApiException(HttpStatus.FORBIDDEN, "khong xac dinh duoc tai khoan");
        }
        return residents.findById(userId)
                .map(ResidentRead::getApartmentCode)
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN,
                        "tai khoan chua duoc gan ho so cu dan"));
    }
}
```

- [ ] **Step 8: Chạy test để xác nhận nó xanh**

Run: `cd backend && ./mvnw -pl billing-service test -Dtest=ResidentEventListenerTest,CuDanServiceTest`
Expected: PASS — 8 test.

- [ ] **Step 9: Commit**

```bash
git add backend/billing-service/src/main/resources/db/migration/V3__resident_read.sql \
        backend/billing-service/src/main/java/vn/edu/srp/billing/ResidentRead.java \
        backend/billing-service/src/main/java/vn/edu/srp/billing/ResidentReadRepository.java \
        backend/billing-service/src/main/java/vn/edu/srp/billing/ResidentEventListener.java \
        backend/billing-service/src/main/java/vn/edu/srp/billing/CuDanService.java \
        backend/billing-service/src/test/java/vn/edu/srp/billing/ResidentEventListenerTest.java \
        backend/billing-service/src/test/java/vn/edu/srp/billing/CuDanServiceTest.java
git commit -m "feat:[BE][Billing] Ban doc resident_read tu resident.events + chot canHoCuaToi"
```

---

### Task 4: billing — danh mục `fee_type` và phân loại dòng khoản phí

Cây chức năng 3.1 đòi "Phân loại khoản phí" (quản lý / gửi xe / điện / nước / dịch vụ / khác). `invoice_item` hiện chỉ có `name` dạng chuỗi tự do.

**Files:**
- Create: `backend/billing-service/src/main/resources/db/migration/V4__fee_type.sql`
- Create: `backend/billing-service/src/main/java/vn/edu/srp/billing/FeeType.java`
- Create: `backend/billing-service/src/main/java/vn/edu/srp/billing/FeeTypeRepository.java`
- Modify: `backend/billing-service/src/main/java/vn/edu/srp/billing/InvoiceItem.java`
- Modify: `backend/billing-service/src/main/java/vn/edu/srp/billing/dto/ItemRequest.java`
- Modify: `backend/billing-service/src/main/java/vn/edu/srp/billing/dto/InvoiceItemResponse.java`
- Modify: `backend/billing-service/src/main/java/vn/edu/srp/billing/InvoiceService.java`
- Test: `backend/billing-service/src/test/java/vn/edu/srp/billing/FeeTypeTest.java`

**Interfaces:**
- Produces: `InvoiceItem(String name, long amount, short sortOrder, String feeTypeCode)`, `InvoiceItem.getFeeTypeCode(): String`. `ItemRequest(String name, long amount, String feeTypeCode)`. `InvoiceItemResponse(UUID id, String name, long amount, String feeTypeCode)`. Mã loại phí hợp lệ: `MANAGEMENT`, `PARKING`, `ELECTRIC`, `WATER`, `SERVICE`, `OTHER`.

- [ ] **Step 1: Viết test thất bại**

Tạo `backend/billing-service/src/test/java/vn/edu/srp/billing/FeeTypeTest.java`:

```java
package vn.edu.srp.billing;

import org.junit.jupiter.api.*;
import org.springframework.http.HttpStatus;
import vn.edu.srp.billing.dto.CreateInvoiceRequest;
import vn.edu.srp.billing.dto.ItemRequest;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class FeeTypeTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    ApartmentReadRepository apartments = mock(ApartmentReadRepository.class);
    FeeTypeRepository feeTypes = mock(FeeTypeRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);
    InvoiceService service = new InvoiceService(invoices, payments, apartments, feeTypes, outbox);

    @BeforeEach
    void setUp() {
        when(apartments.findById("A1-101")).thenReturn(Optional.of(
                new ApartmentRead("A1-101", "A1", 500_000, "OCCUPIED")));
        when(invoices.existsByApartmentCodeAndPeriod(any(), any())).thenReturn(false);
        when(invoices.save(any(Invoice.class))).thenAnswer(a -> a.getArgument(0));
        when(payments.findByInvoiceIdAndStatus(any(), any())).thenReturn(List.of());
        when(feeTypes.existsByCodeAndActiveTrue(any())).thenReturn(true);
    }

    CreateInvoiceRequest req(String feeTypeCode) {
        return new CreateInvoiceRequest("A1-101", "2026-09", LocalDate.now().plusDays(15),
                List.of(new ItemRequest("Phi quan ly", 500_000, feeTypeCode)), null);
    }

    @Test
    @DisplayName("tao hoa don giu lai ma loai phi tren tung dong")
    void giu_ma_loai_phi() {
        var res = service.create(req("MANAGEMENT"));

        assertThat(res.items()).hasSize(1);
        assertThat(res.items().get(0).feeTypeCode()).isEqualTo("MANAGEMENT");
    }

    @Test
    @DisplayName("loai phi khong ton tai hoac da vo hieu hoa -> 400")
    void loai_phi_la_thi_400() {
        when(feeTypes.existsByCodeAndActiveTrue("KHONG_CO")).thenReturn(false);

        assertThatThrownBy(() -> service.create(req("KHONG_CO")))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

        verify(invoices, never()).save(any());
    }

    @Test
    @DisplayName("generate() gan loai MANAGEMENT cho dong sinh tu monthly_fee")
    void generate_gan_management() {
        when(apartments.findByStatus("OCCUPIED")).thenReturn(List.of(
                new ApartmentRead("A1-101", "A1", 500_000, "OCCUPIED")));

        service.generate("2026-09");

        var captor = org.mockito.ArgumentCaptor.forClass(Invoice.class);
        verify(invoices).save(captor.capture());
        assertThat(captor.getValue().getItems().get(0).getFeeTypeCode()).isEqualTo("MANAGEMENT");
    }
}
```

- [ ] **Step 2: Chạy test để xác nhận nó hỏng**

Run: `cd backend && ./mvnw -pl billing-service test -Dtest=FeeTypeTest`
Expected: FAIL — `cannot find symbol: class FeeTypeRepository`.

- [ ] **Step 3: Viết migration**

Tạo `backend/billing-service/src/main/resources/db/migration/V4__fee_type.sql`:

```sql
-- Danh muc loai phi. Xoa mem bang `active` chu KHONG DELETE: hoa don cu con tham chieu.
CREATE TABLE billing.fee_type (
    code       VARCHAR(30)  PRIMARY KEY,
    name       VARCHAR(100) NOT NULL,
    unit       VARCHAR(20)  NOT NULL,
    unit_price BIGINT       NOT NULL DEFAULT 0 CHECK (unit_price >= 0),
    active     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

INSERT INTO billing.fee_type (code, name, unit, unit_price) VALUES
    ('MANAGEMENT', 'Phi quan ly', 'thang', 0),
    ('PARKING',    'Phi gui xe',  'xe',    0),
    ('ELECTRIC',   'Phi dien',    'kWh',   0),
    ('WATER',      'Phi nuoc',    'm3',    0),
    ('SERVICE',    'Phi dich vu', 'thang', 0),
    ('OTHER',      'Phi khac',    'lan',   0);

ALTER TABLE billing.invoice_item
    ADD COLUMN fee_type_code VARCHAR(30) REFERENCES billing.fee_type(code);

-- Du lieu cu chua phan loai: gan OTHER de khong co dong nao khong loai.
UPDATE billing.invoice_item SET fee_type_code = 'OTHER' WHERE fee_type_code IS NULL;
ALTER TABLE billing.invoice_item ALTER COLUMN fee_type_code SET NOT NULL;
```

- [ ] **Step 4: Tạo entity và repository**

Tạo `backend/billing-service/src/main/java/vn/edu/srp/billing/FeeType.java`:

```java
package vn.edu.srp.billing;

import jakarta.persistence.*;

import java.time.Instant;

/** Danh muc loai phi (muc 4.2 Fee Configuration). Man hinh quan ly thuoc spec D. */
@Entity
@Table(name = "fee_type")
public class FeeType {

    @Id private String code;
    @Column(nullable = false) private String name;
    @Column(nullable = false) private String unit;
    @Column(name = "unit_price", nullable = false) private long unitPrice;
    @Column(nullable = false) private boolean active = true;
    @Column(name = "created_at", nullable = false) private Instant createdAt = Instant.now();

    protected FeeType() { }

    public FeeType(String code, String name, String unit, long unitPrice) {
        this.code = code; this.name = name; this.unit = unit; this.unitPrice = unitPrice;
    }

    public String getCode() { return code; }
    public String getName() { return name; }
    public String getUnit() { return unit; }
    public long getUnitPrice() { return unitPrice; }
    public boolean isActive() { return active; }
}
```

Tạo `backend/billing-service/src/main/java/vn/edu/srp/billing/FeeTypeRepository.java`:

```java
package vn.edu.srp.billing;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FeeTypeRepository extends JpaRepository<FeeType, String> {
    boolean existsByCodeAndActiveTrue(String code);
    List<FeeType> findByActiveTrue();
}
```

- [ ] **Step 5: Thêm `feeTypeCode` vào `InvoiceItem`**

Trong `InvoiceItem.java`, thêm trường, sửa constructor, thêm getter:

```java
    @Column(name = "fee_type_code", nullable = false) private String feeTypeCode;

    InvoiceItem(String name, long amount, short sortOrder, String feeTypeCode) {
        this.id = UUID.randomUUID(); this.name = name; this.amount = amount;
        this.sortOrder = sortOrder; this.feeTypeCode = feeTypeCode;
    }

    public String getFeeTypeCode() { return feeTypeCode; }
```

Xoá constructor 3 tham số cũ — mọi lời gọi đều được sửa ở Step 6 và Step 7.

- [ ] **Step 6: Sửa DTO**

`backend/billing-service/src/main/java/vn/edu/srp/billing/dto/ItemRequest.java`:

```java
package vn.edu.srp.billing.dto;
import jakarta.validation.constraints.*;
public record ItemRequest(@NotBlank @Size(max = 100) String name,
                          @PositiveOrZero long amount,
                          @NotBlank @Size(max = 30) String feeTypeCode) { }
```

`backend/billing-service/src/main/java/vn/edu/srp/billing/dto/InvoiceItemResponse.java`:

```java
package vn.edu.srp.billing.dto;
import java.util.UUID;
public record InvoiceItemResponse(UUID id, String name, long amount, String feeTypeCode) { }
```

- [ ] **Step 7: Sửa `InvoiceService`**

Thêm `FeeTypeRepository` vào constructor (chèn trước `outbox`):

```java
    private final FeeTypeRepository feeTypes;

    InvoiceService(InvoiceRepository invoices, PaymentRepository payments,
                   ApartmentReadRepository apartments, FeeTypeRepository feeTypes,
                   OutboxRecorder outbox) {
        this.invoices = invoices; this.payments = payments;
        this.apartments = apartments; this.feeTypes = feeTypes; this.outbox = outbox;
    }
```

Sửa `napItems` để kiểm tra và truyền loại phí:

```java
    private void napItems(Invoice inv, List<ItemRequest> items) {
        List<InvoiceItem> ns = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            ItemRequest it = items.get(i);
            if (!feeTypes.existsByCodeAndActiveTrue(it.feeTypeCode())) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "loai phi khong hop le hoac da vo hieu hoa: " + it.feeTypeCode());
            }
            ns.add(new InvoiceItem(it.name(), it.amount(), (short) i, it.feeTypeCode()));
        }
        inv.replaceItems(ns);
    }
```

Sửa dòng sinh trong `generate`:

```java
            inv.replaceItems(List.of(new InvoiceItem("Phi quan ly", a.getMonthlyFee(), (short) 0, "MANAGEMENT")));
```

Sửa `toResponse` để trả loại phí:

```java
        var items = i.getItems().stream()
                .map(it -> new InvoiceItemResponse(it.getId(), it.getName(), it.getAmount(),
                        it.getFeeTypeCode())).toList();
```

- [ ] **Step 8: Sửa test cũ đang dùng constructor 3 tham số**

Trong `backend/billing-service/src/test/java/vn/edu/srp/billing/InvoicePersistenceTest.java`, sửa hai dòng `new InvoiceItem(...)`:

```java
        inv.replaceItems(List.of(
                new InvoiceItem("Phi quan ly", 800000, (short) 0, "MANAGEMENT"),
                new InvoiceItem("Phi gui xe", 120000, (short) 1, "PARKING")));
```

- [ ] **Step 9: Chạy toàn bộ test billing**

Run: `cd backend && ./mvnw -pl billing-service test`
Expected: PASS. Nếu `InvoiceServiceTest` / `InvoiceControllerTest` hỏng vì thiếu tham số constructor hoặc thiếu `feeTypeCode` trong `ItemRequest`, sửa chúng theo đúng chữ ký mới ở Step 6–7.

- [ ] **Step 10: Commit**

```bash
git add backend/billing-service/src/main/resources/db/migration/V4__fee_type.sql \
        backend/billing-service/src/main/java/vn/edu/srp/billing/FeeType.java \
        backend/billing-service/src/main/java/vn/edu/srp/billing/FeeTypeRepository.java \
        backend/billing-service/src/main/java/vn/edu/srp/billing/InvoiceItem.java \
        backend/billing-service/src/main/java/vn/edu/srp/billing/InvoiceService.java \
        backend/billing-service/src/main/java/vn/edu/srp/billing/dto/ \
        backend/billing-service/src/test/java/vn/edu/srp/billing/
git commit -m "feat:[BE][Billing] Danh muc fee_type + phan loai tung dong khoan phi"
```

---

### Task 5: billing — trạng thái `PROCESSING` và job tự chuyển `OVERDUE`

Cây 3.1 đòi 4 trạng thái: Chưa thanh toán / Đã thanh toán / Quá hạn / Đang xử lý. `CHECK` hiện chỉ có `UNPAID/PAID/OVERDUE/CANCELLED`, và không có gì tự chuyển sang `OVERDUE`.

**Files:**
- Create: `backend/billing-service/src/main/resources/db/migration/V5__invoice_processing.sql`
- Create: `backend/billing-service/src/main/java/vn/edu/srp/billing/QuaHanJob.java`
- Modify: `backend/billing-service/src/main/java/vn/edu/srp/billing/InvoiceRepository.java`
- Modify: `backend/billing-service/src/main/java/vn/edu/srp/billing/Invoice.java`
- Test: `backend/billing-service/src/test/java/vn/edu/srp/billing/QuaHanJobTest.java`

**Interfaces:**
- Produces: `Invoice.trangThaiKhiRoiXuLy(): String` — trả `OVERDUE` nếu `dueDate` đã qua, ngược lại `UNPAID`. `QuaHanJob.danhDauQuaHan(): int` — trả số hóa đơn vừa chuyển. `InvoiceRepository.findByStatusAndDueDateBefore(String, LocalDate): List<Invoice>`.

- [ ] **Step 1: Viết test thất bại**

Tạo `backend/billing-service/src/test/java/vn/edu/srp/billing/QuaHanJobTest.java`:

```java
package vn.edu.srp.billing;

import org.junit.jupiter.api.*;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class QuaHanJobTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);
    QuaHanJob job = new QuaHanJob(invoices, outbox);

    Invoice hoaDon(String status, LocalDate dueDate) {
        return new Invoice("INV-2026-0001", "A1-101", "2026-09", status,
                LocalDate.now().minusDays(30), dueDate, 500_000, null);
    }

    @Test
    @DisplayName("UNPAID va qua han -> OVERDUE + phat su kien")
    void unpaid_qua_han_thi_overdue() {
        Invoice inv = hoaDon("UNPAID", LocalDate.now().minusDays(1));
        when(invoices.findByStatusAndDueDateBefore(eq("UNPAID"), any())).thenReturn(List.of(inv));

        int soLuong = job.danhDauQuaHan();

        assertThat(soLuong).isEqualTo(1);
        assertThat(inv.getStatus()).isEqualTo("OVERDUE");
        verify(outbox).record(any(BillingEvent.class));
    }

    @Test
    @DisplayName("khong co hoa don qua han -> khong phat su kien nao")
    void khong_co_thi_khong_phat() {
        when(invoices.findByStatusAndDueDateBefore(eq("UNPAID"), any())).thenReturn(List.of());

        assertThat(job.danhDauQuaHan()).isZero();
        verify(outbox, never()).record(any());
    }

    @Test
    @DisplayName("roi PROCESSING: qua han thi ve OVERDUE, con han thi ve UNPAID")
    void tinh_lai_trang_thai_khi_roi_processing() {
        assertThat(hoaDon("PROCESSING", LocalDate.now().minusDays(1)).trangThaiKhiRoiXuLy())
                .isEqualTo("OVERDUE");
        assertThat(hoaDon("PROCESSING", LocalDate.now().plusDays(5)).trangThaiKhiRoiXuLy())
                .isEqualTo("UNPAID");
    }
}
```

- [ ] **Step 2: Chạy test để xác nhận nó hỏng**

Run: `cd backend && ./mvnw -pl billing-service test -Dtest=QuaHanJobTest`
Expected: FAIL — `cannot find symbol: class QuaHanJob`.

- [ ] **Step 3: Viết migration**

Tạo `backend/billing-service/src/main/resources/db/migration/V5__invoice_processing.sql`:

```sql
-- PROCESSING: da tao don MoMo va dang cho ket qua. Thieu trang thai nay thi giao dien
-- khong phan biet duoc "chua tra" voi "dang cho cong thanh toan tra loi".
ALTER TABLE billing.invoice DROP CONSTRAINT invoice_status_hop_le;
ALTER TABLE billing.invoice ADD CONSTRAINT invoice_status_hop_le
    CHECK (status IN ('UNPAID','PROCESSING','PAID','OVERDUE','CANCELLED'));

CREATE INDEX idx_invoice_status_due ON billing.invoice (status, due_date);
```

- [ ] **Step 4: Thêm `trangThaiKhiRoiXuLy` vào entity**

Trong `Invoice.java`, thêm cạnh các getter:

```java
    /**
     * Trang thai khi roi PROCESSING. Tinh LAI tu due_date chu khong nho trang thai cu:
     * tranh phai them cot, va tranh hoa don da qua han quay ve UNPAID.
     */
    public String trangThaiKhiRoiXuLy() {
        return dueDate.isBefore(LocalDate.now()) ? "OVERDUE" : "UNPAID";
    }
```

- [ ] **Step 5: Thêm truy vấn**

Trong `InvoiceRepository.java`, thêm:

```java
    java.util.List<Invoice> findByStatusAndDueDateBefore(String status, java.time.LocalDate ngay);
```

- [ ] **Step 6: Tạo job**

Tạo `backend/billing-service/src/main/java/vn/edu/srp/billing/QuaHanJob.java`:

```java
package vn.edu.srp.billing;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.List;

/**
 * Chuyen hoa don UNPAID da qua han sang OVERDUE.
 *
 * <p>@EnableScheduling da bat san o BillingServiceApplication cho OutboxPublisher —
 * khong can them cau hinh.
 */
@Component
public class QuaHanJob {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(QuaHanJob.class);

    private final InvoiceRepository invoices;
    private final OutboxRecorder outbox;

    QuaHanJob(InvoiceRepository invoices, OutboxRecorder outbox) {
        this.invoices = invoices; this.outbox = outbox;
    }

    @Scheduled(cron = "${srp.billing.overdue-cron:0 0 1 * * *}")
    @Transactional
    public int danhDauQuaHan() {
        List<Invoice> quaHan = invoices.findByStatusAndDueDateBefore("UNPAID", LocalDate.now());
        for (Invoice inv : quaHan) {
            inv.setStatus("OVERDUE");
            outbox.record(BillingEvent.overdue(inv));
        }
        if (!quaHan.isEmpty()) log.info("Da danh dau {} hoa don qua han", quaHan.size());
        return quaHan.size();
    }
}
```

- [ ] **Step 7: Chạy test để xác nhận nó xanh**

Run: `cd backend && ./mvnw -pl billing-service test -Dtest=QuaHanJobTest`
Expected: PASS — 3 test.

- [ ] **Step 8: Commit**

```bash
git add backend/billing-service/src/main/resources/db/migration/V5__invoice_processing.sql \
        backend/billing-service/src/main/java/vn/edu/srp/billing/QuaHanJob.java \
        backend/billing-service/src/main/java/vn/edu/srp/billing/Invoice.java \
        backend/billing-service/src/main/java/vn/edu/srp/billing/InvoiceRepository.java \
        backend/billing-service/src/test/java/vn/edu/srp/billing/QuaHanJobTest.java
git commit -m "feat:[BE][Billing] Trang thai PROCESSING + job tu chuyen OVERDUE"
```

---

### Task 6: billing — chống tạo hai đơn MoMo cho một hóa đơn (lỗi 1 và 2)

Đây là **task quan trọng nhất**: nó bịt đúng lỗi trừ tiền hai lần. Hai thay đổi đi kèm nhau — partial unique index + tái dùng đơn đang chờ, và tách lời gọi HTTP ra khỏi transaction.

**Files:**
- Create: `backend/billing-service/src/main/resources/db/migration/V6__payment_idempotency.sql`
- Modify: `backend/billing-service/src/main/java/vn/edu/srp/billing/Payment.java`
- Modify: `backend/billing-service/src/main/java/vn/edu/srp/billing/PaymentRepository.java`
- Modify: `backend/billing-service/src/main/java/vn/edu/srp/billing/PaymentService.java`
- Test: `backend/billing-service/src/test/java/vn/edu/srp/billing/MoMoIdempotencyTest.java`
- Test: `backend/billing-service/src/test/java/vn/edu/srp/billing/PaymentConcurrencyTest.java`

**Interfaces:**
- Consumes: `Invoice.trangThaiKhiRoiXuLy()` (Task 5).
- Produces: `Payment.getPayUrl(): String`, `Payment.getExpiresAt(): Instant`, `Payment.setPayUrl(String)`, `Payment.setExpiresAt(Instant)`. `PaymentRepository.findPendingMoMo(UUID invoiceId): Optional<Payment>`. `PaymentService.startMoMo(UUID invoiceId): PayResponse` giữ nguyên chữ ký nhưng nay idempotent.

- [ ] **Step 1: Viết test thất bại (đơn luồng)**

Tạo `backend/billing-service/src/test/java/vn/edu/srp/billing/MoMoIdempotencyTest.java`:

```java
package vn.edu.srp.billing;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import vn.edu.srp.billing.payment.PaymentGateway;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MoMoIdempotencyTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);
    PaymentGateway momo = mock(PaymentGateway.class);
    PaymentService service = new PaymentService(invoices, payments, outbox, momo, new ObjectMapper());

    Invoice inv;

    @BeforeEach
    void setUp() {
        inv = new Invoice("INV-2026-0001", "A1-101", "2026-09", "UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(15), 500_000, null);
        when(invoices.findById(inv.getId())).thenReturn(Optional.of(inv));
        when(payments.save(any(Payment.class))).thenAnswer(a -> a.getArgument(0));
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenReturn(new PaymentGateway.CreateResult("https://momo.vn/pay/abc", "{}"));
    }

    @Test
    @DisplayName("F5: goi startMoMo lan hai tra lai payUrl cu, KHONG goi MoMo lan hai")
    void goi_lan_hai_tai_dung_don_cu() {
        when(payments.findPendingMoMo(inv.getId())).thenReturn(Optional.empty());
        var lan1 = service.startMoMo(inv.getId());

        Payment dangCho = new Payment(inv.getId(), 500_000, "MOMO", "PENDING", "ORD-cu");
        dangCho.setPayUrl("https://momo.vn/pay/abc");
        dangCho.setExpiresAt(Instant.now().plusSeconds(600));
        when(payments.findPendingMoMo(inv.getId())).thenReturn(Optional.of(dangCho));

        var lan2 = service.startMoMo(inv.getId());

        assertThat(lan2.payUrl()).isEqualTo(lan1.payUrl());
        verify(momo, times(1)).createPayment(anyString(), anyLong(), anyString());
    }

    @Test
    @DisplayName("don cu HET HAN -> hoi lai trang thai that o MoMo truoc khi tao don moi")
    void don_het_han_hoi_lai_truoc() {
        Payment hetHan = new Payment(inv.getId(), 500_000, "MOMO", "PENDING", "ORD-cu");
        hetHan.setPayUrl("https://momo.vn/pay/cu");
        hetHan.setExpiresAt(Instant.now().minusSeconds(60));
        when(payments.findPendingMoMo(inv.getId())).thenReturn(Optional.of(hetHan));
        when(momo.queryStatus("ORD-cu"))
                .thenReturn(new PaymentGateway.MoMoResult(true, 1006, null, 500_000, "{}"));

        service.startMoMo(inv.getId());

        verify(momo).queryStatus("ORD-cu");
        verify(momo).createPayment(anyString(), anyLong(), anyString());
    }

    @Test
    @DisplayName("don cu het han nhung khach DA TRA -> khong tao don moi, khong trong tien hai lan")
    void don_het_han_nhung_da_tra() {
        Payment hetHan = new Payment(inv.getId(), 500_000, "MOMO", "PENDING", "ORD-cu");
        hetHan.setExpiresAt(Instant.now().minusSeconds(60));
        when(payments.findPendingMoMo(inv.getId())).thenReturn(Optional.of(hetHan));
        when(payments.findByOurOrderId("ORD-cu")).thenReturn(Optional.of(hetHan));
        when(momo.queryStatus("ORD-cu"))
                .thenReturn(new PaymentGateway.MoMoResult(true, 0, "TXN-1", 500_000, "{}"));
        when(payments.findByInvoiceIdAndStatus(inv.getId(), "SUCCEEDED"))
                .thenReturn(java.util.List.of(hetHan));

        assertThatThrownByTraDu(() -> service.startMoMo(inv.getId()));

        verify(momo, never()).createPayment(anyString(), anyLong(), anyString());
    }

    static void assertThatThrownByTraDu(org.assertj.core.api.ThrowableAssert.ThrowingCallable c) {
        org.assertj.core.api.Assertions.assertThatThrownBy(c)
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus())
                        .isEqualTo(org.springframework.http.HttpStatus.CONFLICT));
    }

    @Test
    @DisplayName("MoMo timeout khi tao don -> ban ghi payment VAN CON de IPN ve sau con khop")
    void momo_timeout_van_giu_payment() {
        when(payments.findPendingMoMo(inv.getId())).thenReturn(Optional.empty());
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenThrow(new RuntimeException("timeout"));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.startMoMo(inv.getId()))
                .isInstanceOf(ApiException.class);

        // Ban ghi PENDING da duoc luu TRUOC khi goi MoMo — day la diem chong mat tien.
        verify(payments).save(argThat(p -> "PENDING".equals(p.getStatus())
                && p.getOurOrderId() != null));
    }

    @Test
    @DisplayName("hoa don chuyen sang PROCESSING khi tao don MoMo")
    void tao_don_thi_hoa_don_processing() {
        when(payments.findPendingMoMo(inv.getId())).thenReturn(Optional.empty());

        service.startMoMo(inv.getId());

        assertThat(inv.getStatus()).isEqualTo("PROCESSING");
    }
}
```

- [ ] **Step 2: Chạy test để xác nhận nó hỏng**

Run: `cd backend && ./mvnw -pl billing-service test -Dtest=MoMoIdempotencyTest`
Expected: FAIL — `cannot find symbol: method findPendingMoMo` và `setPayUrl`.

- [ ] **Step 3: Viết migration**

Tạo `backend/billing-service/src/main/resources/db/migration/V6__payment_idempotency.sql`:

```sql
ALTER TABLE billing.payment
    ADD COLUMN pay_url    VARCHAR(500),
    ADD COLUMN expires_at TIMESTAMPTZ;

-- LOP 1 — chot cuoi chong tru tien hai lan.
-- Truoc day startMoMo sinh orderId moi moi lan goi, khong kiem tra hoa don da co don
-- dang cho chua: bam hai lan / F5 / hai tab la hai payUrl hop le, tra ca hai thi MoMo
-- tru tien hai lan va CA HAI payment deu SUCCEEDED. Index nay khien DB tu tu choi,
-- ke ca khi hai request vao dung cung luc (check-then-act o tang ung dung khong du).
CREATE UNIQUE INDEX payment_mot_don_cho_moi_hoa_don
    ON billing.payment (invoice_id)
    WHERE status = 'PENDING' AND method = 'MOMO';

-- Moi IPN deu ghi lai, ke ca mo coi: truoc day IPN khong khop bi `return` im lang,
-- tien da tru cua khach ma he thong khong con dau vet nao de doi soat.
CREATE TABLE billing.payment_ipn_log (
    id          UUID PRIMARY KEY,
    order_id    VARCHAR(50),
    raw_body    JSONB       NOT NULL,
    matched     BOOLEAN     NOT NULL,
    received_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_ipn_log_order ON billing.payment_ipn_log (order_id);
```

- [ ] **Step 4: Thêm `payUrl` và `expiresAt` vào `Payment`**

Trong `Payment.java`, thêm trường, getter, setter:

```java
    @Column(name = "pay_url") private String payUrl;
    @Column(name = "expires_at") private Instant expiresAt;

    public String getPayUrl() { return payUrl; }
    public Instant getExpiresAt() { return expiresAt; }
    void setPayUrl(String payUrl) { this.payUrl = payUrl; }
    void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }

    /** Don MoMo con hieu luc de tai dung thay vi tao don moi. */
    boolean conHan() {
        return payUrl != null && expiresAt != null && expiresAt.isAfter(Instant.now());
    }
```

- [ ] **Step 5: Thêm truy vấn đơn đang chờ**

Trong `PaymentRepository.java`, thêm:

```java
    @org.springframework.data.jpa.repository.Query(
            "select p from Payment p where p.invoiceId = :invoiceId "
          + "and p.status = 'PENDING' and p.method = 'MOMO'")
    Optional<Payment> findPendingMoMo(@org.springframework.data.repository.query.Param("invoiceId") UUID invoiceId);
```

- [ ] **Step 6: Viết lại `startMoMo` thành ba nhịp**

Trong `PaymentService.java`, thay toàn bộ `startMoMo` bằng:

```java
    /** Han hieu luc cua mot don MoMo. MoMo mac dinh 15 phut; de 10 de con bien an toan. */
    private static final java.time.Duration HAN_DON = java.time.Duration.ofMinutes(10);

    /**
     * Tao (hoac tai dung) don thanh toan MoMo. Idempotent theo hoa don.
     *
     * <p>Ba nhip, va viec tach nhip la CO Y: loi goi HTTP ra MoMo KHONG duoc nam trong
     * transaction. Truoc day no nam trong, nen MoMo tao don xong ma response timeout la
     * transaction rollback, dong Payment bien mat, IPN ve sau khong khop duoc — tien da
     * tru cua khach ma he thong khong con dau vet. Nay orderId duoc commit TRUOC khi goi MoMo.
     */
    public PayResponse startMoMo(UUID invoiceId) {
        // NHIP 0 (transaction doc): don dang cho con han thi tra luon — LOP 2.
        Payment dangCho = timDonDangCho(invoiceId);
        if (dangCho != null && dangCho.conHan()) return new PayResponse(dangCho.getPayUrl());

        // NHIP 0b: don het han. Hoi MoMo trang thai THAT (NGOAI transaction, vi la goi mang)
        // roi chot, phong truong hop khach vua tra sat gio het han.
        if (dangCho != null) {
            chotTheoKetQua(dangCho.getOurOrderId(), momo.queryStatus(dangCho.getOurOrderId()));
        }

        // NHIP 1 (transaction): dat cho mot don moi roi commit.
        Payment p = datChoDon(invoiceId);

        // NHIP 2 (NGOAI transaction): goi mang.
        PaymentGateway.CreateResult res;
        try {
            res = momo.createPayment(p.getOurOrderId(), p.getAmount(), "Thanh toan " + invoiceId);
        } catch (RuntimeException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "khong tao duoc don thanh toan MoMo");
        }

        // NHIP 3 (transaction): ghi payUrl + han.
        return new PayResponse(luuPayUrl(p.getId(), res));
    }

    @Transactional(readOnly = true)
    Payment timDonDangCho(UUID invoiceId) {
        return payments.findPendingMoMo(invoiceId).orElse(null);
    }

    /** Chot mot giao dich theo ket qua da lay tu MoMo. Task 7 nang cap them khoa bi quan. */
    @Transactional
    void chotTheoKetQua(String orderId, PaymentGateway.MoMoResult r) {
        payments.findByOurOrderId(orderId).ifPresent(p -> settle(p, r));
    }

    @Transactional
    Payment datChoDon(UUID invoiceId) {
        Invoice inv = invoices.findById(invoiceId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay hoa don"));
        if ("PAID".equals(inv.getStatus()) || "CANCELLED".equals(inv.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "hoa don khong o trang thai tra duoc");
        }
        if (inv.getTotalAmount() <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "hoa don khong co so tien de thanh toan");
        }

        // Don cu het han ma van PENDING sau khi da hoi MoMo -> nhuong cho cho don moi.
        payments.findPendingMoMo(invoiceId).ifPresent(cu -> cu.setStatus("FAILED"));

        // UUID day du lam tran our_order_id VARCHAR(50) — dung inv.getCode() nhu code cu.
        String orderId = "ORD-" + inv.getCode() + "-" + System.currentTimeMillis();
        Payment p = payments.save(new Payment(invoiceId, inv.getTotalAmount(), "MOMO", "PENDING", orderId));
        p.setExpiresAt(Instant.now().plus(HAN_DON));
        inv.setStatus("PROCESSING");
        return p;
    }

    @Transactional
    String luuPayUrl(UUID paymentId, PaymentGateway.CreateResult res) {
        Payment p = payments.findById(paymentId).orElseThrow();
        p.setPayUrl(res.payUrl());
        p.setRawResponse(res.rawResponse());
        p.setExpiresAt(Instant.now().plus(HAN_DON));
        return res.payUrl();
    }
```

Thêm `import java.time.Instant;` nếu chưa có (đã có sẵn).

- [ ] **Step 7: Chạy test đơn luồng**

Run: `cd backend && ./mvnw -pl billing-service test -Dtest=MoMoIdempotencyTest`
Expected: PASS — 5 test.

- [ ] **Step 8: Viết test đồng thời trên Postgres thật**

Đây là test chứng minh lỗ hổng đã bịt. Tạo `backend/billing-service/src/test/java/vn/edu/srp/billing/PaymentConcurrencyTest.java`:

```java
package vn.edu.srp.billing;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tai hien dung kich ban "hai tab cung tra tien" roi chung minh da chan.
 * Chay tren Postgres THAT vi partial unique index la thu duoc kiem chung o day.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class PaymentConcurrencyTest {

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

    @Autowired PaymentRepository payments;
    @Autowired InvoiceRepository invoices;

    @Test
    @DisplayName("hai luong cung tao don MoMo cho MOT hoa don -> DB chi cho MOT don PENDING ton tai")
    void hai_luong_chi_mot_don_pending() throws Exception {
        Invoice inv = new Invoice("INV-CONC-" + System.nanoTime(), "A-0101", "2026-09", "UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(15), 500_000, null);
        inv.replaceItems(List.of(new InvoiceItem("Phi quan ly", 500_000, (short) 0, "MANAGEMENT")));
        invoices.saveAndFlush(inv);

        int soLuong = 2;
        var batDau = new CountDownLatch(1);
        var xong = new CountDownLatch(soLuong);
        var thanhCong = new AtomicInteger();
        var thatBai = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(soLuong);

        for (int i = 0; i < soLuong; i++) {
            pool.submit(() -> {
                try {
                    batDau.await();
                    Payment p = new Payment(inv.getId(), 500_000, "MOMO", "PENDING",
                            "ORD-" + UUID.randomUUID());
                    p.setExpiresAt(Instant.now().plusSeconds(600));
                    payments.saveAndFlush(p);
                    thanhCong.incrementAndGet();
                } catch (Exception e) {
                    thatBai.incrementAndGet();   // dinh partial unique index
                } finally {
                    xong.countDown();
                }
            });
        }
        batDau.countDown();
        assertThat(xong.await(30, TimeUnit.SECONDS)).isTrue();
        pool.shutdown();

        assertThat(thanhCong.get()).isEqualTo(1);
        assertThat(thatBai.get()).isEqualTo(1);
        assertThat(payments.findPendingMoMo(inv.getId())).isPresent();
    }
}
```

- [ ] **Step 9: Chạy test đồng thời**

Hạ tầng phải đang chạy: `.claude/skills/run-smart-apartment-platform/dev.sh up`
Run: `cd backend && ./mvnw -pl billing-service test -Dtest=PaymentConcurrencyTest`
Expected: PASS — đúng 1 luồng lưu được, 1 luồng bị index từ chối.

- [ ] **Step 10: Chạy toàn bộ test billing**

Run: `cd backend && ./mvnw -pl billing-service test`
Expected: PASS. `PaymentServiceTest` cũ có thể cần thêm mock cho `findPendingMoMo` — trả `Optional.empty()`.

- [ ] **Step 11: Commit**

```bash
git add backend/billing-service/src/main/resources/db/migration/V6__payment_idempotency.sql \
        backend/billing-service/src/main/java/vn/edu/srp/billing/Payment.java \
        backend/billing-service/src/main/java/vn/edu/srp/billing/PaymentRepository.java \
        backend/billing-service/src/main/java/vn/edu/srp/billing/PaymentService.java \
        backend/billing-service/src/test/java/vn/edu/srp/billing/
git commit -m "fix:[BE][Billing] Mot hoa don chi mot don MoMo; tach goi MoMo khoi transaction"
```

---

### Task 7: billing — khóa bi quan trên đường settle và nhật ký IPN

`@Transactional` một mình không chống được đua: dưới `READ COMMITTED`, hai IPN cùng `orderId` (MoMo **có retry**) đều đọc thấy `PENDING` rồi cùng ghi `SUCCEEDED`, phát `payment.received` hai lần. Và IPN mồ côi hiện bị `return` im lặng.

**Files:**
- Create: `backend/billing-service/src/main/java/vn/edu/srp/billing/PaymentIpnLog.java`
- Create: `backend/billing-service/src/main/java/vn/edu/srp/billing/PaymentIpnLogRepository.java`
- Modify: `backend/billing-service/src/main/java/vn/edu/srp/billing/PaymentRepository.java`
- Modify: `backend/billing-service/src/main/java/vn/edu/srp/billing/InvoiceRepository.java`
- Modify: `backend/billing-service/src/main/java/vn/edu/srp/billing/PaymentService.java`
- Test: `backend/billing-service/src/test/java/vn/edu/srp/billing/IpnSettleTest.java`

**Interfaces:**
- Consumes: bảng `payment_ipn_log` (đã tạo ở Task 6 migration `V6`).
- Produces: `PaymentRepository.findByOurOrderIdForUpdate(String): Optional<Payment>`, `InvoiceRepository.findByIdForUpdate(UUID): Optional<Invoice>`, `PaymentIpnLogRepository.save(PaymentIpnLog)`.

- [ ] **Step 1: Viết test thất bại**

Tạo `backend/billing-service/src/test/java/vn/edu/srp/billing/IpnSettleTest.java`:

```java
package vn.edu.srp.billing;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import vn.edu.srp.billing.payment.PaymentGateway;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class IpnSettleTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    PaymentIpnLogRepository ipnLog = mock(PaymentIpnLogRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);
    PaymentGateway momo = mock(PaymentGateway.class);
    PaymentService service =
            new PaymentService(invoices, payments, outbox, momo, new ObjectMapper(), ipnLog);

    Invoice inv;
    Payment p;

    @BeforeEach
    void setUp() {
        inv = new Invoice("INV-2026-0001", "A1-101", "2026-09", "PROCESSING",
                LocalDate.now(), LocalDate.now().plusDays(15), 500_000, null);
        p = new Payment(inv.getId(), 500_000, "MOMO", "PENDING", "ORD-1");
        when(invoices.findByIdForUpdate(inv.getId())).thenReturn(Optional.of(inv));
        when(payments.findByOurOrderIdForUpdate("ORD-1")).thenReturn(Optional.of(p));
    }

    Map<String, String> body() { return Map.of("orderId", "ORD-1"); }

    @Test
    @DisplayName("IPN thanh cong -> payment SUCCEEDED, hoa don PAID, phat dung MOT su kien")
    void ipn_thanh_cong() {
        when(momo.verifyIpn(any())).thenReturn(new PaymentGateway.MoMoResult(true, 0, "TXN-1", 500_000, "{}"));
        when(payments.findByInvoiceIdAndStatus(inv.getId(), "SUCCEEDED")).thenReturn(List.of(p));

        service.handleIpn(body());

        assertThat(p.getStatus()).isEqualTo("SUCCEEDED");
        assertThat(inv.getStatus()).isEqualTo("PAID");
        verify(outbox, times(1)).record(any(BillingEvent.class));
    }

    @Test
    @DisplayName("IPN LAP LAI -> lan hai la no-op, KHONG phat su kien lan hai")
    void ipn_lap_lai_khong_cong_doi() {
        when(momo.verifyIpn(any())).thenReturn(new PaymentGateway.MoMoResult(true, 0, "TXN-1", 500_000, "{}"));
        when(payments.findByInvoiceIdAndStatus(inv.getId(), "SUCCEEDED")).thenReturn(List.of(p));

        service.handleIpn(body());
        service.handleIpn(body());

        verify(outbox, times(1)).record(any(BillingEvent.class));
    }

    @Test
    @DisplayName("IPN MO COI -> ghi nhat ky matched=false, khong nem loi")
    void ipn_mo_coi_van_ghi_nhat_ky() {
        when(payments.findByOurOrderIdForUpdate("ORD-la")).thenReturn(Optional.empty());

        service.handleIpn(Map.of("orderId", "ORD-la"));

        ArgumentCaptor<PaymentIpnLog> captor = ArgumentCaptor.forClass(PaymentIpnLog.class);
        verify(ipnLog).save(captor.capture());
        assertThat(captor.getValue().isMatched()).isFalse();
        assertThat(captor.getValue().getOrderId()).isEqualTo("ORD-la");
    }

    @Test
    @DisplayName("moi IPN deu duoc ghi nhat ky, ke ca khi khop")
    void ipn_khop_cung_ghi_nhat_ky() {
        when(momo.verifyIpn(any())).thenReturn(new PaymentGateway.MoMoResult(true, 0, "TXN-1", 500_000, "{}"));
        when(payments.findByInvoiceIdAndStatus(inv.getId(), "SUCCEEDED")).thenReturn(List.of(p));

        service.handleIpn(body());

        verify(ipnLog).save(argThat(PaymentIpnLog::isMatched));
    }

    @Test
    @DisplayName("IPN sai so tien -> FAILED, hoa don KHONG PAID")
    void ipn_sai_so_tien() {
        when(momo.verifyIpn(any())).thenReturn(new PaymentGateway.MoMoResult(true, 0, "TXN-1", 999, "{}"));

        service.handleIpn(body());

        assertThat(p.getStatus()).isEqualTo("FAILED");
        assertThat(inv.getStatus()).isNotEqualTo("PAID");
        verify(outbox, never()).record(any());
    }

    @Test
    @DisplayName("IPN that bai -> hoa don roi PROCESSING, tinh lai theo due_date")
    void ipn_that_bai_tinh_lai_trang_thai() {
        when(momo.verifyIpn(any())).thenReturn(new PaymentGateway.MoMoResult(true, 1006, null, 500_000, "{}"));

        service.handleIpn(body());

        assertThat(p.getStatus()).isEqualTo("FAILED");
        assertThat(inv.getStatus()).isEqualTo("UNPAID");   // due_date con han
    }
}
```

- [ ] **Step 2: Chạy test để xác nhận nó hỏng**

Run: `cd backend && ./mvnw -pl billing-service test -Dtest=IpnSettleTest`
Expected: FAIL — `cannot find symbol: class PaymentIpnLogRepository`.

- [ ] **Step 3: Tạo entity nhật ký IPN**

Tạo `backend/billing-service/src/main/java/vn/edu/srp/billing/PaymentIpnLog.java`:

```java
package vn.edu.srp.billing;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

/** Nhat ky moi IPN nhan tu MoMo, ke ca IPN khong khop giao dich nao (mo coi). */
@Entity
@Table(name = "payment_ipn_log")
public class PaymentIpnLog {

    @Id private UUID id;
    @Column(name = "order_id") private String orderId;
    @JdbcTypeCode(SqlTypes.JSON) @Column(name = "raw_body", nullable = false) private String rawBody;
    @Column(nullable = false) private boolean matched;
    @Column(name = "received_at", nullable = false) private Instant receivedAt = Instant.now();

    protected PaymentIpnLog() { }

    public PaymentIpnLog(String orderId, String rawBody, boolean matched) {
        this.id = UUID.randomUUID();
        this.orderId = orderId; this.rawBody = rawBody; this.matched = matched;
    }

    public UUID getId() { return id; }
    public String getOrderId() { return orderId; }
    public String getRawBody() { return rawBody; }
    public boolean isMatched() { return matched; }
    public Instant getReceivedAt() { return receivedAt; }
}
```

- [ ] **Step 4: Tạo repository**

Tạo `backend/billing-service/src/main/java/vn/edu/srp/billing/PaymentIpnLogRepository.java`:

```java
package vn.edu.srp.billing;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface PaymentIpnLogRepository extends JpaRepository<PaymentIpnLog, UUID> {
}
```

- [ ] **Step 5: Thêm truy vấn có khóa**

Trong `PaymentRepository.java`, thêm:

```java
    /**
     * SELECT ... FOR UPDATE. Chi @Transactional khong du: duoi READ COMMITTED, hai IPN cung
     * orderId (MoMo CO retry) deu doc thay PENDING roi cung ghi SUCCEEDED, phat su kien hai lan.
     */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select p from Payment p where p.ourOrderId = :orderId")
    Optional<Payment> findByOurOrderIdForUpdate(
            @org.springframework.data.repository.query.Param("orderId") String orderId);
```

Trong `InvoiceRepository.java`, thêm:

```java
    /** Khoa hang hoa don khi chot tien. Thu tu khoa CO DINH: payment truoc, invoice sau. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select i from Invoice i where i.id = :id")
    Optional<Invoice> findByIdForUpdate(
            @org.springframework.data.repository.query.Param("id") UUID id);
```

- [ ] **Step 6: Sửa `PaymentService` — nhận repo nhật ký, khóa hàng, ghi mọi IPN**

Thêm trường và tham số constructor:

```java
    private final PaymentIpnLogRepository ipnLog;

    PaymentService(InvoiceRepository invoices, PaymentRepository payments, OutboxRecorder outbox,
                   PaymentGateway momo, ObjectMapper json, PaymentIpnLogRepository ipnLog) {
        this.invoices = invoices; this.payments = payments; this.outbox = outbox;
        this.momo = momo; this.json = json; this.ipnLog = ipnLog;
    }
```

Thay `handleIpn`, `confirm`, `chotTheoKetQua`, `settle`, `chotHoaDonNeuDuTien`:

```java
    @Transactional
    public void handleIpn(java.util.Map<String, String> body) {
        String orderId = body.get("orderId");
        String raw;
        try {
            raw = json.writeValueAsString(body);
        } catch (Exception e) {
            raw = "{}";
        }

        Payment p = orderId == null ? null : payments.findByOurOrderIdForUpdate(orderId).orElse(null);
        // Ghi MOI IPN, ke ca mo coi: truoc day IPN khong khop bi return im lang nen tien
        // da tru cua khach ma he thong khong con dau vet de doi soat.
        ghiNhatKyIpn(orderId, raw, p != null);
        if (p == null) return;   // MoMo van nhan 204

        settle(p, momo.verifyIpn(body));
    }

    /**
     * Transaction RIENG: settle() co the nem loi (chu ky khong hop le) va rollback ca
     * transaction ngoai. Nhat ky IPN phai con lai de doi soat DUNG trong nhung truong hop do.
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    void ghiNhatKyIpn(String orderId, String raw, boolean matched) {
        ipnLog.save(new PaymentIpnLog(orderId, raw, matched));
    }

    @Transactional
    public PaymentResponse confirm(String orderId) {
        Payment p = payments.findByOurOrderIdForUpdate(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay giao dich"));
        settle(p, momo.queryStatus(orderId));
        return toResponse(p);
    }

    @Transactional
    void chotTheoKetQua(String orderId, PaymentGateway.MoMoResult r) {
        payments.findByOurOrderIdForUpdate(orderId).ifPresent(p -> settle(p, r));
    }

    /**
     * Dung chung boi confirm va handleIpn. Idempotent: chi chuyen PENDING mot lan.
     * Nguoi goi PHAI da khoa hang payment (findByOurOrderIdForUpdate), neu khong thi
     * guard duoi day la mot phep doc-roi-ghi va hai transaction song song vuot qua cung luc.
     */
    void settle(Payment p, PaymentGateway.MoMoResult r) {
        if (!"PENDING".equals(p.getStatus())) return;
        if (!r.verified()) throw new ApiException(HttpStatus.BAD_REQUEST, "chu ky MoMo khong hop le");
        p.setRawResponse(r.rawResponse());

        if (r.amount() != p.getAmount()) {
            // KHONG throw: throw se rollback ca transaction va mat luon update FAILED nay.
            p.setStatus("FAILED");
            roiXuLy(p);
            return;
        }
        if (r.resultCode() == 0) {
            p.setStatus("SUCCEEDED");
            p.setProviderTxnId(r.transId());
            p.setPaidAt(Instant.now());
            Invoice inv = invoices.findByIdForUpdate(p.getInvoiceId()).orElseThrow();
            chotHoaDonNeuDuTien(inv, p);
        } else if (DANG_XU_LY.contains(r.resultCode())) {
            // Chua quyet dinh — giu PENDING de lan confirm/IPN sau con chot duoc.
            return;
        } else {
            p.setStatus("FAILED");
            roiXuLy(p);
        }
    }

    /** Hoa don roi PROCESSING: tinh LAI tu due_date, khong nho trang thai cu. */
    private void roiXuLy(Payment p) {
        invoices.findByIdForUpdate(p.getInvoiceId()).ifPresent(inv -> {
            if ("PROCESSING".equals(inv.getStatus())) inv.setStatus(inv.trangThaiKhiRoiXuLy());
        });
    }
```

Sửa `recordManual` để dùng khóa hàng hóa đơn (giữ nguyên thứ tự payment→invoice không áp dụng ở đây vì chưa có payment):

```java
    @Transactional
    public PaymentResponse recordManual(UUID invoiceId, RecordPaymentRequest req) {
        Invoice inv = invoices.findByIdForUpdate(invoiceId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay hoa don"));
        if ("PAID".equals(inv.getStatus()) || "CANCELLED".equals(inv.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "hoa don khong o trang thai thu duoc");
        }
        Payment p = new Payment(inv.getId(), req.amount(), "MANUAL", "SUCCEEDED", null);
        p.setPaidAt(Instant.now());
        p = payments.save(p);
        chotHoaDonNeuDuTien(inv, p);
        return toResponse(p);
    }
```

- [ ] **Step 7: Chạy test để xác nhận nó xanh**

Run: `cd backend && ./mvnw -pl billing-service test -Dtest=IpnSettleTest`
Expected: PASS — 6 test.

- [ ] **Step 8: Chạy toàn bộ test billing**

Run: `cd backend && ./mvnw -pl billing-service test`
Expected: PASS. `PaymentServiceTest` và `MoMoIdempotencyTest` cần thêm tham số `ipnLog` vào constructor và đổi `invoices.findById` thành `invoices.findByIdForUpdate` trong phần mock.

- [ ] **Step 9: Commit**

```bash
git add backend/billing-service/src/main/java/vn/edu/srp/billing/ \
        backend/billing-service/src/test/java/vn/edu/srp/billing/
git commit -m "fix:[BE][Billing] Khoa bi quan tren duong settle + ghi nhat ky moi IPN"
```

---

### Task 8: billing — `Idempotency-Key` tầng HTTP

Chặn double-click và retry mạng. Lớp này **không thay thế** lớp 1 và 2: F5 hay mở tab mới sinh khóa mới nên chỉ partial unique index mới chặn được.

**Files:**
- Create: `backend/billing-service/src/main/resources/db/migration/V7__idempotency_key.sql`
- Create: `backend/billing-service/src/main/java/vn/edu/srp/billing/IdempotencyKey.java`
- Create: `backend/billing-service/src/main/java/vn/edu/srp/billing/IdempotencyKeyRepository.java`
- Create: `backend/billing-service/src/main/java/vn/edu/srp/billing/IdempotencyService.java`
- Test: `backend/billing-service/src/test/java/vn/edu/srp/billing/IdempotencyServiceTest.java`

**Interfaces:**
- Produces: `IdempotencyService.chay(String key, String endpoint, String body, java.util.function.Supplier<Object> viec): Object` — chạy `viec` đúng một lần cho mỗi `key`; lần sau trả lại kết quả đã lưu; cùng `key` với `body` khác ném `ApiException(422)`.

- [ ] **Step 1: Viết test thất bại**

Tạo `backend/billing-service/src/test/java/vn/edu/srp/billing/IdempotencyServiceTest.java`:

```java
package vn.edu.srp.billing;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.http.HttpStatus;
import vn.edu.srp.billing.dto.PayResponse;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class IdempotencyServiceTest {

    IdempotencyKeyRepository repo = mock(IdempotencyKeyRepository.class);
    IdempotencyService service = new IdempotencyService(repo, new ObjectMapper());

    @Test
    @DisplayName("chiem duoc khoa -> chay viec dung mot lan va ghi ket qua")
    void chiem_duoc_khoa_thi_chay() {
        when(repo.chiemKhoa(eq("k1"), anyString(), anyString())).thenReturn(1);
        AtomicInteger soLan = new AtomicInteger();

        Object r = service.chay("k1", "/pay/momo", "{\"a\":1}",
                () -> { soLan.incrementAndGet(); return new PayResponse("https://momo.vn/x"); });

        assertThat(soLan.get()).isEqualTo(1);
        assertThat(((PayResponse) r).payUrl()).isEqualTo("https://momo.vn/x");
        verify(repo).ghiKetQua(eq("k1"), anyString());
    }

    @Test
    @DisplayName("chiem TRUOT + body giong + da co ket qua -> tra ket qua cu, KHONG chay lai")
    void chiem_truot_thi_tra_ket_qua_cu() {
        when(repo.chiemKhoa(eq("k1"), anyString(), anyString())).thenReturn(0);
        when(repo.findById("k1")).thenReturn(Optional.of(new IdempotencyKey("k1", "/pay/momo",
                IdempotencyService.bam("{\"a\":1}"), 200, "{\"payUrl\":\"https://momo.vn/x\"}")));
        AtomicInteger soLan = new AtomicInteger();

        service.chay("k1", "/pay/momo", "{\"a\":1}",
                () -> { soLan.incrementAndGet(); return new PayResponse("khac"); });

        assertThat(soLan.get()).isZero();
    }

    @Test
    @DisplayName("chiem TRUOT nhung yeu cau truoc CHUA xong -> 409, khong chay song song")
    void chiem_truot_va_chua_xong_thi_409() {
        when(repo.chiemKhoa(eq("k1"), anyString(), anyString())).thenReturn(0);
        when(repo.findById("k1")).thenReturn(Optional.of(new IdempotencyKey("k1", "/pay/momo",
                IdempotencyService.bam("{\"a\":1}"), 0, null)));
        AtomicInteger soLan = new AtomicInteger();

        assertThatThrownBy(() -> service.chay("k1", "/pay/momo", "{\"a\":1}",
                () -> { soLan.incrementAndGet(); return null; }))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.CONFLICT));
        assertThat(soLan.get()).isZero();
    }

    @Test
    @DisplayName("chiem truot + body KHAC -> 422, client dung lai khoa cho yeu cau khac")
    void khoa_cu_body_khac_thi_422() {
        when(repo.chiemKhoa(eq("k1"), anyString(), anyString())).thenReturn(0);
        when(repo.findById("k1")).thenReturn(Optional.of(new IdempotencyKey("k1", "/pay/momo",
                IdempotencyService.bam("{\"a\":1}"), 200, "{}")));

        assertThatThrownBy(() -> service.chay("k1", "/pay/momo", "{\"a\":2}", () -> null))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus())
                        .isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY));
    }

    @Test
    @DisplayName("viec NEM LOI -> nha khoa de lan sau con thu lai duoc")
    void viec_nem_loi_thi_nha_khoa() {
        when(repo.chiemKhoa(eq("k1"), anyString(), anyString())).thenReturn(1);

        assertThatThrownBy(() -> service.chay("k1", "/pay/momo", "{\"a\":1}",
                () -> { throw new IllegalStateException("MoMo chet"); }))
                .isInstanceOf(IllegalStateException.class);

        verify(repo).nhaKhoa("k1");
        verify(repo, never()).ghiKetQua(anyString(), anyString());
    }

    @Test
    @DisplayName("khong gui Idempotency-Key -> 400, khong chay viec")
    void thieu_khoa_thi_400() {
        AtomicInteger soLan = new AtomicInteger();

        assertThatThrownBy(() -> service.chay(null, "/pay/momo", "{}",
                () -> { soLan.incrementAndGet(); return null; }))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThat(soLan.get()).isZero();
    }
}
```

- [ ] **Step 2: Chạy test để xác nhận nó hỏng**

Run: `cd backend && ./mvnw -pl billing-service test -Dtest=IdempotencyServiceTest`
Expected: FAIL — `cannot find symbol: class IdempotencyService`.

- [ ] **Step 3: Viết migration**

Tạo `backend/billing-service/src/main/resources/db/migration/V7__idempotency_key.sql`:

```sql
-- LOP 3 — chan double-click va retry mang. KHONG thay the lop 1/2: F5 hay mo tab moi
-- sinh khoa moi, chi partial unique index tren payment moi chan duoc.
CREATE TABLE billing.idempotency_key (
    key           VARCHAR(64) PRIMARY KEY,
    endpoint      VARCHAR(100) NOT NULL,
    request_hash  VARCHAR(64)  NOT NULL,
    status_code   SMALLINT,
    response_body JSONB,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_idempotency_created ON billing.idempotency_key (created_at);
```

- [ ] **Step 4: Tạo entity và repository**

Tạo `backend/billing-service/src/main/java/vn/edu/srp/billing/IdempotencyKey.java`:

```java
package vn.edu.srp.billing;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

@Entity
@Table(name = "idempotency_key")
public class IdempotencyKey {

    @Id @Column(name = "key") private String key;
    @Column(nullable = false) private String endpoint;
    @Column(name = "request_hash", nullable = false) private String requestHash;
    @Column(name = "status_code") private Short statusCode;
    @JdbcTypeCode(SqlTypes.JSON) @Column(name = "response_body") private String responseBody;
    @Column(name = "created_at", nullable = false) private Instant createdAt = Instant.now();

    protected IdempotencyKey() { }

    public IdempotencyKey(String key, String endpoint, String requestHash, int statusCode, String responseBody) {
        this.key = key; this.endpoint = endpoint; this.requestHash = requestHash;
        this.statusCode = (short) statusCode; this.responseBody = responseBody;
    }

    public String getKey() { return key; }
    public String getEndpoint() { return endpoint; }
    public String getRequestHash() { return requestHash; }
    public Short getStatusCode() { return statusCode; }
    public String getResponseBody() { return responseBody; }
}
```

Tạo `backend/billing-service/src/main/java/vn/edu/srp/billing/IdempotencyKeyRepository.java`:

```java
package vn.edu.srp.billing;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKey, String> {

    /**
     * CHIEM khoa truoc khi chay viec. Tra 1 neu chen duoc (minh la nguoi xu ly),
     * 0 neu da co ai chiem. KHONG dung findById-roi-save: do la check-then-act,
     * hai request cung khoa deu thay rong roi cung chay — dung cai bay ma spec nay di sua.
     */
    @Modifying
    @Query(value = "insert into billing.idempotency_key(key, endpoint, request_hash, created_at) "
                 + "values (:key, :endpoint, :hash, now()) on conflict (key) do nothing",
           nativeQuery = true)
    int chiemKhoa(@Param("key") String key, @Param("endpoint") String endpoint, @Param("hash") String hash);

    @Modifying
    @Query(value = "update billing.idempotency_key set status_code = 200, "
                 + "response_body = cast(:body as jsonb) where key = :key", nativeQuery = true)
    int ghiKetQua(@Param("key") String key, @Param("body") String body);

    /** Viec that bai -> nha khoa, neu khong lan sau se ket vinh vien o 409. */
    @Modifying
    @Query(value = "delete from billing.idempotency_key where key = :key and response_body is null",
           nativeQuery = true)
    int nhaKhoa(@Param("key") String key);
}
```

- [ ] **Step 5: Tạo service**

Tạo `backend/billing-service/src/main/java/vn/edu/srp/billing/IdempotencyService.java`:

```java
package vn.edu.srp.billing;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.function.Supplier;

/**
 * Chay mot thao tac dung mot lan cho moi Idempotency-Key.
 *
 * <p>CLAIM-FIRST: chen ban ghi khoa TRUOC khi chay viec. findById-roi-save la
 * check-then-act — hai request cung khoa deu thay rong roi cung chay, dung cai bay
 * ma spec nay di sua o settle().
 */
@Service
public class IdempotencyService {

    private final IdempotencyKeyRepository repo;
    private final ObjectMapper json;

    IdempotencyService(IdempotencyKeyRepository repo, ObjectMapper json) {
        this.repo = repo; this.json = json;
    }

    public Object chay(String key, String endpoint, String body, Supplier<Object> viec) {
        if (key == null || key.isBlank() || key.length() > 64) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "thieu hoac sai header Idempotency-Key");
        }
        String hash = bam(body == null ? "" : body);

        if (chiem(key, endpoint, hash) == 0) return ketQuaCu(key, hash);

        try {
            Object ketQua = viec.get();
            ghi(key, json.writeValueAsString(ketQua));
            return ketQua;
        } catch (Exception e) {
            nha(key);   // that bai -> nha khoa, neu khong lan sau ket vinh vien o 409
            if (e instanceof RuntimeException re) throw re;
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "khong luu duoc ket qua");
        }
    }

    private Object ketQuaCu(String key, String hash) {
        IdempotencyKey daCo = repo.findById(key).orElseThrow(() ->
                new ApiException(HttpStatus.CONFLICT, "yeu cau truoc dang duoc xu ly, thu lai sau"));
        if (!hash.equals(daCo.getRequestHash())) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Idempotency-Key da dung cho mot yeu cau khac");
        }
        if (daCo.getResponseBody() == null) {
            throw new ApiException(HttpStatus.CONFLICT, "yeu cau truoc dang duoc xu ly, thu lai sau");
        }
        try {
            return json.readTree(daCo.getResponseBody());
        } catch (Exception e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "khong doc lai duoc ket qua da luu");
        }
    }

    // Ba thao tac duoi day moi cai mot transaction RIENG: viec chiem khoa phai COMMIT truoc
    // khi viec nghiep vu chay, neu khong request thu hai van khong thay khoa.
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    int chiem(String key, String endpoint, String hash) { return repo.chiemKhoa(key, endpoint, hash); }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    void ghi(String key, String body) { repo.ghiKetQua(key, body); }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    void nha(String key) { repo.nhaKhoa(key); }

    public static String bam(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 khong kha dung", e);
        }
    }
}
```

Import cần thêm: `org.springframework.transaction.annotation.Transactional`,
`org.springframework.transaction.annotation.Propagation`.

**Lưu ý khi cài:** `@Transactional` trên phương thức `private`/gọi nội bộ **không có tác dụng**
(Spring proxy không chặn được lời gọi trong cùng class). Ba phương thức `chiem`/`ghi`/`nha`
để **package-private** và gọi qua `self` (tự tiêm chính mình với `@Lazy`), hoặc tách chúng
sang một `@Component` riêng `IdempotencyStore`. Chọn cách tách sang `IdempotencyStore` —
rõ ràng hơn và không cần tiêm vòng.

- [ ] **Step 6: Chạy test để xác nhận nó xanh**

Run: `cd backend && ./mvnw -pl billing-service test -Dtest=IdempotencyServiceTest`
Expected: PASS — 4 test.

- [ ] **Step 7: Commit**

```bash
git add backend/billing-service/src/main/resources/db/migration/V7__idempotency_key.sql \
        backend/billing-service/src/main/java/vn/edu/srp/billing/Idempotency*.java \
        backend/billing-service/src/test/java/vn/edu/srp/billing/IdempotencyServiceTest.java
git commit -m "feat:[BE][Billing] Idempotency-Key tang HTTP cho cac endpoint thanh toan"
```

---

### Task 9: billing — API khoản phí của cư dân (cây 3.1)

**Files:**
- Create: `backend/billing-service/src/main/java/vn/edu/srp/billing/CuDanBillingController.java`
- Create: `backend/billing-service/src/main/java/vn/edu/srp/billing/dto/HoaDonCuaToiResponse.java`
- Modify: `backend/billing-service/src/main/java/vn/edu/srp/billing/InvoiceRepository.java`
- Modify: `backend/billing-service/src/main/java/vn/edu/srp/billing/InvoiceService.java`
- Test: `backend/billing-service/src/test/java/vn/edu/srp/billing/CuDanBillingTest.java`

**Interfaces:**
- Consumes: `CuDanService.canHoCuaToi(String userId): String` (Task 3), `InvoiceService.toResponse(Invoice): InvoiceResponse`.
- Produces: `InvoiceService.hoaDonCuaToi(String userId, String period, String status, Integer page, Integer size): HoaDonCuaToiResponse`, `InvoiceService.hoaDonCuaToiChiTiet(String userId, UUID id): InvoiceResponse`. `InvoiceRepository.findByApartmentCode(String, Pageable): Page<Invoice>`, `sumConNo(String): long`.

- [ ] **Step 1: Viết test thất bại**

Tạo `backend/billing-service/src/test/java/vn/edu/srp/billing/CuDanBillingTest.java`:

```java
package vn.edu.srp.billing;

import org.junit.jupiter.api.*;
import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class CuDanBillingTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    ApartmentReadRepository apartments = mock(ApartmentReadRepository.class);
    FeeTypeRepository feeTypes = mock(FeeTypeRepository.class);
    ResidentReadRepository residents = mock(ResidentReadRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);

    CuDanService cuDan = new CuDanService(residents);
    InvoiceService service = new InvoiceService(invoices, payments, apartments, feeTypes, outbox, cuDan);

    UUID userId = UUID.randomUUID();

    Invoice hoaDon(String apartmentCode) {
        Invoice i = new Invoice("INV-2026-0001", apartmentCode, "2026-09", "UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(15), 500_000, null);
        i.replaceItems(List.of(new InvoiceItem("Phi quan ly", 500_000, (short) 0, "MANAGEMENT")));
        return i;
    }

    @BeforeEach
    void setUp() {
        when(residents.findById(userId)).thenReturn(Optional.of(
                new ResidentRead(userId, UUID.randomUUID(), "A1-101", "Nguyen Van A", "ACTIVE")));
        when(payments.findByInvoiceIdAndStatus(any(), any())).thenReturn(List.of());
    }

    @Test
    @DisplayName("chi tra hoa don cua can ho minh, kem tong con no")
    void chi_tra_hoa_don_cua_minh() {
        when(invoices.findByApartmentCode(eq("A1-101"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(hoaDon("A1-101"))));
        when(invoices.sumConNo("A1-101")).thenReturn(500_000L);

        var res = service.hoaDonCuaToi(userId.toString(), null, null, null, null);

        assertThat(res.trang().items()).hasSize(1);
        assertThat(res.trang().items().get(0).apartmentCode()).isEqualTo("A1-101");
        assertThat(res.tongConNo()).isEqualTo(500_000L);
        verify(invoices).findByApartmentCode(eq("A1-101"), any(Pageable.class));
    }

    @Test
    @DisplayName("mo hoa don cua CAN KHAC -> 404, khong tiet lo hoa don do ton tai")
    void hoa_don_can_khac_thi_404() {
        Invoice cuaNguoiKhac = hoaDon("B2-202");
        when(invoices.findById(cuaNguoiKhac.getId())).thenReturn(Optional.of(cuaNguoiKhac));

        assertThatThrownBy(() -> service.hoaDonCuaToiChiTiet(userId.toString(), cuaNguoiKhac.getId()))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    @DisplayName("mo hoa don cua chinh minh -> tra chi tiet kem loai phi tung dong")
    void hoa_don_cua_minh_thi_tra_chi_tiet() {
        Invoice cuaToi = hoaDon("A1-101");
        when(invoices.findById(cuaToi.getId())).thenReturn(Optional.of(cuaToi));

        var res = service.hoaDonCuaToiChiTiet(userId.toString(), cuaToi.getId());

        assertThat(res.items().get(0).feeTypeCode()).isEqualTo("MANAGEMENT");
    }

    @Test
    @DisplayName("tai khoan chua co ho so cu dan -> 403")
    void chua_co_ho_so_thi_403() {
        UUID la = UUID.randomUUID();
        when(residents.findById(la)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.hoaDonCuaToi(la.toString(), null, null, null, null))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }
}
```

- [ ] **Step 2: Chạy test để xác nhận nó hỏng**

Run: `cd backend && ./mvnw -pl billing-service test -Dtest=CuDanBillingTest`
Expected: FAIL — `cannot find symbol: method hoaDonCuaToi`.

- [ ] **Step 3: Tạo DTO**

Tạo `backend/billing-service/src/main/java/vn/edu/srp/billing/dto/HoaDonCuaToiResponse.java`:

```java
package vn.edu.srp.billing.dto;

import vn.edu.srp.common.web.Trang;

/** Danh sach khoan phi cua can ho dang dang nhap, kem tong con no de hien o dau trang. */
public record HoaDonCuaToiResponse(String apartmentCode, long tongConNo, Trang<InvoiceResponse> trang) { }
```

- [ ] **Step 4: Thêm truy vấn**

Trong `InvoiceRepository.java`, thêm:

```java
    Page<Invoice> findByApartmentCode(String apartmentCode, Pageable pageable);

    Page<Invoice> findByApartmentCodeAndPeriod(String apartmentCode, String period, Pageable pageable);

    Page<Invoice> findByApartmentCodeAndStatus(String apartmentCode, String status, Pageable pageable);

    Page<Invoice> findByApartmentCodeAndPeriodAndStatus(String apartmentCode, String period,
                                                        String status, Pageable pageable);

    /** Tong tien cac hoa don chua thu duoc cua mot can ho. */
    @org.springframework.data.jpa.repository.Query(
            "select coalesce(sum(i.totalAmount), 0) from Invoice i where i.apartmentCode = :ma "
          + "and i.status in ('UNPAID','OVERDUE','PROCESSING')")
    long sumConNo(@org.springframework.data.repository.query.Param("ma") String apartmentCode);
```

- [ ] **Step 5: Thêm nghiệp vụ vào `InvoiceService`**

Thêm `CuDanService` vào constructor (chèn cuối):

```java
    private final CuDanService cuDan;

    InvoiceService(InvoiceRepository invoices, PaymentRepository payments,
                   ApartmentReadRepository apartments, FeeTypeRepository feeTypes,
                   OutboxRecorder outbox, CuDanService cuDan) {
        this.invoices = invoices; this.payments = payments; this.apartments = apartments;
        this.feeTypes = feeTypes; this.outbox = outbox; this.cuDan = cuDan;
    }
```

Thêm hai phương thức:

```java
    /**
     * Khoan phi cua can ho dang dang nhap.
     *
     * <p>KHONG noi quyen tren list() cho RESIDENT: chi can mot lan quen goi ham loc la
     * cu dan xem duoc hoa don ca toa nha. Duong rieng thi viec loc nam trong chinh duong di.
     */
    @Transactional(readOnly = true)
    public HoaDonCuaToiResponse hoaDonCuaToi(String userId, String period, String status,
                                             Integer page, Integer size) {
        String maCanHo = cuDan.canHoCuaToi(userId);
        var pageable = PhanTrang.doc(page, size, Sort.by(Sort.Direction.DESC, "period"));

        var trang = (period != null && status != null)
                ? invoices.findByApartmentCodeAndPeriodAndStatus(maCanHo, period, status, pageable)
                : period != null ? invoices.findByApartmentCodeAndPeriod(maCanHo, period, pageable)
                : status != null ? invoices.findByApartmentCodeAndStatus(maCanHo, status, pageable)
                : invoices.findByApartmentCode(maCanHo, pageable);

        return new HoaDonCuaToiResponse(maCanHo, invoices.sumConNo(maCanHo),
                Trang.tu(trang, this::toResponse));
    }

    /** 404 (khong phai 403) khi hoa don thuoc can khac — khong tiet lo no ton tai. */
    @Transactional(readOnly = true)
    public InvoiceResponse hoaDonCuaToiChiTiet(String userId, UUID id) {
        String maCanHo = cuDan.canHoCuaToi(userId);
        Invoice inv = timHoacBaoLoi(id);
        if (!maCanHo.equals(inv.getApartmentCode())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "khong tim thay hoa don");
        }
        return toResponse(inv);
    }
```

Thêm import `vn.edu.srp.billing.dto.HoaDonCuaToiResponse` (đã nằm trong `dto.*`).

- [ ] **Step 6: Tạo controller**

Tạo `backend/billing-service/src/main/java/vn/edu/srp/billing/CuDanBillingController.java`:

```java
package vn.edu.srp.billing;

import org.springframework.web.bind.annotation.*;
import vn.edu.srp.billing.dto.HoaDonCuaToiResponse;
import vn.edu.srp.billing.dto.InvoiceResponse;

import java.util.UUID;

/**
 * Duong danh cho cu dan. Tien to /toi la CO Y: viec loc theo can ho nam trong chinh
 * duong dan, khong the quen goi ham loc nhu khi noi quyen tren endpoint quan tri.
 * X-User-Id do gateway ghi tu JWT (JwtClaimsRelayFilter xoa header client tu gui).
 */
@RestController
@RequestMapping("/invoices/toi")
public class CuDanBillingController {

    private final InvoiceService service;

    CuDanBillingController(InvoiceService service) { this.service = service; }

    @GetMapping
    HoaDonCuaToiResponse danhSach(@RequestHeader("X-User-Id") String userId,
                                  @RequestParam(required = false) String period,
                                  @RequestParam(required = false) String status,
                                  @RequestParam(required = false) Integer page,
                                  @RequestParam(required = false) Integer size) {
        return service.hoaDonCuaToi(userId, period, status, page, size);
    }

    @GetMapping("/{id}")
    InvoiceResponse chiTiet(@RequestHeader("X-User-Id") String userId, @PathVariable UUID id) {
        return service.hoaDonCuaToiChiTiet(userId, id);
    }
}
```

- [ ] **Step 7: Chạy test để xác nhận nó xanh**

Run: `cd backend && ./mvnw -pl billing-service test -Dtest=CuDanBillingTest`
Expected: PASS — 4 test.

- [ ] **Step 8: Chạy toàn bộ test billing**

Run: `cd backend && ./mvnw -pl billing-service test`
Expected: PASS. Các test khởi tạo `InvoiceService` cần thêm tham số `cuDan`.

- [ ] **Step 9: Commit**

```bash
git add backend/billing-service/src/main/java/vn/edu/srp/billing/CuDanBillingController.java \
        backend/billing-service/src/main/java/vn/edu/srp/billing/dto/HoaDonCuaToiResponse.java \
        backend/billing-service/src/main/java/vn/edu/srp/billing/InvoiceRepository.java \
        backend/billing-service/src/main/java/vn/edu/srp/billing/InvoiceService.java \
        backend/billing-service/src/test/java/vn/edu/srp/billing/CuDanBillingTest.java
git commit -m "feat:[BE][Billing] GET /invoices/toi — khoan phi cua can ho cu dan"
```

---

### Task 10: billing — thanh toán và lịch sử giao dịch cho cư dân (cây 3.2, 3.3, và lỗi 4)

`confirm` hiện bắt `chanGhi(roles)` chỉ cho ADMIN/MANAGER, nên cư dân trả tiền xong quay về `/billing/return` **nhận 403** — luồng đứt ở bước cuối.

**Files:**
- Modify: `backend/billing-service/src/main/java/vn/edu/srp/billing/CuDanBillingController.java`
- Modify: `backend/billing-service/src/main/java/vn/edu/srp/billing/MoMoPaymentController.java`
- Modify: `backend/billing-service/src/main/java/vn/edu/srp/billing/PaymentService.java`
- Modify: `backend/billing-service/src/main/java/vn/edu/srp/billing/PaymentRepository.java`
- Create: `backend/billing-service/src/main/java/vn/edu/srp/billing/dto/GiaoDichResponse.java`
- Test: `backend/billing-service/src/test/java/vn/edu/srp/billing/CuDanThanhToanTest.java`

**Interfaces:**
- Consumes: `CuDanService.canHoCuaToi` (Task 3), `IdempotencyService.chay` (Task 8), `PaymentService.startMoMo` (Task 6), `PaymentService.confirm` (Task 7).
- Produces: `PaymentService.traTienCuaToi(String userId, UUID invoiceId, String idemKey): PayResponse`, `PaymentService.lichSuCuaToi(String userId, Integer page, Integer size): Trang<GiaoDichResponse>`, `PaymentService.xacNhanChoCuDan(String roles, String userId, String orderId): PaymentResponse`.

- [ ] **Step 1: Viết test thất bại**

Tạo `backend/billing-service/src/test/java/vn/edu/srp/billing/CuDanThanhToanTest.java`:

```java
package vn.edu.srp.billing;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.http.HttpStatus;
import vn.edu.srp.billing.payment.PaymentGateway;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CuDanThanhToanTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    PaymentIpnLogRepository ipnLog = mock(PaymentIpnLogRepository.class);
    ResidentReadRepository residents = mock(ResidentReadRepository.class);
    IdempotencyKeyRepository idemRepo = mock(IdempotencyKeyRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);
    PaymentGateway momo = mock(PaymentGateway.class);

    ObjectMapper json = new ObjectMapper();
    CuDanService cuDan = new CuDanService(residents);
    IdempotencyService idem = new IdempotencyService(idemRepo, json);
    PaymentService service =
            new PaymentService(invoices, payments, outbox, momo, json, ipnLog, cuDan, idem);

    UUID userId = UUID.randomUUID();
    Invoice cuaToi;

    @BeforeEach
    void setUp() {
        when(residents.findById(userId)).thenReturn(Optional.of(
                new ResidentRead(userId, UUID.randomUUID(), "A1-101", "Nguyen Van A", "ACTIVE")));
        when(idemRepo.findById(anyString())).thenReturn(Optional.empty());
        when(idemRepo.save(any())).thenAnswer(a -> a.getArgument(0));
        cuaToi = new Invoice("INV-2026-0001", "A1-101", "2026-09", "UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(15), 500_000, null);
        when(invoices.findById(cuaToi.getId())).thenReturn(Optional.of(cuaToi));
        when(payments.findPendingMoMo(any())).thenReturn(Optional.empty());
        when(payments.save(any(Payment.class))).thenAnswer(a -> a.getArgument(0));
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenReturn(new PaymentGateway.CreateResult("https://momo.vn/pay/abc", "{}"));
    }

    @Test
    @DisplayName("cu dan tra hoa don cua CAN KHAC -> 404")
    void tra_hoa_don_can_khac_thi_404() {
        Invoice cuaNguoiKhac = new Invoice("INV-2026-0002", "B2-202", "2026-09", "UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(15), 500_000, null);
        when(invoices.findById(cuaNguoiKhac.getId())).thenReturn(Optional.of(cuaNguoiKhac));

        assertThatThrownBy(() -> service.traTienCuaToi(userId.toString(), cuaNguoiKhac.getId(), "k1"))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.NOT_FOUND));

        verify(momo, never()).createPayment(anyString(), anyLong(), anyString());
    }

    @Test
    @DisplayName("thieu Idempotency-Key -> 400, khong goi MoMo")
    void thieu_idempotency_key_thi_400() {
        assertThatThrownBy(() -> service.traTienCuaToi(userId.toString(), cuaToi.getId(), null))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

        verify(momo, never()).createPayment(anyString(), anyLong(), anyString());
    }

    @Test
    @DisplayName("lich su giao dich chi gom giao dich cua can ho minh")
    void lich_su_chi_cua_minh() {
        service.lichSuCuaToi(userId.toString(), null, null);

        verify(payments).findByApartmentCode(eq("A1-101"), any());
    }

    @Test
    @DisplayName("confirm: cu dan xac nhan giao dich cua chinh minh -> khong con 403")
    void cu_dan_confirm_duoc() {
        Payment p = new Payment(cuaToi.getId(), 500_000, "MOMO", "PENDING", "ORD-1");
        when(payments.findByOurOrderId("ORD-1")).thenReturn(Optional.of(p));
        when(payments.findByOurOrderIdForUpdate("ORD-1")).thenReturn(Optional.of(p));
        when(invoices.findByIdForUpdate(cuaToi.getId())).thenReturn(Optional.of(cuaToi));
        when(payments.findByInvoiceIdAndStatus(cuaToi.getId(), "SUCCEEDED")).thenReturn(List.of(p));
        when(momo.queryStatus("ORD-1"))
                .thenReturn(new PaymentGateway.MoMoResult(true, 0, "TXN-1", 500_000, "{}"));

        var res = service.xacNhanChoCuDan("RESIDENT", userId.toString(), "ORD-1");

        assertThat(res.status()).isEqualTo("SUCCEEDED");
    }

    @Test
    @DisplayName("confirm: cu dan xac nhan giao dich cua CAN KHAC -> 404")
    void cu_dan_confirm_giao_dich_la_thi_404() {
        Invoice cuaNguoiKhac = new Invoice("INV-2026-0002", "B2-202", "2026-09", "UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(15), 500_000, null);
        Payment p = new Payment(cuaNguoiKhac.getId(), 500_000, "MOMO", "PENDING", "ORD-la");
        when(payments.findByOurOrderId("ORD-la")).thenReturn(Optional.of(p));
        when(invoices.findById(cuaNguoiKhac.getId())).thenReturn(Optional.of(cuaNguoiKhac));

        assertThatThrownBy(() -> service.xacNhanChoCuDan("RESIDENT", userId.toString(), "ORD-la"))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    @DisplayName("confirm: ADMIN xac nhan bat ky giao dich nao, khong can ho so cu dan")
    void admin_confirm_duoc_moi_giao_dich() {
        Payment p = new Payment(cuaToi.getId(), 500_000, "MOMO", "PENDING", "ORD-1");
        when(payments.findByOurOrderIdForUpdate("ORD-1")).thenReturn(Optional.of(p));
        when(invoices.findByIdForUpdate(cuaToi.getId())).thenReturn(Optional.of(cuaToi));
        when(payments.findByInvoiceIdAndStatus(cuaToi.getId(), "SUCCEEDED")).thenReturn(List.of(p));
        when(momo.queryStatus("ORD-1"))
                .thenReturn(new PaymentGateway.MoMoResult(true, 0, "TXN-1", 500_000, "{}"));

        var res = service.xacNhanChoCuDan("ADMIN", "khong-phai-uuid", "ORD-1");

        assertThat(res.status()).isEqualTo("SUCCEEDED");
    }
}
```

- [ ] **Step 2: Chạy test để xác nhận nó hỏng**

Run: `cd backend && ./mvnw -pl billing-service test -Dtest=CuDanThanhToanTest`
Expected: FAIL — `cannot find symbol: method traTienCuaToi`.

- [ ] **Step 3: Tạo DTO giao dịch**

Tạo `backend/billing-service/src/main/java/vn/edu/srp/billing/dto/GiaoDichResponse.java`:

```java
package vn.edu.srp.billing.dto;

import java.time.Instant;
import java.util.UUID;

/** Mot dong lich su giao dich (cay 3.3): thoi gian, so tien, phuong thuc, ma, trang thai. */
public record GiaoDichResponse(UUID id, UUID invoiceId, String invoiceCode, long amount,
                               String method, String status, String orderId,
                               String providerTxnId, Instant paidAt, Instant createdAt) { }
```

- [ ] **Step 4: Thêm truy vấn lịch sử theo căn hộ**

Trong `PaymentRepository.java`, thêm:

```java
    /** payment chi co invoice_id, phai join invoice de loc theo can ho. */
    @org.springframework.data.jpa.repository.Query(
            "select p from Payment p, Invoice i where p.invoiceId = i.id and i.apartmentCode = :ma")
    org.springframework.data.domain.Page<Payment> findByApartmentCode(
            @org.springframework.data.repository.query.Param("ma") String apartmentCode,
            org.springframework.data.domain.Pageable pageable);
```

- [ ] **Step 5: Thêm nghiệp vụ vào `PaymentService`**

Thêm hai phụ thuộc vào constructor:

```java
    private final CuDanService cuDan;
    private final IdempotencyService idem;

    PaymentService(InvoiceRepository invoices, PaymentRepository payments, OutboxRecorder outbox,
                   PaymentGateway momo, ObjectMapper json, PaymentIpnLogRepository ipnLog,
                   CuDanService cuDan, IdempotencyService idem) {
        this.invoices = invoices; this.payments = payments; this.outbox = outbox;
        this.momo = momo; this.json = json; this.ipnLog = ipnLog;
        this.cuDan = cuDan; this.idem = idem;
    }
```

Thêm ba phương thức:

```java
    /** Cu dan tra hoa don CUA CHINH MINH. Idempotency-Key bat buoc. */
    public PayResponse traTienCuaToi(String userId, UUID invoiceId, String idemKey) {
        String maCanHo = cuDan.canHoCuaToi(userId);
        Invoice inv = invoices.findById(invoiceId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay hoa don"));
        if (!maCanHo.equals(inv.getApartmentCode())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "khong tim thay hoa don");
        }
        Object r = idem.chay(idemKey, "POST /invoices/toi/" + invoiceId + "/pay/momo",
                invoiceId.toString(), () -> startMoMo(invoiceId));
        return r instanceof PayResponse pr ? pr
                : new PayResponse(((com.fasterxml.jackson.databind.JsonNode) r).path("payUrl").asText());
    }

    @Transactional(readOnly = true)
    public Trang<GiaoDichResponse> lichSuCuaToi(String userId, Integer page, Integer size) {
        String maCanHo = cuDan.canHoCuaToi(userId);
        var trang = payments.findByApartmentCode(maCanHo,
                PhanTrang.doc(page, size, Sort.by(Sort.Direction.DESC, "createdAt")));
        return Trang.tu(trang, this::toGiaoDich);
    }

    /**
     * Xac nhan ket qua thanh toan. ADMIN/MANAGER xac nhan moi giao dich; RESIDENT chi
     * xac nhan giao dich thuoc can ho minh. Truoc day day la chanGhi() nen cu dan tra
     * tien xong quay ve /billing/return la nhan 403 — luong dut o buoc cuoi.
     */
    public PaymentResponse xacNhanChoCuDan(String roles, String userId, String orderId) {
        boolean quanTri = roles != null && java.util.Arrays.stream(roles.split(","))
                .map(String::trim).anyMatch(r -> r.equals("ADMIN") || r.equals("MANAGER"));
        if (!quanTri) {
            String maCanHo = cuDan.canHoCuaToi(userId);
            Payment p = payments.findByOurOrderId(orderId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay giao dich"));
            Invoice inv = invoices.findById(p.getInvoiceId())
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay giao dich"));
            if (!maCanHo.equals(inv.getApartmentCode())) {
                throw new ApiException(HttpStatus.NOT_FOUND, "khong tim thay giao dich");
            }
        }
        return confirm(orderId);
    }

    GiaoDichResponse toGiaoDich(Payment p) {
        String maHoaDon = invoices.findById(p.getInvoiceId()).map(Invoice::getCode).orElse(null);
        return new GiaoDichResponse(p.getId(), p.getInvoiceId(), maHoaDon, p.getAmount(),
                p.getMethod(), p.getStatus(), p.getOurOrderId(), p.getProviderTxnId(),
                p.getPaidAt(), p.getCreatedAt());
    }
```

Thêm `public Instant getCreatedAt() { return createdAt; }` vào `Payment.java` nếu chưa có.

Thêm import: `vn.edu.srp.common.web.PhanTrang`, `vn.edu.srp.common.web.Trang`, `org.springframework.data.domain.Sort`.

- [ ] **Step 6: Thêm endpoint vào `CuDanBillingController`**

Thêm vào `CuDanBillingController.java` (đổi `@RequestMapping` lên mức chung):

```java
@RestController
@RequestMapping("/")
public class CuDanBillingController {

    private final InvoiceService service;
    private final PaymentService payments;

    CuDanBillingController(InvoiceService service, PaymentService payments) {
        this.service = service; this.payments = payments;
    }

    @GetMapping("/invoices/toi")
    HoaDonCuaToiResponse danhSach(@RequestHeader("X-User-Id") String userId,
                                  @RequestParam(required = false) String period,
                                  @RequestParam(required = false) String status,
                                  @RequestParam(required = false) Integer page,
                                  @RequestParam(required = false) Integer size) {
        return service.hoaDonCuaToi(userId, period, status, page, size);
    }

    @GetMapping("/invoices/toi/{id}")
    InvoiceResponse chiTiet(@RequestHeader("X-User-Id") String userId, @PathVariable UUID id) {
        return service.hoaDonCuaToiChiTiet(userId, id);
    }

    @PostMapping("/invoices/toi/{id}/pay/momo")
    vn.edu.srp.billing.dto.PayResponse traTien(
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idemKey,
            @PathVariable UUID id) {
        return payments.traTienCuaToi(userId, id, idemKey);
    }

    @GetMapping("/payments/toi")
    vn.edu.srp.common.web.Trang<vn.edu.srp.billing.dto.GiaoDichResponse> lichSu(
            @RequestHeader("X-User-Id") String userId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return payments.lichSuCuaToi(userId, page, size);
    }
}
```

- [ ] **Step 7: Mở `confirm` cho cư dân**

Trong `MoMoPaymentController.java`, thay phương thức `confirm`:

```java
    @GetMapping("/payments/{orderId}/confirm")
    PaymentResponse confirm(@RequestHeader("X-Roles") String roles,
                            @RequestHeader(value = "X-User-Id", required = false) String userId,
                            @PathVariable String orderId) {
        return service.xacNhanChoCuDan(roles, userId, orderId);
    }
```

Thêm `Idempotency-Key` cho ghi nhận thủ công (lỗi 3 ở spec §1.3). Trong `PaymentService.java`, thêm phương thức bọc:

```java
    /** Admin bam "ghi nhan da thu" hai lan truoc day tao hai payment SUCCEEDED -> thu thua tien. */
    public PaymentResponse ghiNhanThuCong(UUID invoiceId, RecordPaymentRequest req, String idemKey) {
        Object r = idem.chay(idemKey, "POST /invoices/" + invoiceId + "/payments",
                invoiceId + ":" + req.amount(), () -> recordManual(invoiceId, req));
        if (r instanceof PaymentResponse pr) return pr;
        var n = (com.fasterxml.jackson.databind.JsonNode) r;
        return new PaymentResponse(
                UUID.fromString(n.path("id").asText()), n.path("amount").asLong(),
                n.path("method").asText(), n.path("status").asText(),
                n.path("providerTxnId").asText(null),
                n.path("paidAt").isNull() ? null : Instant.parse(n.path("paidAt").asText()));
    }
```

Trong `PaymentController.java`, đổi endpoint ghi nhận thủ công sang gọi phương thức mới:

```java
    @PostMapping("/invoices/{id}/payments")
    @ResponseStatus(HttpStatus.CREATED)
    PaymentResponse ghiNhan(@RequestHeader("X-Roles") String roles,
                            @RequestHeader(value = "Idempotency-Key", required = false) String idemKey,
                            @PathVariable UUID id,
                            @Valid @RequestBody RecordPaymentRequest req) {
        InvoiceController.chanGhi(roles);
        return service.ghiNhanThuCong(id, req, idemKey);
    }
```

Đọc `PaymentController.java` trước để giữ nguyên tên tham số và annotation sẵn có.

- [ ] **Step 8: Chạy test để xác nhận nó xanh**

Run: `cd backend && ./mvnw -pl billing-service test -Dtest=CuDanThanhToanTest`
Expected: PASS — 6 test.

- [ ] **Step 9: Chạy toàn bộ test backend**

Run: `cd backend && ./mvnw test`
Expected: PASS toàn bộ 5 module.

- [ ] **Step 10: Dựng lại hệ thống và chạy smoke**

```bash
.claude/skills/run-smart-apartment-platform/dev.sh up --rebuild
.claude/skills/run-smart-apartment-platform/dev.sh smoke
```
Expected: `SMOKE PASS`.

- [ ] **Step 11: Commit**

```bash
git add backend/billing-service/src/
git commit -m "feat:[BE][Billing] Cu dan tra tien + lich su giao dich; mo confirm cho RESIDENT"
```

---

### Task 11: frontend — màn hình khoản phí của cư dân

Hiện `landingPath` đẩy RESIDENT vào `/billing` — màn quản trị của cả tòa nhà, có nút "Tạo hóa đơn" bấm vào là lỗi. Tách hẳn hai màn, không dùng chung một component cho hai vai.

**Files:**
- Create: `frontend/src/api/phiCuaToi.ts`
- Create: `frontend/src/pages/ResidentBillingPage.tsx`
- Modify: `frontend/src/auth/permissions.ts`
- Modify: `frontend/src/App.tsx`
- Modify: `frontend/src/components/Layout.tsx`
- Modify: `frontend/src/pages/BillingReturnPage.tsx`

**Interfaces:**
- Consumes: `GET /billing/invoices/toi`, `GET /billing/invoices/toi/{id}`, `POST /billing/invoices/toi/{id}/pay/momo` (header `Idempotency-Key`), `GET /billing/payments/toi` (Task 9, 10).
- Produces: route `/phi-cua-toi`.

- [ ] **Step 1: Viết module API**

Tạo `frontend/src/api/phiCuaToi.ts`:

```ts
import { apiFetch } from './client';
import type { Trang } from './trang';

export interface DongKhoanPhi {
  id: string;
  name: string;
  amount: number;
  feeTypeCode: string;
}

export interface HoaDon {
  id: string;
  code: string;
  apartmentCode: string;
  period: string;
  status: 'UNPAID' | 'PROCESSING' | 'PAID' | 'OVERDUE' | 'CANCELLED';
  issueDate: string;
  dueDate: string;
  totalAmount: number;
  note: string | null;
  items: DongKhoanPhi[];
}

export interface HoaDonCuaToi {
  apartmentCode: string;
  tongConNo: number;
  trang: Trang<HoaDon>;
}

export interface GiaoDich {
  id: string;
  invoiceId: string;
  invoiceCode: string | null;
  amount: number;
  method: 'MANUAL' | 'MOMO';
  status: 'PENDING' | 'SUCCEEDED' | 'FAILED';
  orderId: string | null;
  providerTxnId: string | null;
  paidAt: string | null;
  createdAt: string;
}

export const TEN_LOAI_PHI: Record<string, string> = {
  MANAGEMENT: 'Phí quản lý',
  PARKING: 'Phí gửi xe',
  ELECTRIC: 'Phí điện',
  WATER: 'Phí nước',
  SERVICE: 'Phí dịch vụ',
  OTHER: 'Phí khác',
};

/**
 * Idempotency-Key phải ổn định theo HÓA ĐƠN, không sinh mới mỗi lần bấm.
 * Sinh mới mỗi lần bấm thì khóa hoàn toàn vô dụng — mỗi lần bấm lại là một khóa lạ,
 * backend coi là một yêu cầu mới. Giữ ở sessionStorage tới khi thanh toán xong.
 */
function khoaIdempotency(invoiceId: string): string {
  const k = `srp.idem.${invoiceId}`;
  let v = sessionStorage.getItem(k);
  if (!v) {
    v = crypto.randomUUID();
    sessionStorage.setItem(k, v);
  }
  return v;
}

export function xoaKhoaIdempotency(invoiceId: string) {
  sessionStorage.removeItem(`srp.idem.${invoiceId}`);
}

export const phiCuaToiApi = {
  danhSach: (params: { period?: string; status?: string; page?: number; size?: number } = {}) => {
    const q = new URLSearchParams();
    if (params.period) q.set('period', params.period);
    if (params.status) q.set('status', params.status);
    if (params.page != null) q.set('page', String(params.page));
    if (params.size != null) q.set('size', String(params.size));
    const qs = q.toString();
    return apiFetch<HoaDonCuaToi>(`/billing/invoices/toi${qs ? `?${qs}` : ''}`);
  },

  chiTiet: (id: string) => apiFetch<HoaDon>(`/billing/invoices/toi/${id}`),

  traMoMo: (id: string) =>
    apiFetch<{ payUrl: string }>(`/billing/invoices/toi/${id}/pay/momo`, {
      method: 'POST',
      headers: { 'Idempotency-Key': khoaIdempotency(id) },
    }),

  lichSu: (page = 0, size = 50) =>
    apiFetch<Trang<GiaoDich>>(`/billing/payments/toi?page=${page}&size=${size}`),
};
```

- [ ] **Step 2: Kiểm tra chữ ký `apiFetch`**

Run: `sed -n '75,115p' frontend/src/api/client.ts`
Expected: thấy chữ ký `apiFetch<T>(path: string, init?: RequestInit): Promise<T>`. Nếu khác (ví dụ nhận object options), sửa `phiCuaToi.ts` cho khớp — **không** đổi `client.ts`.

- [ ] **Step 3: Sửa bảng phân quyền**

Trong `frontend/src/auth/permissions.ts`:

```ts
export const ROUTE_ROLES: Record<string, string[]> = {
  '/accounts': ['ADMIN'],
  '/residents': ['ADMIN', 'MANAGER'],
  '/apartments': ['ADMIN', 'MANAGER'],
  '/households': ['ADMIN', 'MANAGER'],
  '/vehicles': ['ADMIN', 'MANAGER'],
  '/billing': ['ADMIN', 'MANAGER'],
  '/phi-cua-toi': ['RESIDENT'],
  '/cameras': ['ADMIN', 'MANAGER', 'SECURITY'],
  '/profile': [], // rỗng = mọi vai trò đã đăng nhập
};
```

Và sửa `landingPath` để cư dân về đúng màn của mình:

```ts
export function landingPath(roles: string[]): string {
  const order = ['/accounts', '/residents', '/phi-cua-toi', '/billing', '/cameras'];
  return order.find(p => canSee(p, roles)) ?? '/profile';
}
```

Thứ tự đặt `/phi-cua-toi` **trước** `/billing`: ADMIN/MANAGER đã dừng ở `/accounts` hoặc `/residents`, nên chỉ RESIDENT chạm tới mục này.

- [ ] **Step 4: Viết màn hình**

Tạo `frontend/src/pages/ResidentBillingPage.tsx`:

```tsx
import { useEffect, useState } from 'react';
import {
  phiCuaToiApi, TEN_LOAI_PHI, xoaKhoaIdempotency,
  type GiaoDich, type HoaDon, type HoaDonCuaToi,
} from '../api/phiCuaToi';
import { ApiError } from '../api/client';

const TEN_TRANG_THAI: Record<HoaDon['status'], string> = {
  UNPAID: 'Chưa thanh toán',
  PROCESSING: 'Đang xử lý',
  PAID: 'Đã thanh toán',
  OVERDUE: 'Quá hạn',
  CANCELLED: 'Đã hủy',
};

const tien = (v: number) => v.toLocaleString('vi-VN') + ' đ';

export default function ResidentBillingPage() {
  const [tab, setTab] = useState<'phi' | 'giaoDich'>('phi');
  const [duLieu, setDuLieu] = useState<HoaDonCuaToi | null>(null);
  const [giaoDich, setGiaoDich] = useState<GiaoDich[]>([]);
  const [loi, setLoi] = useState<string | null>(null);
  const [dangTra, setDangTra] = useState<string | null>(null);

  useEffect(() => {
    phiCuaToiApi.danhSach()
      .then(setDuLieu)
      .catch((e: unknown) => setLoi(e instanceof ApiError ? e.detail : 'Không tải được khoản phí'));
  }, []);

  useEffect(() => {
    if (tab !== 'giaoDich') return;
    phiCuaToiApi.lichSu()
      .then(t => setGiaoDich(t.items))
      .catch((e: unknown) => setLoi(e instanceof ApiError ? e.detail : 'Không tải được lịch sử'));
  }, [tab]);

  async function traTien(hd: HoaDon) {
    setLoi(null);
    setDangTra(hd.id);             // khóa nút: bấm hai lần là hai đơn nếu không chặn ở đây
    try {
      const { payUrl } = await phiCuaToiApi.traMoMo(hd.id);
      window.location.href = payUrl;
    } catch (e: unknown) {
      xoaKhoaIdempotency(hd.id);   // cho phép thử lại bằng khóa mới
      setLoi(e instanceof ApiError ? e.detail : 'Không tạo được đơn thanh toán');
      setDangTra(null);
    }
  }

  if (loi && !duLieu) return <p role="alert">{loi}</p>;
  if (!duLieu) return <p>Đang tải…</p>;

  return (
    <div>
      <h1>Phí &amp; Hóa đơn của tôi</h1>
      <p>
        Căn hộ <strong>{duLieu.apartmentCode}</strong> · Còn nợ{' '}
        <strong>{tien(duLieu.tongConNo)}</strong>
      </p>

      <nav>
        <button onClick={() => setTab('phi')} disabled={tab === 'phi'}>Khoản phí</button>
        <button onClick={() => setTab('giaoDich')} disabled={tab === 'giaoDich'}>
          Lịch sử giao dịch
        </button>
      </nav>

      {loi && <p role="alert">{loi}</p>}

      {tab === 'phi' && (
        <ul>
          {duLieu.trang.items.map(hd => (
            <li key={hd.id}>
              <h2>Kỳ {hd.period} — {hd.code}</h2>
              <p>
                {TEN_TRANG_THAI[hd.status]} · Hạn {hd.dueDate} · {tien(hd.totalAmount)}
              </p>
              <table>
                <tbody>
                  {hd.items.map(d => (
                    <tr key={d.id}>
                      <td>{TEN_LOAI_PHI[d.feeTypeCode] ?? d.feeTypeCode}</td>
                      <td>{d.name}</td>
                      <td>{tien(d.amount)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
              {(hd.status === 'UNPAID' || hd.status === 'OVERDUE') && (
                <button onClick={() => traTien(hd)} disabled={dangTra === hd.id}>
                  {dangTra === hd.id ? 'Đang chuyển tới MoMo…' : 'Thanh toán MoMo'}
                </button>
              )}
              {hd.status === 'PROCESSING' && <p>Đang chờ kết quả từ cổng thanh toán…</p>}
            </li>
          ))}
          {duLieu.trang.items.length === 0 && <li>Chưa có khoản phí nào.</li>}
        </ul>
      )}

      {tab === 'giaoDich' && (
        <table>
          <thead>
            <tr>
              <th>Thời gian</th><th>Hóa đơn</th><th>Số tiền</th>
              <th>Phương thức</th><th>Mã giao dịch</th><th>Trạng thái</th>
            </tr>
          </thead>
          <tbody>
            {giaoDich.map(g => (
              <tr key={g.id}>
                <td>{g.paidAt ?? g.createdAt}</td>
                <td>{g.invoiceCode}</td>
                <td>{tien(g.amount)}</td>
                <td>{g.method}</td>
                <td>{g.providerTxnId ?? g.orderId}</td>
                <td>{g.status}</td>
              </tr>
            ))}
            {giaoDich.length === 0 && <tr><td colSpan={6}>Chưa có giao dịch nào.</td></tr>}
          </tbody>
        </table>
      )}
    </div>
  );
}
```

- [ ] **Step 5: Khai báo route**

Trong `frontend/src/App.tsx`, thêm import và route (đặt cạnh route `/billing`, bọc `RequireRole` giống các route khác):

```tsx
import ResidentBillingPage from './pages/ResidentBillingPage';
```

```tsx
        <Route path="/phi-cua-toi" element={<RequireRole path="/phi-cua-toi"><ResidentBillingPage /></RequireRole>} />
```

Đọc cách các route hiện có bọc `RequireRole` trong `App.tsx` và làm **đúng khuôn đó** — chữ ký prop có thể khác (`path` hoặc `roles`).

- [ ] **Step 6: Thêm mục menu**

Trong `frontend/src/components/Layout.tsx`, thêm vào mảng menu (khoảng dòng 48–56):

```tsx
  { path: '/phi-cua-toi', label: 'Phí của tôi' },
```

Đặt đúng định dạng phần tử của mảng đó (một số mục có thêm icon) — đọc các phần tử sẵn có rồi làm theo. `canSee` sẽ tự ẩn mục này với ADMIN/MANAGER.

- [ ] **Step 7: Cho cư dân dùng được trang quay về**

Trong `frontend/src/pages/BillingReturnPage.tsx`, sau khi confirm xong, điều hướng theo vai trò thay vì cố định về `/billing`, và xóa khóa idempotency:

```tsx
import { xoaKhoaIdempotency } from '../api/phiCuaToi';
import { landingPath } from '../auth/permissions';
import { useAuth } from '../auth/useAuth';
```

Trong nhánh xử lý xong (thay đường dẫn cố định `/billing`):

```tsx
  const { user } = useAuth();
  // ...
  if (ketQua?.invoiceId) xoaKhoaIdempotency(ketQua.invoiceId);
  const ve = landingPath(user?.roles ?? []);
```

Đọc file trước để biết tên biến kết quả thật; nếu response confirm không có `invoiceId` thì bỏ dòng `xoaKhoaIdempotency` và thay bằng `sessionStorage.clear()` chỉ cho các khóa có tiền tố `srp.idem.`.

- [ ] **Step 8: Kiểm tra biên dịch**

Run: `cd frontend && npm run build`
Expected: build thành công, không lỗi TypeScript.

- [ ] **Step 9: Dựng hệ thống và xem thật**

```bash
.claude/skills/run-smart-apartment-platform/dev.sh up --rebuild
.claude/skills/run-smart-apartment-platform/dev.sh smoke
node .claude/skills/run-smart-apartment-platform/ui.mjs /billing
```
Expected: `SMOKE PASS`; ảnh `/billing` vẫn là màn quản trị bình thường.

- [ ] **Step 10: Kiểm chứng luồng cư dân từ đầu tới cuối**

```bash
# Tao tai khoan cu dan moi qua gateway (co du 4 truong bat buoc)
curl -s -X POST http://localhost:8080/api/v1/identity/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"username":"cudan_test","password":"MatKhau12345","fullName":"Nguyen Van Test",
       "email":"test@srp.local","idCard":"012345678999","apartmentCode":"A1-101",
       "block":"A1","gender":"MALE"}' | head -5

# Cho outbox day su kien roi kiem tra ban doc cuc bo o billing
sleep 5
docker exec srp-postgres psql -U srp_admin -d srp -tAc \
  "select user_id, apartment_code from billing.resident_read"
```
Expected: `resident_read` có đúng một dòng với `apartment_code = A1-101`. Nếu rỗng, xem `dev.sh logs billing-service` và `dev.sh logs residence-service`.

- [ ] **Step 11: Commit**

`frontend/` là **repo git riêng** và bị `.gitignore` của repo gốc loại ra (dòng 33), nên
`git add frontend/src/` từ repo gốc sẽ không commit được gì. Phải commit **bên trong** nó,
và tạo nhánh mới cho khớp tên nhánh backend (repo frontend đang ở `feat/billing-momo` sót
lại từ đợt trước):

```bash
cd frontend
git checkout -b feat/billing-payment-resident
git add src/
git commit -m "feat:[FE][Billing] Man hinh phi cua toi cho cu dan, tach khoi man quan tri"
cd ..
```

---

## Kiểm tra sau khi xong toàn bộ

Chạy lần lượt và xác nhận từng dòng:

- [ ] `cd backend && ./mvnw test` → PASS toàn bộ 5 module
- [ ] `cd frontend && npm run build` → không lỗi TypeScript
- [ ] `.claude/skills/run-smart-apartment-platform/dev.sh up --rebuild` → 5 dịch vụ + frontend UP
- [ ] `.claude/skills/run-smart-apartment-platform/dev.sh smoke` → `SMOKE PASS`
- [ ] Đăng nhập bằng tài khoản cư dân → vào thẳng `/phi-cua-toi`, thấy đúng căn hộ của mình
- [ ] Bấm "Thanh toán MoMo" nhiều lần / F5 / mở hai tab → kiểm tra chỉ một đơn PENDING:
  ```bash
  docker exec srp-postgres psql -U srp_admin -d srp -tAc \
    "select invoice_id, count(*) from billing.payment
     where status='PENDING' and method='MOMO' group by invoice_id having count(*) > 1"
  ```
  Expected: **không dòng nào**.

## Cố ý hoãn lại

Spec §5 nhắc khóa Redis `SET NX EX 10` trên `invoice_id` để cắt burst trước khi chạm DB.
**Không có task nào làm việc này, và đó là cố ý:** nó là lớp tối ưu chứ không phải lớp
đúng đắn — tính đúng đắn đã nằm trọn ở partial unique index (Task 6) và khóa bi quan
(Task 7). Thêm Redis vào lúc này chỉ làm tăng số thành phần phải hiểu mà không chặn thêm
được lỗi nào. Nếu đo được nghẽn thật ở DB thì mở task riêng.

## Đối chiếu với spec

| Mục spec | Task |
|---|---|
| §3 nối tài khoản ↔ căn hộ | 1, 2, 3 |
| §4 `resident.user_id`, `identity_event_dlq` | 1 |
| §4 `resident_read` | 3 |
| §4 `fee_type`, `invoice_item.fee_type_code` | 4 |
| §4 trạng thái `PROCESSING` | 5 |
| §5 Lớp 1 partial unique index | 6 |
| §5 Lớp 2 tái dùng đơn đang chờ | 6 |
| §5 Lớp 3 `Idempotency-Key` | 8, 10 |
| §5 tách HTTP khỏi transaction | 6 |
| §5 IPN mồ côi | 7 |
| §5b ranh giới transaction, khóa bi quan | 6, 7 |
| §6 API `/toi` | 9, 10 |
| §6 mở `confirm` cho RESIDENT (lỗi 4) | 10 |
| §6 `recordManual` nhận `Idempotency-Key` (lỗi 3) | 10 |
| §7 máy trạng thái + job `OVERDUE` | 5, 7 |
| §8 giao diện | 11 |
| §9 test 1,2,4 | 6 |
| §9 test 3,5,8,11,12 | 7 |
| §9 test 6 | 9 |
| §9 test 7 | 8 |
| §9 test 9 | 5 |
| §9 test 10 | 3 |
