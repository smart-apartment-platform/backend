# Phí & Hóa đơn + MoMo sandbox — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Dựng nghiệp vụ hóa đơn thật trong `billing-service` (PostgreSQL nguồn chân lý), thêm thanh toán MoMo sandbox xác nhận qua Query API, nối frontend `/billing` vào backend thật.

**Architecture:** Java/Spring Boot theo đúng lệ `residence-service`: entity JPA + Flyway, phân quyền ghi ở tầng dịch vụ qua header `X-Roles`, sự kiện qua Transactional Outbox. MoMo trừu tượng hóa sau interface `PaymentGateway`; xác nhận thanh toán lấy MoMo Query API làm nguồn chân lý, IPN là đường phụ, cả hai dùng chung hàm `settle` idempotent. Billing consume `apartment.events` dựng bản đọc cục bộ `apartment_read` (consumer Kafka đầu tiên của hệ thống).

**Tech Stack:** Java 21, Spring Boot 3.5, Spring Kafka, Flyway, PostgreSQL, JUnit 5 + Mockito + MockMvc, React 19 + Vite.

## Global Constraints

- Tiền lưu **VND đầy đủ** (BIGINT) trong DB; frontend chia 1000 khi hiển thị (nhãn "k").
- **Không FK xuyên schema**: kiểm `apartment_code` tồn tại ở tầng dịch vụ, không đặt FK tới residence.
- Mọi lệnh ghi tài chính → `outbox.record(...)` **cùng transaction** (`OutboxRecorder` yêu cầu `Propagation.MANDATORY`).
- Phân quyền ghi (ADMIN/MANAGER) làm ở tầng dịch vụ đọc `X-Roles` — gateway KHÔNG chặn ghi cho `billing/**`.
- Verify HMAC-SHA256 mọi phản hồi MoMo; không tin `amount`/`resultCode` từ client; settle idempotent theo `our_order_id`.
- Creds MoMo qua biến môi trường, **không commit**; placeholder trong `.env.example`.
- Commit message theo repo: `<type>:[BE][Billing] mô tả ngắn`.
- Package gốc: `vn.edu.srp.billing`.

---

## File Structure

```
backend/billing-service/src/main/
  resources/db/migration/V2__billing.sql          ← bảng invoice, invoice_item, payment, apartment_read
  resources/application.yml                        ← thêm khối srp.momo.*
  java/vn/edu/srp/billing/
    Invoice.java InvoiceItem.java Payment.java ApartmentRead.java   ← entity
    InvoiceRepository.java InvoiceItemRepository.java PaymentRepository.java ApartmentReadRepository.java
    InvoiceService.java                            ← CRUD + generate + settle
    PaymentService.java                            ← thủ công + MoMo pay/confirm/ipn
    InvoiceController.java PaymentController.java
    BillingEvent.java                              ← DomainEvent → billing.events
    ApartmentEventListener.java                    ← @KafkaListener apartment.events
    ApiException.java ApiExceptionHandler.java     ← sao từ residence-service
    payment/PaymentGateway.java payment/MoMoGateway.java payment/MoMoProperties.java
    dto/*.java
backend/api-gateway/.../config/SecurityConfig.java ← thêm IPN vào PUBLIC_PATHS
frontend/src/api/invoices.ts                       ← thay mock
frontend/src/pages/BillingManagementPage.tsx       ← đổi import, nút MoMo
frontend/src/pages/BillingReturnPage.tsx           ← xử lý redirect-return
frontend/src/mocks/api.ts                          ← gỡ phần billing
.env.example                                       ← placeholder MoMo
docs/adr/0012-thanh-toan-momo-sandbox.md
```

---

## Task 1: ADR + cập nhật phạm vi

**Files:**
- Create: `docs/adr/0012-thanh-toan-momo-sandbox.md`
- Modify: `docs/kien-truc-he-thong.md` (mục 2.2 + Lịch sử thay đổi)

**Interfaces:**
- Consumes: —
- Produces: quyết định phạm vi được ghi nhận chính thức (không có ký hiệu code).

- [ ] **Step 1: Viết ADR**

Tạo `docs/adr/0012-thanh-toan-momo-sandbox.md`:

```markdown
# ADR 0012 — Thêm thanh toán trực tuyến MoMo sandbox

- Trạng thái: Đã chấp nhận
- Ngày: 2026-09-04
- Bối cảnh liên quan: mục 2.2 (ngoài phạm vi), Bảng chốt kiến trúc

## Bối cảnh
Mục 2.2 liệt kê "Cổng thanh toán trực tuyến (VNPay/Momo)" là ngoài phạm vi, chỉ
"ghi nhận thanh toán thủ công". Nhóm quyết định mở rộng để có một luồng thanh toán
online thật (MoMo sandbox) làm điểm nhấn thực nghiệm.

## Quyết định
Thêm MoMo sandbox như MỘT lựa chọn thanh toán, GIỮ ghi nhận thủ công làm đường nền.
Xác nhận thanh toán lấy MoMo Query API làm nguồn chân lý; IPN là đường phụ khi có tunnel.
ADMIN/MANAGER thao tác; RESIDENT tự trả để một ADR sau (cần liên kết tài khoản↔căn hộ).

## Hệ quả
- billing-service có endpoint pay/confirm/ipn; thêm dependency HTTP client gọi MoMo.
- Creds sandbox qua env, không commit.
- billing.events publish payment-received; consumer access (chặn gửi xe khi nợ) vẫn là seam.

## Các ADR liên quan
ADR 0003 (Kafka + outbox), 0004 (PostgreSQL nguồn chân lý cho tài chính).
```

- [ ] **Step 2: Cập nhật mục 2.2**

Trong `docs/kien-truc-he-thong.md`, tại dòng bảng "Cổng thanh toán trực tuyến (VNPay/Momo)", đổi lý do thành: `Đã đưa MoMo sandbox vào phạm vi — xem ADR 0012. VNPay vẫn ngoài phạm vi.` và thêm một dòng vào phần "Lịch sử thay đổi" ở cuối tài liệu: `- 2026-09-04 · ADR 0012 · thêm thanh toán MoMo sandbox vào billing-service.`

- [ ] **Step 3: Commit**

```bash
git add docs/adr/0012-thanh-toan-momo-sandbox.md docs/kien-truc-he-thong.md
git commit -m "docs:[Monorepo] ADR 0012 — them thanh toan MoMo sandbox"
```

---

## Task 2: Migration `V2__billing.sql`

**Files:**
- Create: `backend/billing-service/src/main/resources/db/migration/V2__billing.sql`

**Interfaces:**
- Consumes: hạ tầng Docker đang chạy (`dev.sh up`).
- Produces: bảng `billing.invoice`, `billing.invoice_item`, `billing.payment`, `billing.apartment_read`.

- [ ] **Step 1: Viết migration**

```sql
-- =============================================================================
-- Hoa don dich vu (muc 6.2). Tien luu DU so VND (BIGINT), giao dien tu chia 1000.
-- Khong FK xuyen schema toi residence — kiem apartment_code o tang dich vu.
-- =============================================================================

CREATE TABLE invoice (
    id             UUID         PRIMARY KEY,
    code           VARCHAR(30)  NOT NULL UNIQUE,           -- INV-2026-0001
    apartment_code VARCHAR(20)  NOT NULL,
    period         VARCHAR(7)   NOT NULL,                  -- YYYY-MM
    status         VARCHAR(20)  NOT NULL,
    issue_date     DATE         NOT NULL,
    due_date       DATE         NOT NULL,
    total_amount   BIGINT       NOT NULL,
    note           VARCHAR(500),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT invoice_status_hop_le CHECK (status IN ('UNPAID','PAID','OVERDUE','CANCELLED')),
    CONSTRAINT invoice_total_khong_am CHECK (total_amount >= 0),
    CONSTRAINT invoice_mot_ky_mot_can UNIQUE (apartment_code, period)
);
CREATE INDEX idx_invoice_apartment ON invoice (apartment_code);
CREATE INDEX idx_invoice_status ON invoice (status);

CREATE TABLE invoice_item (
    id          UUID         PRIMARY KEY,
    invoice_id  UUID         NOT NULL REFERENCES invoice(id) ON DELETE CASCADE,
    name        VARCHAR(100) NOT NULL,
    amount      BIGINT       NOT NULL,
    sort_order  SMALLINT     NOT NULL DEFAULT 0,

    CONSTRAINT invoice_item_amount_khong_am CHECK (amount >= 0)
);
CREATE INDEX idx_invoice_item_invoice ON invoice_item (invoice_id);

CREATE TABLE payment (
    id              UUID         PRIMARY KEY,
    invoice_id      UUID         NOT NULL REFERENCES invoice(id),
    amount          BIGINT       NOT NULL,
    method          VARCHAR(10)  NOT NULL,
    status          VARCHAR(10)  NOT NULL,
    our_order_id    VARCHAR(50)  UNIQUE,                   -- orderId gui MoMo; NULL voi MANUAL
    provider_txn_id VARCHAR(50),
    paid_at         TIMESTAMPTZ,
    raw_response    JSONB,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT payment_method_hop_le CHECK (method IN ('MANUAL','MOMO')),
    CONSTRAINT payment_status_hop_le CHECK (status IN ('PENDING','SUCCEEDED','FAILED')),
    CONSTRAINT payment_amount_duong  CHECK (amount > 0)
);
CREATE INDEX idx_payment_invoice ON payment (invoice_id);

-- Ban doc cuc bo (CQRS-lite, muc 5.2): billing giu ban sao danh muc can ho de tu lap
-- hoa don ma khong goi mang. Dung tu apartment.events. KHONG phai nguon chan ly.
CREATE TABLE apartment_read (
    code         VARCHAR(20)  PRIMARY KEY,
    block        VARCHAR(10),
    monthly_fee  BIGINT       NOT NULL DEFAULT 0,
    status       VARCHAR(20)  NOT NULL,
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
```

- [ ] **Step 2: Chạy service để Flyway áp migration**

Run: `.claude/skills/run-smart-apartment-platform/dev.sh up` rồi kiểm:
```bash
docker exec srp-postgres psql -U srp_admin -d srp -c "\dt billing.*"
```
Expected: thấy `invoice`, `invoice_item`, `payment`, `apartment_read`, `outbox`, `flyway_schema_history`.

- [ ] **Step 3: Commit**

```bash
git add backend/billing-service/src/main/resources/db/migration/V2__billing.sql
git commit -m "feat:[BE][Billing] V2 — bang invoice/invoice_item/payment/apartment_read"
```

---

## Task 3: Entity + Repository

**Files:**
- Create: `backend/billing-service/src/main/java/vn/edu/srp/billing/{Invoice,InvoiceItem,Payment,ApartmentRead}.java`
- Create: `backend/billing-service/.../{InvoiceRepository,InvoiceItemRepository,PaymentRepository,ApartmentReadRepository}.java`
- Copy: `ApiException.java`, `ApiExceptionHandler.java` từ `residence-service` (đổi package sang `vn.edu.srp.billing`).

**Interfaces:**
- Consumes: bảng ở Task 2.
- Produces:
  - `Invoice(String code, String apartmentCode, String period, String status, LocalDate issueDate, LocalDate dueDate, long totalAmount, String note)` — `getId():UUID`, `getCode()`, `getApartmentCode()`, `getPeriod()`, `getStatus()`, `getStatus()`, setters `setStatus/setDueDate/setNote`. Item con: `List<InvoiceItem> getItems()`.
  - `InvoiceItem(String name, long amount, short sortOrder)`.
  - `Payment(UUID invoiceId, long amount, String method, String status, String ourOrderId)` — setters `setStatus/setProviderTxnId/setPaidAt/setRawResponse`; getter `getOurOrderId()`.
  - `ApartmentRead` upsert theo `code`.
  - `InvoiceRepository extends JpaRepository<Invoice,UUID>`: `Page<Invoice> findAllBy(Pageable)`, `boolean existsByApartmentCodeAndPeriod(String,String)`, `Optional<Invoice> findByCode(String)`, `long count()`.
  - `PaymentRepository`: `Optional<Payment> findByOurOrderId(String)`, `List<Payment> findByInvoiceIdAndStatus(UUID,String)`.
  - `ApartmentReadRepository`: `List<ApartmentRead> findByStatus(String)`.

- [ ] **Step 1: Viết entity `Invoice`**

```java
package vn.edu.srp.billing;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Hoa don dich vu (bang billing.invoice — xem V2__billing.sql). */
@Entity
@Table(name = "invoice")
public class Invoice {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true)
    private String code;

    @Column(name = "apartment_code", nullable = false)
    private String apartmentCode;

    @Column(nullable = false)
    private String period;

    @Column(nullable = false)
    private String status;

    @Column(name = "issue_date", nullable = false)
    private LocalDate issueDate;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(name = "total_amount", nullable = false)
    private long totalAmount;

    private String note;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    // Item thuoc cung mot cum du lieu voi hoa don nen dung cascade + orphanRemoval.
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "invoice_id", nullable = false)
    @OrderBy("sortOrder")
    private List<InvoiceItem> items = new ArrayList<>();

    protected Invoice() { }

    Invoice(String code, String apartmentCode, String period, String status,
            LocalDate issueDate, LocalDate dueDate, long totalAmount, String note) {
        this.id = UUID.randomUUID();
        this.code = code;
        this.apartmentCode = apartmentCode;
        this.period = period;
        this.status = status;
        this.issueDate = issueDate;
        this.dueDate = dueDate;
        this.totalAmount = totalAmount;
        this.note = note;
    }

    public UUID getId() { return id; }
    public String getCode() { return code; }
    public String getApartmentCode() { return apartmentCode; }
    public String getPeriod() { return period; }
    public String getStatus() { return status; }
    public LocalDate getIssueDate() { return issueDate; }
    public LocalDate getDueDate() { return dueDate; }
    public long getTotalAmount() { return totalAmount; }
    public String getNote() { return note; }
    public Instant getCreatedAt() { return createdAt; }
    public List<InvoiceItem> getItems() { return items; }

    // Khong co setter cho id/code/apartmentCode/period — la khoa dinh danh.
    void setStatus(String status) { this.status = status; }
    void setDueDate(LocalDate dueDate) { this.dueDate = dueDate; }
    void setNote(String note) { this.note = note; }
    void setTotalAmount(long totalAmount) { this.totalAmount = totalAmount; }
    void replaceItems(List<InvoiceItem> ns) { this.items.clear(); this.items.addAll(ns); }
}
```

- [ ] **Step 2: Viết `InvoiceItem`, `Payment`, `ApartmentRead`**

```java
// InvoiceItem.java
package vn.edu.srp.billing;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "invoice_item")
public class InvoiceItem {
    @Id private UUID id;
    @Column(nullable = false) private String name;
    @Column(nullable = false) private long amount;
    @Column(name = "sort_order", nullable = false) private short sortOrder;

    protected InvoiceItem() { }
    InvoiceItem(String name, long amount, short sortOrder) {
        this.id = UUID.randomUUID(); this.name = name; this.amount = amount; this.sortOrder = sortOrder;
    }
    public UUID getId() { return id; }
    public String getName() { return name; }
    public long getAmount() { return amount; }
    public short getSortOrder() { return sortOrder; }
}
```

```java
// Payment.java
package vn.edu.srp.billing;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payment")
public class Payment {
    @Id private UUID id;
    @Column(name = "invoice_id", nullable = false) private UUID invoiceId;
    @Column(nullable = false) private long amount;
    @Column(nullable = false) private String method;   // MANUAL | MOMO
    @Column(nullable = false) private String status;   // PENDING | SUCCEEDED | FAILED
    @Column(name = "our_order_id") private String ourOrderId;
    @Column(name = "provider_txn_id") private String providerTxnId;
    @Column(name = "paid_at") private Instant paidAt;
    @JdbcTypeCode(SqlTypes.JSON) @Column(name = "raw_response") private String rawResponse;
    @Column(name = "created_at", nullable = false) private Instant createdAt = Instant.now();

    protected Payment() { }
    Payment(UUID invoiceId, long amount, String method, String status, String ourOrderId) {
        this.id = UUID.randomUUID(); this.invoiceId = invoiceId; this.amount = amount;
        this.method = method; this.status = status; this.ourOrderId = ourOrderId;
    }
    public UUID getId() { return id; }
    public UUID getInvoiceId() { return invoiceId; }
    public long getAmount() { return amount; }
    public String getMethod() { return method; }
    public String getStatus() { return status; }
    public String getOurOrderId() { return ourOrderId; }
    public String getProviderTxnId() { return providerTxnId; }
    public Instant getPaidAt() { return paidAt; }
    void setStatus(String s) { this.status = s; }
    void setProviderTxnId(String t) { this.providerTxnId = t; }
    void setPaidAt(Instant t) { this.paidAt = t; }
    void setRawResponse(String r) { this.rawResponse = r; }
}
```

```java
// ApartmentRead.java
package vn.edu.srp.billing;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "apartment_read")
public class ApartmentRead {
    @Id private String code;
    private String block;
    @Column(name = "monthly_fee", nullable = false) private long monthlyFee;
    @Column(nullable = false) private String status;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt = Instant.now();

    protected ApartmentRead() { }
    public ApartmentRead(String code, String block, long monthlyFee, String status) {
        this.code = code; this.block = block; this.monthlyFee = monthlyFee; this.status = status;
    }
    public String getCode() { return code; }
    public String getBlock() { return block; }
    public long getMonthlyFee() { return monthlyFee; }
    public String getStatus() { return status; }
    public void apply(String block, long monthlyFee, String status) {
        this.block = block; this.monthlyFee = monthlyFee; this.status = status; this.updatedAt = Instant.now();
    }
}
```

- [ ] **Step 3: Viết 4 repository**

```java
// InvoiceRepository.java
package vn.edu.srp.billing;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;
public interface InvoiceRepository extends JpaRepository<Invoice, UUID> {
    Page<Invoice> findAllBy(Pageable pageable);
    boolean existsByApartmentCodeAndPeriod(String apartmentCode, String period);
    Optional<Invoice> findByCode(String code);
}
```
```java
// PaymentRepository.java
package vn.edu.srp.billing;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
public interface PaymentRepository extends JpaRepository<Payment, UUID> {
    Optional<Payment> findByOurOrderId(String ourOrderId);
    List<Payment> findByInvoiceIdAndStatus(UUID invoiceId, String status);
}
```
```java
// InvoiceItemRepository.java
package vn.edu.srp.billing;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
public interface InvoiceItemRepository extends JpaRepository<InvoiceItem, UUID> { }
```
```java
// ApartmentReadRepository.java
package vn.edu.srp.billing;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface ApartmentReadRepository extends JpaRepository<ApartmentRead, String> {
    List<ApartmentRead> findByStatus(String status);
}
```

- [ ] **Step 4: Sao `ApiException` + `ApiExceptionHandler`**

```bash
sed 's/package vn.edu.srp.residence;/package vn.edu.srp.billing;/' \
  backend/residence-service/src/main/java/vn/edu/srp/residence/ApiException.java \
  > backend/billing-service/src/main/java/vn/edu/srp/billing/ApiException.java
sed 's/package vn.edu.srp.residence;/package vn.edu.srp.billing;/' \
  backend/residence-service/src/main/java/vn/edu/srp/residence/ApiExceptionHandler.java \
  > backend/billing-service/src/main/java/vn/edu/srp/billing/ApiExceptionHandler.java
```

- [ ] **Step 5: Build để chắc entity/JPA khớp schema**

Run: `cd backend && ./mvnw -pl billing-service -q compile`
Expected: BUILD SUCCESS (không lỗi biên dịch).

- [ ] **Step 6: Commit**

```bash
git add backend/billing-service/src/main/java/vn/edu/srp/billing/
git commit -m "feat:[BE][Billing] entity + repository hoa don, thanh toan, apartment_read"
```

---

## Task 4: DTO + `BillingEvent` + tạo/đọc/sửa hóa đơn

**Files:**
- Create: `dto/{InvoiceResponse,InvoiceItemResponse,PaymentResponse,CreateInvoiceRequest,ItemRequest,UpdateInvoiceRequest}.java`
- Create: `BillingEvent.java`, `InvoiceService.java`, `InvoiceController.java`
- Test: `src/test/java/vn/edu/srp/billing/{InvoiceServiceTest,InvoiceControllerTest}.java`

**Interfaces:**
- Consumes: repository ở Task 3, `OutboxRecorder` (common-lib), `Trang`/`PhanTrang` (common-web), `Topics.BILLING_EVENTS`.
- Produces:
  - `InvoiceService.create(CreateInvoiceRequest):InvoiceResponse`, `.get(UUID):InvoiceResponse`, `.list(String roles, Integer page, Integer size):Trang<InvoiceResponse>`, `.update(UUID, UpdateInvoiceRequest):InvoiceResponse`.
  - `BillingEvent.invoiceIssued(Invoice)`, `.paymentReceived(Invoice, Payment)`, `.overdue(Invoice)`.
  - Ký hiệu tầng dịch vụ dùng ở Task 5/6/9.

- [ ] **Step 1: Viết DTO**

```java
// dto/ItemRequest.java
package vn.edu.srp.billing.dto;
import jakarta.validation.constraints.*;
public record ItemRequest(@NotBlank @Size(max = 100) String name,
                          @PositiveOrZero long amount) { }
```
```java
// dto/CreateInvoiceRequest.java
package vn.edu.srp.billing.dto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.List;
public record CreateInvoiceRequest(
        @NotBlank @Size(max = 20) String apartmentCode,
        @NotBlank @Pattern(regexp = "\\d{4}-\\d{2}", message = "period phai dang YYYY-MM") String period,
        @NotNull LocalDate dueDate,
        @NotEmpty @Valid List<ItemRequest> items,
        @Size(max = 500) String note) { }
```
```java
// dto/UpdateInvoiceRequest.java
package vn.edu.srp.billing.dto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
public record UpdateInvoiceRequest(
        LocalDate dueDate,
        @Valid List<ItemRequest> items,   // null = giu nguyen; co gia tri = thay ca danh sach
        @Size(max = 500) String note,
        String status) { }                 // chi cho phep CANCELLED
```
```java
// dto/InvoiceItemResponse.java
package vn.edu.srp.billing.dto;
import java.util.UUID;
public record InvoiceItemResponse(UUID id, String name, long amount) { }
```
```java
// dto/PaymentResponse.java
package vn.edu.srp.billing.dto;
import java.time.Instant;
import java.util.UUID;
public record PaymentResponse(UUID id, long amount, String method, String status,
                              String providerTxnId, Instant paidAt) { }
```
```java
// dto/InvoiceResponse.java
package vn.edu.srp.billing.dto;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
public record InvoiceResponse(UUID id, String code, String apartmentCode, String period,
                              String status, LocalDate issueDate, LocalDate dueDate,
                              long totalAmount, String note,
                              List<InvoiceItemResponse> items, List<PaymentResponse> payments) { }
```

- [ ] **Step 2: Viết `BillingEvent`**

```java
package vn.edu.srp.billing;
import vn.edu.srp.common.event.DomainEvent;
import vn.edu.srp.common.event.Topics;

/** Su kien tai chinh, day len topic billing.events (muc 5.3). Consumer du kien: access
 *  (chan gui xe khi no qua han) — hien chua dau, publish lam seam. */
public record BillingEvent(String aggregateId, String eventType, Object data) implements DomainEvent {
    public static BillingEvent invoiceIssued(Invoice i) {
        return new BillingEvent(i.getId().toString(), "invoice.issued",
                new TomTat(i.getId().toString(), i.getApartmentCode(), i.getPeriod(), i.getTotalAmount(), i.getStatus()));
    }
    public static BillingEvent paymentReceived(Invoice i, Payment p) {
        return new BillingEvent(i.getId().toString(), "payment.received",
                new TomTat(i.getId().toString(), i.getApartmentCode(), i.getPeriod(), p.getAmount(), i.getStatus()));
    }
    public static BillingEvent overdue(Invoice i) {
        return new BillingEvent(i.getId().toString(), "invoice.overdue",
                new TomTat(i.getId().toString(), i.getApartmentCode(), i.getPeriod(), i.getTotalAmount(), i.getStatus()));
    }
    private record TomTat(String invoiceId, String apartmentCode, String period, long amount, String status) { }
    @Override public String topic() { return Topics.BILLING_EVENTS; }
}
```

- [ ] **Step 3: Viết test service (thất bại trước)**

`src/test/java/vn/edu/srp/billing/InvoiceServiceTest.java`:
```java
package vn.edu.srp.billing;

import org.junit.jupiter.api.*;
import org.springframework.http.HttpStatus;
import vn.edu.srp.billing.dto.*;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class InvoiceServiceTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    ApartmentReadRepository apartments = mock(ApartmentReadRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);
    InvoiceService service = new InvoiceService(invoices, payments, apartments, outbox);

    CreateInvoiceRequest hopLe() {
        return new CreateInvoiceRequest("A1-101", "2026-09", LocalDate.of(2026, 9, 15),
                List.of(new ItemRequest("Phi quan ly", 800_000), new ItemRequest("Phi gui xe", 120_000)), null);
    }

    @Test @DisplayName("tao hoa don: tong = tong item, trang thai UNPAID, phat su kien")
    void tao_tinh_tong() {
        when(apartments.findById("A1-101")).thenReturn(Optional.of(new ApartmentRead("A1-101","A1",800_000,"OCCUPIED")));
        when(invoices.existsByApartmentCodeAndPeriod("A1-101","2026-09")).thenReturn(false);
        when(invoices.count()).thenReturn(0L);
        when(invoices.save(any(Invoice.class))).thenAnswer(a -> a.getArgument(0));

        InvoiceResponse r = service.create(hopLe());

        assertThat(r.totalAmount()).isEqualTo(920_000);
        assertThat(r.status()).isEqualTo("UNPAID");
        assertThat(r.items()).hasSize(2);
        verify(outbox).record(any(BillingEvent.class));
    }

    @Test @DisplayName("can ho khong ton tai -> 400")
    void tao_can_khong_ton_tai() {
        when(apartments.findById("Z9-999")).thenReturn(Optional.empty());
        CreateInvoiceRequest req = new CreateInvoiceRequest("Z9-999","2026-09", LocalDate.now(),
                List.of(new ItemRequest("Phi", 1000)), null);
        assertThatThrownBy(() -> service.create(req))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test @DisplayName("trung can + ky -> 409")
    void tao_trung_ky() {
        when(apartments.findById("A1-101")).thenReturn(Optional.of(new ApartmentRead("A1-101","A1",800_000,"OCCUPIED")));
        when(invoices.existsByApartmentCodeAndPeriod("A1-101","2026-09")).thenReturn(true);
        assertThatThrownBy(() -> service.create(hopLe()))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test @DisplayName("list: RESIDENT khong duoc xem -> 403")
    void list_chan_resident() {
        assertThatThrownBy(() -> service.list("RESIDENT", 0, 20))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }
}
```

- [ ] **Step 4: Chạy test để chắc nó fail**

Run: `cd backend && ./mvnw -pl billing-service -q test -Dtest=InvoiceServiceTest`
Expected: FAIL — `InvoiceService` chưa tồn tại (compile error).

- [ ] **Step 5: Viết `InvoiceService`**

```java
package vn.edu.srp.billing;

import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.billing.dto.*;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.common.web.PhanTrang;
import vn.edu.srp.common.web.Trang;

import java.time.LocalDate;
import java.util.*;

@Service
public class InvoiceService {

    private static final Set<String> DUOC_XEM = Set.of("ADMIN", "MANAGER");

    private final InvoiceRepository invoices;
    private final PaymentRepository payments;
    private final ApartmentReadRepository apartments;
    private final OutboxRecorder outbox;

    InvoiceService(InvoiceRepository invoices, PaymentRepository payments,
                   ApartmentReadRepository apartments, OutboxRecorder outbox) {
        this.invoices = invoices; this.payments = payments;
        this.apartments = apartments; this.outbox = outbox;
    }

    @Transactional(readOnly = true)
    public Trang<InvoiceResponse> list(String roles, Integer page, Integer size) {
        if (docVaiTro(roles).stream().noneMatch(DUOC_XEM::contains)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen xem hoa don");
        }
        var trang = invoices.findAllBy(PhanTrang.doc(page, size, Sort.by(Sort.Direction.DESC, "createdAt")));
        return Trang.tu(trang, this::toResponse);
    }

    @Transactional(readOnly = true)
    public InvoiceResponse get(UUID id) {
        return toResponse(timHoacBaoLoi(id));
    }

    @Transactional
    public InvoiceResponse create(CreateInvoiceRequest req) {
        if (apartments.findById(req.apartmentCode()).isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "can ho khong ton tai: " + req.apartmentCode());
        }
        if (invoices.existsByApartmentCodeAndPeriod(req.apartmentCode(), req.period())) {
            throw new ApiException(HttpStatus.CONFLICT, "can ho da co hoa don ky " + req.period());
        }
        long tong = req.items().stream().mapToLong(ItemRequest::amount).sum();
        Invoice inv = new Invoice(sinhMa(), req.apartmentCode(), req.period(), "UNPAID",
                LocalDate.now(), req.dueDate(), tong, rongThanhNull(req.note()));
        napItems(inv, req.items());
        inv = invoices.save(inv);
        outbox.record(BillingEvent.invoiceIssued(inv));
        return toResponse(inv);
    }

    @Transactional
    public InvoiceResponse update(UUID id, UpdateInvoiceRequest req) {
        Invoice inv = timHoacBaoLoi(id);
        if (req.status() != null) {
            if (!"CANCELLED".equals(req.status())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "chi cho phep chuyen trang thai CANCELLED");
            }
            inv.setStatus("CANCELLED");
        }
        if (!"UNPAID".equals(inv.getStatus()) && (req.items() != null || req.dueDate() != null)) {
            throw new ApiException(HttpStatus.CONFLICT, "chi sua duoc hoa don con UNPAID");
        }
        if (req.dueDate() != null) inv.setDueDate(req.dueDate());
        if (req.note() != null) inv.setNote(rongThanhNull(req.note()));
        if (req.items() != null) {
            napItems(inv, req.items());
            inv.setTotalAmount(req.items().stream().mapToLong(ItemRequest::amount).sum());
        }
        return toResponse(inv);
    }

    // --- dung chung ---

    Invoice timHoacBaoLoi(UUID id) {
        return invoices.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay hoa don"));
    }

    private void napItems(Invoice inv, List<ItemRequest> items) {
        List<InvoiceItem> ns = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            ns.add(new InvoiceItem(items.get(i).name(), items.get(i).amount(), (short) i));
        }
        inv.replaceItems(ns);
    }

    private String sinhMa() {
        return String.format("INV-%d-%04d", LocalDate.now().getYear(), invoices.count() + 1);
    }

    InvoiceResponse toResponse(Invoice i) {
        var items = i.getItems().stream()
                .map(it -> new InvoiceItemResponse(it.getId(), it.getName(), it.getAmount())).toList();
        var pays = payments.findByInvoiceIdAndStatus(i.getId(), "SUCCEEDED").stream()
                .map(p -> new PaymentResponse(p.getId(), p.getAmount(), p.getMethod(), p.getStatus(),
                        p.getProviderTxnId(), p.getPaidAt())).toList();
        return new InvoiceResponse(i.getId(), i.getCode(), i.getApartmentCode(), i.getPeriod(),
                i.getStatus(), i.getIssueDate(), i.getDueDate(), i.getTotalAmount(), i.getNote(), items, pays);
    }

    private static String rongThanhNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static List<String> docVaiTro(String header) {
        if (header == null || header.isBlank()) return List.of();
        return Arrays.stream(header.split(",")).map(String::trim).filter(v -> !v.isEmpty()).toList();
    }
}
```

- [ ] **Step 6: Chạy test service → xanh**

Run: `cd backend && ./mvnw -pl billing-service -q test -Dtest=InvoiceServiceTest`
Expected: PASS (4 test).

- [ ] **Step 7: Viết controller + test controller**

`InvoiceController.java`:
```java
package vn.edu.srp.billing;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import vn.edu.srp.billing.dto.*;
import vn.edu.srp.common.web.Trang;
import java.util.UUID;

/** Hoa don. Gateway KHONG chan ghi cho billing/** — chan ADMIN/MANAGER o day qua X-Roles. */
@RestController
@RequestMapping("/invoices")
public class InvoiceController {

    private final InvoiceService service;
    InvoiceController(InvoiceService service) { this.service = service; }

    @GetMapping
    Trang<InvoiceResponse> list(@RequestHeader("X-Roles") String roles,
                                @RequestParam(required = false) Integer page,
                                @RequestParam(required = false) Integer size) {
        return service.list(roles, page, size);
    }

    @GetMapping("/{id}")
    InvoiceResponse get(@PathVariable UUID id) { return service.get(id); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    InvoiceResponse create(@RequestHeader("X-Roles") String roles, @Valid @RequestBody CreateInvoiceRequest req) {
        chanGhi(roles);
        return service.create(req);
    }

    @PatchMapping("/{id}")
    InvoiceResponse update(@RequestHeader("X-Roles") String roles, @PathVariable UUID id,
                           @Valid @RequestBody UpdateInvoiceRequest req) {
        chanGhi(roles);
        return service.update(id, req);
    }

    // Gateway cho RESIDENT vao billing/** ca ghi lan doc; chan ghi phai o tang dich vu.
    static void chanGhi(String roles) {
        boolean duoc = roles != null && java.util.Arrays.stream(roles.split(","))
                .map(String::trim).anyMatch(r -> r.equals("ADMIN") || r.equals("MANAGER"));
        if (!duoc) throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen ghi hoa don");
    }
}
```

`InvoiceControllerTest.java` (theo khuôn `ResidentControllerTest` — `@WebMvcTest` + `@ContextConfiguration` tường minh):
```java
package vn.edu.srp.billing;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(InvoiceController.class)
@ContextConfiguration(classes = { InvoiceController.class, ApiExceptionHandler.class })
class InvoiceControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean InvoiceService service;

    private static final String BODY = """
        {"apartmentCode":"A1-101","period":"2026-09","dueDate":"2026-09-15",
         "items":[{"name":"Phi quan ly","amount":800000}]}
        """;

    @Test @DisplayName("POST khong co ADMIN/MANAGER -> 403")
    void post_resident_403() throws Exception {
        mockMvc.perform(post("/invoices").header("X-Roles", "RESIDENT")
                .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test @DisplayName("POST voi MANAGER -> goi service")
    void post_manager_ok() throws Exception {
        mockMvc.perform(post("/invoices").header("X-Roles", "MANAGER")
                .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated());
        verify(service).create(any());
    }
}
```

- [ ] **Step 8: Chạy toàn bộ test billing → xanh**

Run: `cd backend && ./mvnw -pl billing-service -q test`
Expected: PASS (service + controller).

- [ ] **Step 9: Commit**

```bash
git add backend/billing-service/src/main/java/vn/edu/srp/billing/ backend/billing-service/src/test/
git commit -m "feat:[BE][Billing] tao/doc/sua hoa don + su kien billing.events + 6 test"
```

---

## Task 5: Sinh hóa đơn hàng loạt

**Files:**
- Modify: `InvoiceService.java` (thêm `generate`)
- Modify: `InvoiceController.java` (thêm endpoint), `dto/GenerateResponse.java`
- Test: thêm vào `InvoiceServiceTest.java`

**Interfaces:**
- Consumes: `ApartmentReadRepository.findByStatus("OCCUPIED")`, `InvoiceService` từ Task 4.
- Produces: `InvoiceService.generate(String period):GenerateResponse` với `GenerateResponse(int daTao, int boQua)`.

- [ ] **Step 1: DTO + test (fail trước)**

`dto/GenerateResponse.java`:
```java
package vn.edu.srp.billing.dto;
public record GenerateResponse(int daTao, int boQua) { }
```
Thêm test vào `InvoiceServiceTest`:
```java
    @Test @DisplayName("generate: moi can OCCUPIED mot hoa don, bo qua can da co ky do")
    void generate_idempotent() {
        when(apartments.findByStatus("OCCUPIED")).thenReturn(java.util.List.of(
                new ApartmentRead("A1-101","A1",800_000,"OCCUPIED"),
                new ApartmentRead("A1-102","A1",700_000,"OCCUPIED")));
        when(invoices.existsByApartmentCodeAndPeriod("A1-101","2026-09")).thenReturn(true);   // da co
        when(invoices.existsByApartmentCodeAndPeriod("A1-102","2026-09")).thenReturn(false);
        when(invoices.count()).thenReturn(5L);
        when(invoices.save(any(Invoice.class))).thenAnswer(a -> a.getArgument(0));

        var r = service.generate("2026-09");

        assertThat(r.daTao()).isEqualTo(1);
        assertThat(r.boQua()).isEqualTo(1);
        verify(invoices, times(1)).save(any(Invoice.class));
    }
```

- [ ] **Step 2: Chạy test → fail**

Run: `cd backend && ./mvnw -pl billing-service -q test -Dtest=InvoiceServiceTest#generate_idempotent`
Expected: FAIL — `generate` chưa có.

- [ ] **Step 3: Thêm `generate` vào `InvoiceService`**

```java
    @Transactional
    public GenerateResponse generate(String period) {
        int daTao = 0, boQua = 0;
        for (ApartmentRead a : apartments.findByStatus("OCCUPIED")) {
            if (invoices.existsByApartmentCodeAndPeriod(a.getCode(), period)) { boQua++; continue; }
            Invoice inv = new Invoice(sinhMa(), a.getCode(), period, "UNPAID",
                    LocalDate.now(), LocalDate.now().plusDays(15), a.getMonthlyFee(), null);
            inv.replaceItems(List.of(new InvoiceItem("Phi quan ly", a.getMonthlyFee(), (short) 0)));
            invoices.save(inv);
            outbox.record(BillingEvent.invoiceIssued(inv));
            daTao++;
        }
        return new GenerateResponse(daTao, boQua);
    }
```
(import `vn.edu.srp.billing.dto.GenerateResponse`.)

- [ ] **Step 4: Thêm endpoint vào `InvoiceController`**

```java
    @PostMapping("/generate")
    @ResponseStatus(HttpStatus.CREATED)
    GenerateResponse generate(@RequestHeader("X-Roles") String roles, @RequestParam String period) {
        chanGhi(roles);
        return service.generate(period);
    }
```

- [ ] **Step 5: Chạy test → xanh**

Run: `cd backend && ./mvnw -pl billing-service -q test`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add backend/billing-service/
git commit -m "feat:[BE][Billing] sinh hoa don hang loat theo ky, idempotent"
```

---

## Task 6: Thanh toán thủ công

**Files:**
- Create: `PaymentService.java`, `dto/RecordPaymentRequest.java`
- Create: `PaymentController.java`
- Test: `src/test/java/vn/edu/srp/billing/PaymentServiceTest.java`

**Interfaces:**
- Consumes: `InvoiceService.timHoacBaoLoi`, `PaymentRepository`, `OutboxRecorder`.
- Produces: `PaymentService.recordManual(UUID invoiceId, RecordPaymentRequest):PaymentResponse`; hàm dùng lại `PaymentService.chotHoaDonNeuDuTien(Invoice)`.

- [ ] **Step 1: DTO + test (fail)**

`dto/RecordPaymentRequest.java`:
```java
package vn.edu.srp.billing.dto;
import jakarta.validation.constraints.Positive;
public record RecordPaymentRequest(@Positive long amount) { }
```
`PaymentServiceTest.java`:
```java
package vn.edu.srp.billing;

import org.junit.jupiter.api.*;
import vn.edu.srp.billing.dto.RecordPaymentRequest;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class PaymentServiceTest {

    InvoiceRepository invoices = mock(InvoiceRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    OutboxRecorder outbox = mock(OutboxRecorder.class);
    // MoMoGateway chua can o day; truyen null vi luong thu cong khong dung.
    PaymentService service = new PaymentService(invoices, payments, outbox, null, new com.fasterxml.jackson.databind.ObjectMapper());

    Invoice unpaid(long total) {
        Invoice i = new Invoice("INV-2026-0001","A1-101","2026-09","UNPAID",
                LocalDate.now(), LocalDate.now().plusDays(15), total, null);
        return i;
    }

    @Test @DisplayName("tra du tien -> payment SUCCEEDED + hoa don PAID + su kien")
    void tra_du_chot_paid() {
        Invoice inv = unpaid(920_000);
        when(invoices.findById(any())).thenReturn(Optional.of(inv));
        when(payments.findByInvoiceIdAndStatus(inv.getId(), "SUCCEEDED")).thenReturn(List.of());
        when(payments.save(any(Payment.class))).thenAnswer(a -> a.getArgument(0));

        var r = service.recordManual(inv.getId(), new RecordPaymentRequest(920_000));

        assertThat(r.status()).isEqualTo("SUCCEEDED");
        assertThat(inv.getStatus()).isEqualTo("PAID");
        verify(outbox).record(any(BillingEvent.class));
    }
}
```

- [ ] **Step 2: Chạy test → fail**

Run: `cd backend && ./mvnw -pl billing-service -q test -Dtest=PaymentServiceTest`
Expected: FAIL — `PaymentService` chưa có.

- [ ] **Step 3: Viết `PaymentService` (phần thủ công + hàm chốt dùng lại)**

```java
package vn.edu.srp.billing;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.billing.dto.*;
import vn.edu.srp.billing.payment.PaymentGateway;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.Instant;
import java.util.UUID;

@Service
public class PaymentService {

    private final InvoiceRepository invoices;
    private final PaymentRepository payments;
    private final OutboxRecorder outbox;
    private final PaymentGateway momo;      // dung o Task 9; luong thu cong khong cham toi
    private final ObjectMapper json;

    PaymentService(InvoiceRepository invoices, PaymentRepository payments, OutboxRecorder outbox,
                   PaymentGateway momo, ObjectMapper json) {
        this.invoices = invoices; this.payments = payments; this.outbox = outbox;
        this.momo = momo; this.json = json;
    }

    @Transactional
    public PaymentResponse recordManual(UUID invoiceId, RecordPaymentRequest req) {
        Invoice inv = invoices.findById(invoiceId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay hoa don"));
        Payment p = new Payment(inv.getId(), req.amount(), "MANUAL", "SUCCEEDED", null);
        p.setPaidAt(Instant.now());
        p = payments.save(p);
        chotHoaDonNeuDuTien(inv, p);
        return toResponse(p);
    }

    /** Cong tong payment SUCCEEDED; du total thi hoa don -> PAID va phat payment.received. */
    void chotHoaDonNeuDuTien(Invoice inv, Payment vuaLuu) {
        long daTra = payments.findByInvoiceIdAndStatus(inv.getId(), "SUCCEEDED").stream()
                .mapToLong(Payment::getAmount).sum() + vuaLuu.getAmount();
        // vuaLuu co the chua nam trong ket qua findBy... (cung transaction, tuy flush) — cong tay cho chac.
        if (!"PAID".equals(inv.getStatus()) && daTra >= inv.getTotalAmount()) {
            inv.setStatus("PAID");
            outbox.record(BillingEvent.paymentReceived(inv, vuaLuu));
        }
    }

    static PaymentResponse toResponse(Payment p) {
        return new PaymentResponse(p.getId(), p.getAmount(), p.getMethod(), p.getStatus(),
                p.getProviderTxnId(), p.getPaidAt());
    }
}
```

> Lưu ý: trong `chotHoaDonNeuDuTien`, `payments.findByInvoiceIdAndStatus` có thể đã gồm `vuaLuu` nếu Hibernate đã flush. Để test đơn giản và tránh đếm đôi khi chạy thật, viết lại cho chắc ở Step 5.

- [ ] **Step 4: Chạy test → xanh (có thể lệch nếu đếm đôi)**

Run: `cd backend && ./mvnw -pl billing-service -q test -Dtest=PaymentServiceTest`
Expected: PASS. Nếu lệch do đếm đôi, sang Step 5.

- [ ] **Step 5: Sửa `chotHoaDonNeuDuTien` để không đếm đôi**

Thay thân hàm bằng bản chỉ dựa trên repository (đã gồm bản vừa lưu vì cùng transaction, Hibernate flush trước query):
```java
    void chotHoaDonNeuDuTien(Invoice inv, Payment vuaLuu) {
        long daTra = payments.findByInvoiceIdAndStatus(inv.getId(), "SUCCEEDED").stream()
                .mapToLong(Payment::getAmount).sum();
        if (!"PAID".equals(inv.getStatus()) && daTra >= inv.getTotalAmount()) {
            inv.setStatus("PAID");
            outbox.record(BillingEvent.paymentReceived(inv, vuaLuu));
        }
    }
```
Và trong test `tra_du_chot_paid`, sửa mock để `findByInvoiceIdAndStatus(...,"SUCCEEDED")` trả về `List.of(p)` sau khi lưu — mô phỏng flush:
```java
        when(payments.save(any(Payment.class))).thenAnswer(a -> {
            Payment p = a.getArgument(0);
            when(payments.findByInvoiceIdAndStatus(inv.getId(), "SUCCEEDED")).thenReturn(List.of(p));
            return p;
        });
```
Run lại: `./mvnw -pl billing-service -q test -Dtest=PaymentServiceTest` → PASS.

- [ ] **Step 6: Viết `PaymentController` (chỉ endpoint thủ công lúc này)**

```java
package vn.edu.srp.billing;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import vn.edu.srp.billing.dto.*;
import java.util.UUID;

@RestController
@RequestMapping("/invoices/{invoiceId}/payments")
public class PaymentController {
    private final PaymentService service;
    PaymentController(PaymentService service) { this.service = service; }

    @PostMapping
    PaymentResponse record(@RequestHeader("X-Roles") String roles,
                           @PathVariable UUID invoiceId, @Valid @RequestBody RecordPaymentRequest req) {
        InvoiceController.chanGhi(roles);
        return service.recordManual(invoiceId, req);
    }
}
```

- [ ] **Step 7: Chạy toàn bộ test → xanh, rồi commit**

Run: `cd backend && ./mvnw -pl billing-service -q test`
Expected: PASS.
```bash
git add backend/billing-service/
git commit -m "feat:[BE][Billing] ghi nhan thanh toan thu cong + chot hoa don"
```

---

## Task 7: Consumer `apartment.events` → `apartment_read`

**Files:**
- Create: `ApartmentEventListener.java`
- Test: `src/test/java/vn/edu/srp/billing/ApartmentEventListenerTest.java`

**Interfaces:**
- Consumes: message JSON trên topic `apartment.events` (publisher là residence; payload gồm `apartmentId, code, status, monthlyFee` — xem `ApartmentEvent.TomTat` bên residence, cộng `schemaVersion`, `eventType`, `aggregateId`).
- Produces: cập nhật bảng `apartment_read`. Đây là **`@KafkaListener` đầu tiên của hệ thống**.

> Lưu ý payload: residence gửi `TomTat(apartmentId, code, status, monthlyFee)` cho create/update, `eventType` ∈ `apartment.registered|apartment.updated|apartment.deleted`. Listener chỉ cần `code`, `status`, `monthlyFee`; `block` suy từ `code` (phần trước dấu `-`).

- [ ] **Step 1: Viết test**

```java
package vn.edu.srp.billing;

import org.junit.jupiter.api.*;
import java.util.Optional;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ApartmentEventListenerTest {

    ApartmentReadRepository repo = mock(ApartmentReadRepository.class);
    ApartmentEventListener listener = new ApartmentEventListener(repo,
            new com.fasterxml.jackson.databind.ObjectMapper());

    @Test @DisplayName("registered: tao moi apartment_read")
    void registered_tao_moi() {
        when(repo.findById("A1-101")).thenReturn(Optional.empty());
        String msg = """
            {"eventType":"apartment.registered","aggregateId":"x","schemaVersion":1,
             "data":{"apartmentId":"x","code":"A1-101","status":"OCCUPIED","monthlyFee":3500000}}
            """;
        listener.onMessage(msg);
        verify(repo).save(argThat(a ->
            a.getCode().equals("A1-101") && a.getMonthlyFee() == 3_500_000 && a.getStatus().equals("OCCUPIED")
            && a.getBlock().equals("A1")));
    }

    @Test @DisplayName("updated: cap nhat ban ghi cu")
    void updated_cap_nhat() {
        ApartmentRead cu = new ApartmentRead("A1-101","A1",3_500_000,"OCCUPIED");
        when(repo.findById("A1-101")).thenReturn(Optional.of(cu));
        String msg = """
            {"eventType":"apartment.updated","data":{"code":"A1-101","status":"MAINTENANCE","monthlyFee":3500000}}
            """;
        listener.onMessage(msg);
        assertThat(cu.getStatus()).isEqualTo("MAINTENANCE");
        verify(repo).save(cu);
    }
}
```

- [ ] **Step 2: Chạy test → fail**

Run: `cd backend && ./mvnw -pl billing-service -q test -Dtest=ApartmentEventListenerTest`
Expected: FAIL — `ApartmentEventListener` chưa có.

- [ ] **Step 3: Viết listener**

```java
package vn.edu.srp.billing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.event.Topics;

/** Consumer dau tien cua he thong: dung ban doc cuc bo danh muc can ho tu apartment.events. */
@Component
public class ApartmentEventListener {

    private final ApartmentReadRepository repo;
    private final ObjectMapper json;

    ApartmentEventListener(ApartmentReadRepository repo, ObjectMapper json) {
        this.repo = repo; this.json = json;
    }

    @KafkaListener(topics = Topics.APARTMENT_EVENTS, groupId = "billing-service")
    @Transactional
    public void onMessage(String message) {
        try {
            JsonNode root = json.readTree(message);
            JsonNode d = root.path("data");
            String code = d.path("code").asText(null);
            if (code == null) return;
            String eventType = root.path("eventType").asText("");
            if (eventType.endsWith("deleted")) { repo.deleteById(code); return; }

            String status = d.path("status").asText("VACANT");
            long fee = d.path("monthlyFee").asLong(0);
            String block = code.contains("-") ? code.substring(0, code.indexOf('-')) : null;

            ApartmentRead a = repo.findById(code).orElse(null);
            if (a == null) {
                repo.save(new ApartmentRead(code, block, fee, status));
            } else {
                a.apply(block, fee, status);
                repo.save(a);
            }
        } catch (Exception e) {
            // Khong nem tiep: mot message hong khong duoc chan ca consumer group.
            // Ghi log de truy vet (dung logger cua service, khong hardcode System.out).
            throw new RuntimeException("apartment.events khong xu ly duoc: " + message, e);
        }
    }
}
```

> Ghi chú vận hành cho người thực thi: vì `auto-offset-reset: earliest` (đã có trong `application.yml`), lần đầu chạy consumer sẽ đọc lại toàn bộ `apartment.events` đã có trong Kafka → `apartment_read` được nạp đầy. Nếu Kafka đã dọn log cũ, tạo/sửa một căn hộ bất kỳ trong residence để phát lại sự kiện.

- [ ] **Step 4: Chạy test → xanh**

Run: `cd backend && ./mvnw -pl billing-service -q test -Dtest=ApartmentEventListenerTest`
Expected: PASS.

- [ ] **Step 5: Kiểm chứng chạy thật (thủ công)**

```bash
.claude/skills/run-smart-apartment-platform/dev.sh up
# tao/sua mot can ho qua residence de phat apartment.events, roi:
docker exec srp-postgres psql -U srp_admin -d srp -c "select code, monthly_fee, status from billing.apartment_read order by code limit 5;"
```
Expected: `apartment_read` có dữ liệu căn hộ.

- [ ] **Step 6: Commit**

```bash
git add backend/billing-service/
git commit -m "feat:[BE][Billing] consumer apartment.events dung apartment_read (consumer dau tien)"
```

---

## Task 8: `PaymentGateway` + `MoMoGateway`

**Files:**
- Create: `payment/PaymentGateway.java`, `payment/MoMoGateway.java`, `payment/MoMoProperties.java`
- Modify: `application.yml` (khối `srp.momo.*`), `.env.example`
- Test: `src/test/java/vn/edu/srp/billing/payment/MoMoGatewayTest.java`

**Interfaces:**
- Consumes: `RestClient` (Spring), `MoMoProperties`.
- Produces:
  - `PaymentGateway.createPayment(String orderId, long amount, String orderInfo):CreateResult` với `CreateResult(String payUrl, String rawResponse)`.
  - `PaymentGateway.queryStatus(String orderId):MoMoResult` với `MoMoResult(boolean verified, int resultCode, String transId, long amount, String rawResponse)`.
  - `PaymentGateway.verifyIpn(Map<String,String> body):MoMoResult`.
  - `MoMoGateway.kyHmac(String rawData):String` (public để test vector).

- [ ] **Step 1: `MoMoProperties` + cấu hình**

`payment/MoMoProperties.java`:
```java
package vn.edu.srp.billing.payment;
import org.springframework.boot.context.properties.ConfigurationProperties;
@ConfigurationProperties(prefix = "srp.momo")
public record MoMoProperties(String endpoint, String partnerCode, String accessKey,
                             String secretKey, String redirectUrl, String ipnUrl) { }
```
Thêm vào `application.yml`:
```yaml
srp:
  momo:
    endpoint: ${MOMO_ENDPOINT:https://test-payment.momo.vn/v2/gateway/api}
    partner-code: ${MOMO_PARTNER_CODE:}
    access-key: ${MOMO_ACCESS_KEY:}
    secret-key: ${MOMO_SECRET_KEY:}
    redirect-url: ${MOMO_REDIRECT_URL:http://localhost:5173/billing/return}
    ipn-url: ${MOMO_IPN_URL:http://localhost:8080/api/v1/billing/payments/momo/ipn}
```
Thêm `@ConfigurationPropertiesScan` vào `BillingServiceApplication` (nếu chưa có), và trong `.env.example`:
```dotenv
# --- MoMo sandbox (ADR 0012) — DEV ONLY, khong commit gia tri that ---
MOMO_PARTNER_CODE=
MOMO_ACCESS_KEY=
MOMO_SECRET_KEY=
```

- [ ] **Step 2: `PaymentGateway` interface**

```java
package vn.edu.srp.billing.payment;
import java.util.Map;
public interface PaymentGateway {
    CreateResult createPayment(String orderId, long amount, String orderInfo);
    MoMoResult queryStatus(String orderId);
    MoMoResult verifyIpn(Map<String, String> body);

    record CreateResult(String payUrl, String rawResponse) { }
    record MoMoResult(boolean verified, int resultCode, String transId, long amount, String rawResponse) { }
}
```

- [ ] **Step 3: Test chữ ký (fail trước)**

`payment/MoMoGatewayTest.java`:
```java
package vn.edu.srp.billing.payment;

import org.junit.jupiter.api.*;
import static org.assertj.core.api.Assertions.assertThat;

class MoMoGatewayTest {

    // secretKey test cong khai cua MoMo sandbox
    MoMoProperties props = new MoMoProperties("https://test-payment.momo.vn/v2/gateway/api",
            "MOMO", "F8BBA842ECF85", "K951B6PE1waDMi640xX08PD3vg6EkVlz", "http://x/return", "http://x/ipn");
    MoMoGateway gw = new MoMoGateway(props, null, new com.fasterxml.jackson.databind.ObjectMapper());

    @Test @DisplayName("HMAC-SHA256 dung vector chuan")
    void hmac_dung() {
        // rawData don gian, chu ky doi chieu tinh san bang cong cu ngoai
        String raw = "accessKey=F8BBA842ECF85&amount=1000";
        String sig = gw.kyHmac(raw);
        // gia tri tinh truoc bang HMAC-SHA256(raw, secretKey) — thay bang gia tri that khi viet
        assertThat(sig).isEqualTo("<HMAC_HEX_TINH_TRUOC>");
    }
}
```
> Người thực thi: tính `<HMAC_HEX_TINH_TRUOC>` bằng:
> ```bash
> printf 'accessKey=F8BBA842ECF85&amount=1000' | openssl dgst -sha256 -hmac 'K951B6PE1waDMi640xX08PD3vg6EkVlz'
> ```
> rồi dán giá trị hex vào test trước khi chạy.

- [ ] **Step 4: Chạy test → fail**

Run: `cd backend && ./mvnw -pl billing-service -q test -Dtest=MoMoGatewayTest`
Expected: FAIL — `MoMoGateway` chưa có.

- [ ] **Step 5: Viết `MoMoGateway`**

```java
package vn.edu.srp.billing.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Component
public class MoMoGateway implements PaymentGateway {

    private final MoMoProperties props;
    private final RestClient http;
    private final ObjectMapper json;

    public MoMoGateway(MoMoProperties props, RestClient http, ObjectMapper json) {
        this.props = props;
        // http co the null trong unit test chi kiem chu ky; goi mang moi can.
        this.http = http != null ? http : RestClient.create();
        this.json = json;
    }

    @Override
    public CreateResult createPayment(String orderId, long amount, String orderInfo) {
        String requestId = orderId;
        String raw = "accessKey=" + props.accessKey()
                + "&amount=" + amount
                + "&extraData="
                + "&ipnUrl=" + props.ipnUrl()
                + "&orderId=" + orderId
                + "&orderInfo=" + orderInfo
                + "&partnerCode=" + props.partnerCode()
                + "&redirectUrl=" + props.redirectUrl()
                + "&requestId=" + requestId
                + "&requestType=captureWallet";
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("partnerCode", props.partnerCode());
        body.put("requestId", requestId);
        body.put("amount", amount);
        body.put("orderId", orderId);
        body.put("orderInfo", orderInfo);
        body.put("redirectUrl", props.redirectUrl());
        body.put("ipnUrl", props.ipnUrl());
        body.put("requestType", "captureWallet");
        body.put("extraData", "");
        body.put("lang", "vi");
        body.put("signature", kyHmac(raw));

        String resp = http.post().uri(props.endpoint() + "/create")
                .body(body).retrieve().body(String.class);
        try {
            JsonNode n = json.readTree(resp);
            return new CreateResult(n.path("payUrl").asText(null), resp);
        } catch (Exception e) {
            throw new IllegalStateException("MoMo create tra ve khong doc duoc: " + resp, e);
        }
    }

    @Override
    public MoMoResult queryStatus(String orderId) {
        String requestId = UUID.randomUUID().toString();
        String raw = "accessKey=" + props.accessKey()
                + "&orderId=" + orderId
                + "&partnerCode=" + props.partnerCode()
                + "&requestId=" + requestId;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("partnerCode", props.partnerCode());
        body.put("requestId", requestId);
        body.put("orderId", orderId);
        body.put("lang", "vi");
        body.put("signature", kyHmac(raw));

        String resp = http.post().uri(props.endpoint() + "/query")
                .body(body).retrieve().body(String.class);
        return docKetQua(orderId, resp);
    }

    @Override
    public MoMoResult verifyIpn(Map<String, String> b) {
        // MoMo ky IPN theo thu tu truong co dinh (tai lieu MoMo AIO v2).
        String raw = "accessKey=" + props.accessKey()
                + "&amount=" + b.get("amount")
                + "&extraData=" + b.getOrDefault("extraData", "")
                + "&message=" + b.getOrDefault("message", "")
                + "&orderId=" + b.get("orderId")
                + "&orderInfo=" + b.getOrDefault("orderInfo", "")
                + "&orderType=" + b.getOrDefault("orderType", "")
                + "&partnerCode=" + b.get("partnerCode")
                + "&payType=" + b.getOrDefault("payType", "")
                + "&requestId=" + b.get("requestId")
                + "&responseTime=" + b.getOrDefault("responseTime", "")
                + "&resultCode=" + b.get("resultCode")
                + "&transId=" + b.get("transId");
        boolean verified = kyHmac(raw).equals(b.get("signature"));
        int rc = Integer.parseInt(b.getOrDefault("resultCode", "-1"));
        long amount = Long.parseLong(b.getOrDefault("amount", "0"));
        return new MoMoResult(verified, rc, b.get("transId"), amount, b.toString());
    }

    private MoMoResult docKetQua(String orderId, String resp) {
        try {
            JsonNode n = json.readTree(resp);
            int rc = n.path("resultCode").asInt(-1);
            long amount = n.path("amount").asLong(0);
            String transId = n.path("transId").asText(null);
            // Query-response cung mang signature; verify de chac phan hoi that tu MoMo.
            String raw = "accessKey=" + props.accessKey()
                    + "&amount=" + amount
                    + "&extraData=" + n.path("extraData").asText("")
                    + "&message=" + n.path("message").asText("")
                    + "&orderId=" + orderId
                    + "&orderInfo=" + n.path("orderInfo").asText("")
                    + "&orderType=" + n.path("orderType").asText("")
                    + "&partnerCode=" + props.partnerCode()
                    + "&payType=" + n.path("payType").asText("")
                    + "&requestId=" + n.path("requestId").asText("")
                    + "&responseTime=" + n.path("responseTime").asText("")
                    + "&resultCode=" + rc
                    + "&transId=" + transId;
            boolean verified = kyHmac(raw).equals(n.path("signature").asText(""));
            return new MoMoResult(verified, rc, transId, amount, resp);
        } catch (Exception e) {
            throw new IllegalStateException("MoMo query tra ve khong doc duoc: " + resp, e);
        }
    }

    /** HMAC-SHA256 hex thuong. */
    public String kyHmac(String rawData) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(props.secretKey().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] h = mac.doFinal(rawData.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte x : h) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("Ky HMAC that bai", e);
        }
    }
}
```

- [ ] **Step 6: Điền giá trị HMAC thật vào test, chạy → xanh**

Chạy lệnh openssl ở Step 3, dán hex vào `<HMAC_HEX_TINH_TRUOC>`, rồi:
Run: `cd backend && ./mvnw -pl billing-service -q test -Dtest=MoMoGatewayTest`
Expected: PASS.

- [ ] **Step 7: Commit**

```bash
git add backend/billing-service/ .env.example
git commit -m "feat:[BE][Billing] PaymentGateway + MoMoGateway (ky HMAC, create/query/ipn)"
```

---

## Task 9: Endpoint MoMo + settle idempotent + PUBLIC_PATHS

**Files:**
- Modify: `PaymentService.java` (thêm `startMoMo`, `confirm`, `handleIpn`, `settle`)
- Modify: `PaymentController.java` (thêm `pay/momo`, `confirm`, `ipn`), `dto/PayResponse.java`
- Modify: `backend/api-gateway/.../config/SecurityConfig.java` (PUBLIC_PATHS)
- Test: thêm vào `PaymentServiceTest.java`

**Interfaces:**
- Consumes: `PaymentGateway` (Task 8), `PaymentService.chotHoaDonNeuDuTien` (Task 6).
- Produces: `PaymentService.startMoMo(UUID invoiceId):PayResponse` (`PayResponse(String payUrl)`), `.confirm(String orderId):PaymentResponse`, `.handleIpn(Map<String,String>):void`.

- [ ] **Step 1: DTO + test settle idempotent (fail)**

`dto/PayResponse.java`:
```java
package vn.edu.srp.billing.dto;
public record PayResponse(String payUrl) { }
```
Thêm vào `PaymentServiceTest`:
```java
    @Test @DisplayName("confirm thanh cong: payment SUCCEEDED, hoa don PAID, idempotent")
    void confirm_idempotent() {
        Invoice inv = unpaid(1000);
        Payment pending = new Payment(inv.getId(), 1000, "MOMO", "PENDING", "ORD-1");
        when(payments.findByOurOrderId("ORD-1")).thenReturn(java.util.Optional.of(pending));
        when(invoices.findById(inv.getId())).thenReturn(java.util.Optional.of(inv));
        when(payments.findByInvoiceIdAndStatus(inv.getId(), "SUCCEEDED"))
                .thenAnswer(a -> "SUCCEEDED".equals(pending.getStatus()) ? java.util.List.of(pending) : java.util.List.of());
        when(payments.save(any(Payment.class))).thenAnswer(a -> a.getArgument(0));

        var momo = mock(vn.edu.srp.billing.payment.PaymentGateway.class);
        when(momo.queryStatus("ORD-1")).thenReturn(
                new vn.edu.srp.billing.payment.PaymentGateway.MoMoResult(true, 0, "TXN9", 1000, "{}"));
        PaymentService svc = new PaymentService(invoices, payments, outbox, momo,
                new com.fasterxml.jackson.databind.ObjectMapper());

        svc.confirm("ORD-1");
        svc.confirm("ORD-1");   // goi lai

        assertThat(pending.getStatus()).isEqualTo("SUCCEEDED");
        assertThat(inv.getStatus()).isEqualTo("PAID");
        verify(outbox, times(1)).record(any(BillingEvent.class));   // chi phat mot lan
    }

    @Test @DisplayName("confirm chu ky sai -> khong settle")
    void confirm_chu_ky_sai() {
        Invoice inv = unpaid(1000);
        Payment pending = new Payment(inv.getId(), 1000, "MOMO", "PENDING", "ORD-2");
        when(payments.findByOurOrderId("ORD-2")).thenReturn(java.util.Optional.of(pending));
        var momo = mock(vn.edu.srp.billing.payment.PaymentGateway.class);
        when(momo.queryStatus("ORD-2")).thenReturn(
                new vn.edu.srp.billing.payment.PaymentGateway.MoMoResult(false, 0, "TXN", 1000, "{}"));
        PaymentService svc = new PaymentService(invoices, payments, outbox, momo,
                new com.fasterxml.jackson.databind.ObjectMapper());
        org.junit.jupiter.api.Assertions.assertThrows(ApiException.class, () -> svc.confirm("ORD-2"));
        assertThat(pending.getStatus()).isEqualTo("PENDING");
    }
```

- [ ] **Step 2: Chạy test → fail**

Run: `cd backend && ./mvnw -pl billing-service -q test -Dtest=PaymentServiceTest`
Expected: FAIL — `confirm` chưa có.

- [ ] **Step 3: Thêm MoMo vào `PaymentService`**

```java
    @Transactional
    public PayResponse startMoMo(UUID invoiceId) {
        Invoice inv = invoices.findById(invoiceId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay hoa don"));
        if ("PAID".equals(inv.getStatus()) || "CANCELLED".equals(inv.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "hoa don khong o trang thai tra duoc");
        }
        String orderId = "ORD-" + inv.getCode() + "-" + System.currentTimeMillis();
        Payment p = payments.save(new Payment(inv.getId(), inv.getTotalAmount(), "MOMO", "PENDING", orderId));
        var res = momo.createPayment(orderId, inv.getTotalAmount(), "Thanh toan " + inv.getCode());
        p.setRawResponse(res.rawResponse());
        return new PayResponse(res.payUrl());
    }

    @Transactional
    public PaymentResponse confirm(String orderId) {
        Payment p = payments.findByOurOrderId(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay giao dich"));
        var r = momo.queryStatus(orderId);
        settle(p, r);
        return toResponse(p);
    }

    @Transactional
    public void handleIpn(java.util.Map<String, String> body) {
        String orderId = body.get("orderId");
        Payment p = payments.findByOurOrderId(orderId).orElse(null);
        if (p == null) return;   // IPN cho giao dich la -> bo qua, MoMo van nhan 204
        settle(p, momo.verifyIpn(body));
    }

    /** Dung chung boi confirm (query) va handleIpn. Idempotent: chi chuyen PENDING mot lan. */
    void settle(Payment p, PaymentGateway.MoMoResult r) {
        if (!"PENDING".equals(p.getStatus())) return;               // da chot -> no-op
        if (!r.verified()) throw new ApiException(HttpStatus.BAD_REQUEST, "chu ky MoMo khong hop le");
        if (r.amount() != p.getAmount()) {
            p.setStatus("FAILED");
            throw new ApiException(HttpStatus.BAD_REQUEST, "so tien MoMo lech voi hoa don");
        }
        p.setRawResponse(r.rawResponse());
        if (r.resultCode() == 0) {
            p.setStatus("SUCCEEDED");
            p.setProviderTxnId(r.transId());
            p.setPaidAt(Instant.now());
            Invoice inv = invoices.findById(p.getInvoiceId()).orElseThrow();
            chotHoaDonNeuDuTien(inv, p);
        } else {
            p.setStatus("FAILED");
        }
    }
```
(thêm import `vn.edu.srp.billing.payment.PaymentGateway`.)

- [ ] **Step 4: Chạy test → xanh**

Run: `cd backend && ./mvnw -pl billing-service -q test -Dtest=PaymentServiceTest`
Expected: PASS.

- [ ] **Step 5: Thêm endpoint MoMo vào controller**

Thêm class riêng `MoMoPaymentController` (đường dẫn khác nhóm `/invoices/{id}/payments`):
```java
package vn.edu.srp.billing;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import vn.edu.srp.billing.dto.*;
import java.util.Map;
import java.util.UUID;

@RestController
public class MoMoPaymentController {
    private final PaymentService service;
    MoMoPaymentController(PaymentService service) { this.service = service; }

    @PostMapping("/invoices/{id}/pay/momo")
    PayResponse pay(@RequestHeader("X-Roles") String roles, @PathVariable UUID id) {
        InvoiceController.chanGhi(roles);
        return service.startMoMo(id);
    }

    @GetMapping("/payments/{orderId}/confirm")
    PaymentResponse confirm(@RequestHeader("X-Roles") String roles, @PathVariable String orderId) {
        InvoiceController.chanGhi(roles);
        return service.confirm(orderId);
    }

    // MoMo goi server-to-server, khong co JWT -> duong PUBLIC o gateway. Khong doc X-Roles.
    @PostMapping("/payments/momo/ipn")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void ipn(@RequestBody Map<String, String> body) { service.handleIpn(body); }
}
```

- [ ] **Step 6: Mở đường IPN ở gateway**

Trong `backend/api-gateway/src/main/java/vn/edu/srp/gateway/config/SecurityConfig.java`, thêm vào mảng `PUBLIC_PATHS`:
```java
            "/api/v1/billing/payments/momo/ipn",
```
(ngay sau dòng `"/api/v1/identity/.well-known/**",`).

- [ ] **Step 7: Chạy toàn bộ test backend → xanh**

Run: `cd backend && ./mvnw -pl billing-service -q test && ./mvnw -pl api-gateway -q test`
Expected: PASS.

- [ ] **Step 8: Kiểm chứng phân quyền + đường public bằng driver**

```bash
.claude/skills/run-smart-apartment-platform/dev.sh up
# RESIDENT khong tao duoc hoa don (chan tang dich vu):
TOKEN=$(curl -s -X POST localhost:8080/api/v1/identity/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"test.resident","password":"TestSrp@2026"}' | jq -r .accessToken)
curl -s -o /dev/null -w 'RESIDENT POST invoices: %{http_code}\n' -X POST localhost:8080/api/v1/billing/invoices \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{}'   # mong doi 403
# IPN la duong public (khong token) -> khong bi 401, tra 204 hoac 4xx nghiep vu:
curl -s -o /dev/null -w 'IPN khong token: %{http_code}\n' -X POST localhost:8080/api/v1/billing/payments/momo/ipn \
  -H 'Content-Type: application/json' -d '{"orderId":"khong-co"}'   # mong doi 204
```
Expected: `RESIDENT POST invoices: 403`, `IPN khong token: 204`.

- [ ] **Step 9: Commit**

```bash
git add backend/billing-service/ backend/api-gateway/
git commit -m "feat:[BE][Billing] endpoint MoMo pay/confirm/ipn + settle idempotent + PUBLIC_PATHS"
```

---

## Task 10: Frontend — nối `/billing` vào backend thật

**Files:**
- Create: `frontend/src/api/invoices.ts`, `frontend/src/pages/BillingReturnPage.tsx`
- Modify: `frontend/src/pages/BillingManagementPage.tsx`, `frontend/src/App.tsx` (route `/billing/return`)
- Modify: `frontend/src/mocks/api.ts` (gỡ phần billing)

**Interfaces:**
- Consumes: endpoint backend Task 4–9; `apiFetch` từ `src/api/client.ts`; `Trang`/`tatCaTrang` từ `src/api/trang.ts`.
- Produces: `invoicesApi.list/create/generate/recordManual/payMoMo/confirm`.

- [ ] **Step 1: Viết `src/api/invoices.ts`**

```ts
import { apiFetch } from './client';
import { tatCaTrang, type Trang } from './trang';

interface InvoiceItemResponse { id: string; name: string; amount: number }
interface PaymentResponse { id: string; amount: number; method: string; status: string; paidAt: string | null }
interface InvoiceResponse {
  id: string; code: string; apartmentCode: string; period: string; status: string;
  issueDate: string; dueDate: string; totalAmount: number; note: string | null;
  items: InvoiceItemResponse[]; payments: PaymentResponse[];
}

/** Backend luu VND day du; giao dien hien theo nghin dong (nhan "k") — chia o day. */
export interface Invoice {
  id: string; code: string; apartment: string; period: string; status: string;
  dueDate: string; total: number;                    // nghin dong
  items: { name: string; amount: number }[];         // nghin dong
}

function toInvoice(r: InvoiceResponse): Invoice {
  return {
    id: r.id, code: r.code, apartment: r.apartmentCode, period: r.period, status: r.status,
    dueDate: r.dueDate, total: Math.round(r.totalAmount / 1000),
    items: r.items.map(i => ({ name: i.name, amount: Math.round(i.amount / 1000) })),
  };
}

export const invoicesApi = {
  list: async (): Promise<Invoice[]> =>
    tatCaTrang<InvoiceResponse>((page, size) =>
      apiFetch<Trang<InvoiceResponse>>(`/billing/invoices?page=${page}&size=${size}`),
    ).then(ds => ds.map(toInvoice)),

  create: async (apartment: string, period: string, dueDate: string,
                 items: { name: string; amount: number }[]): Promise<Invoice> =>
    toInvoice(await apiFetch<InvoiceResponse>('/billing/invoices', {
      method: 'POST',
      body: { apartmentCode: apartment, period, dueDate, items: items.map(i => ({ name: i.name, amount: i.amount * 1000 })) },
    })),

  generate: (period: string): Promise<{ daTao: number; boQua: number }> =>
    apiFetch(`/billing/invoices/generate?period=${period}`, { method: 'POST' }),

  recordManual: (invoiceId: string, amount: number): Promise<PaymentResponse> =>
    apiFetch(`/billing/invoices/${invoiceId}/payments`, { method: 'POST', body: { amount: amount * 1000 } }),

  payMoMo: (invoiceId: string): Promise<{ payUrl: string }> =>
    apiFetch(`/billing/invoices/${invoiceId}/pay/momo`, { method: 'POST' }),

  confirm: (orderId: string): Promise<PaymentResponse> =>
    apiFetch(`/billing/payments/${orderId}/confirm`),
};
```

- [ ] **Step 2: Trang return `BillingReturnPage.tsx`**

```tsx
import { useEffect, useState } from 'react';
import { useSearchParams, Link } from 'react-router-dom';
import { invoicesApi } from '../api/invoices';

export default function BillingReturnPage() {
  const [params] = useSearchParams();
  const [msg, setMsg] = useState('Đang xác nhận với MoMo…');
  useEffect(() => {
    const orderId = params.get('orderId');
    if (!orderId) { setMsg('Thiếu orderId.'); return; }
    invoicesApi.confirm(orderId)
      .then(p => setMsg(p.status === 'SUCCEEDED' ? 'Thanh toán thành công.' : 'Thanh toán chưa hoàn tất.'))
      .catch(() => setMsg('Không xác nhận được giao dịch.'));
  }, [params]);
  return (
    <div style={{ padding: '2rem' }}>
      <h2>Kết quả thanh toán</h2>
      <p>{msg}</p>
      <Link to="/billing">← Về danh sách hóa đơn</Link>
    </div>
  );
}
```

- [ ] **Step 3: Thêm route + đổi import trong page**

Trong `frontend/src/App.tsx`, thêm route (ngoài `RequireRole` cũng được vì confirm cần đăng nhập; đặt trong khu vực đã đăng nhập):
```tsx
import BillingReturnPage from './pages/BillingReturnPage';
// ...trong <Route path="/" element={<RequireAuth><Layout/></RequireAuth>}>
        <Route path="billing/return" element={<BillingReturnPage />} />
```
Trong `frontend/src/pages/BillingManagementPage.tsx`, đổi dòng import:
```tsx
// cu: import { api, type Invoice } from '../mocks/api';
import { invoicesApi, type Invoice } from '../api/invoices';
```
và thay các lời gọi `api.getInvoices()` → `invoicesApi.list()`, thêm nút "Thanh toán MoMo" cho hóa đơn `status !== 'PAID'`:
```tsx
async function payMoMo(inv: Invoice) {
  const { payUrl } = await invoicesApi.payMoMo(inv.id);
  window.location.href = payUrl;
}
```
(Đặt nút cạnh nút "Sửa hóa đơn" trong panel chi tiết; chỉ hiện khi `selected.status !== 'PAID' && selected.status !== 'CANCELLED'`.)

- [ ] **Step 4: Gỡ phần billing khỏi mock**

Trong `frontend/src/mocks/api.ts`, xóa: interface `Invoice`, mảng `invoices`, và các hàm `getInvoices/createInvoice/updateInvoice/deleteInvoice` trong object `api`. Giữ nguyên phần vehicles/cameras/households.

- [ ] **Step 5: Build frontend để chắc không lỗi type**

Run: `cd frontend && npm run build`
Expected: `tsc -b && vite build` thành công, không lỗi TypeScript.

- [ ] **Step 6: Kiểm chứng bằng driver UI**

```bash
.claude/skills/run-smart-apartment-platform/dev.sh up
node .claude/skills/run-smart-apartment-platform/ui.mjs /billing
```
Mở ảnh `/tmp/srp-dev/shots_billing.png` — trang phải hiển thị hóa đơn **thật** từ backend (rỗng nếu chưa sinh; chạy generate trước để có dữ liệu). Kiểm mạng: trang giờ phải gọi `GET /api/v1/billing/invoices`.

- [ ] **Step 7: Commit**

```bash
git add frontend/src/
git commit -m "feat:[Web][Billing] noi /billing vao backend that + nut thanh toan MoMo"
```

---

## Task 11: Smoke MoMo thật + cập nhật tài liệu

**Files:**
- Create: `backend/billing-service/smoke-momo.sh` (không vào CI)
- Modify: `docs/chuc-nang-theo-vai-tro.md`, `docs/chuc-nang-hien-co.md`

**Interfaces:**
- Consumes: hệ thống đang chạy + creds MoMo sandbox trong `.env`.
- Produces: bằng chứng luồng MoMo chạy thật; tài liệu cập nhật.

- [ ] **Step 1: Script smoke thật**

`backend/billing-service/smoke-momo.sh`:
```bash
#!/usr/bin/env bash
# Smoke luong MoMo sandbox THAT — chay tay, khong vao CI. Can .env co MOMO_* that.
set -euo pipefail
GW=http://localhost:8080
TOKEN=$(curl -s -X POST $GW/api/v1/identity/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"test.admin","password":"TestSrp@2026"}' | jq -r .accessToken)
H=(-H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json')

echo "1) sinh hoa don ky hien tai"
curl -s "${H[@]}" -X POST "$GW/api/v1/billing/invoices/generate?period=$(date +%Y-%m)" | jq .

echo "2) lay mot hoa don UNPAID"
INV=$(curl -s "${H[@]}" "$GW/api/v1/billing/invoices?size=50" | jq -r '.items[] | select(.status=="UNPAID") | .id' | head -1)
echo "invoice=$INV"

echo "3) tao yeu cau MoMo -> payUrl (mo trong trinh duyet de tra thu)"
curl -s "${H[@]}" -X POST "$GW/api/v1/billing/invoices/$INV/pay/momo" | jq -r .payUrl
echo "Mo payUrl, tra bang tai khoan test MoMo sandbox, roi trinh duyet quay ve /billing/return."
```
`chmod +x backend/billing-service/smoke-momo.sh`.

- [ ] **Step 2: Chạy smoke (thủ công, cần creds thật)**

Run: `bash backend/billing-service/smoke-momo.sh`
Expected: in ra `payUrl` hợp lệ của MoMo sandbox. Mở, trả thử, quay về `/billing/return` thấy "Thanh toán thành công", và:
```bash
docker exec srp-postgres psql -U srp_admin -d srp -c \
  "select code, status from billing.invoice where status='PAID' limit 3;"
```

- [ ] **Step 3: Cập nhật tài liệu vai trò**

Trong `docs/chuc-nang-theo-vai-tro.md`: chuyển "Hóa đơn" của ADMIN/MANAGER từ 🟡 sang ✅ (backend thật + MoMo), cập nhật bảng tóm tắt, và sửa mục "bốn màn hình chỉ có giao diện" còn lại 3 (households/vehicles/cameras). Trong `docs/chuc-nang-hien-co.md`: cập nhật trạng thái `billing-service` từ "khung" sang có endpoint.

- [ ] **Step 4: Commit**

```bash
git add backend/billing-service/smoke-momo.sh docs/
git commit -m "docs:[Monorepo] billing chay that + smoke MoMo; cap nhat hien trang"
```

---

## Self-Review (đã chạy khi viết plan)

- **Spec coverage:** ADR (T1) · V2 migration (T2) · entity/repo (T3) · CRUD hóa đơn + billing.events (T4) · generate (T5) · thủ công (T6) · apartment.events consumer (T7) · PaymentGateway/MoMoGateway (T8) · endpoint MoMo + settle + PUBLIC_PATHS (T9) · frontend + gỡ mock (T10) · smoke thật + docs (T11). Mọi mục spec §3–§9 có task tương ứng. `fee_schedules`/partial/RESIDENT-self-pay: ngoài phạm vi có chủ đích (spec §2), không có task — đúng.
- **Type consistency:** `MoMoResult(verified, resultCode, transId, amount, rawResponse)`, `CreateResult(payUrl, rawResponse)`, `settle(Payment, MoMoResult)`, `chotHoaDonNeuDuTien(Invoice, Payment)`, `chanGhi(String)` — dùng nhất quán qua T6/T8/T9.
- **Placeholder:** chỗ duy nhất cần điền là `<HMAC_HEX_TINH_TRUOC>` (T8 Step 3) — đã kèm lệnh `openssl` để tính; đây là giá trị người thực thi sinh, không phải placeholder mô tả.
