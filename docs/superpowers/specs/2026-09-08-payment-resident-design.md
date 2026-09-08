# Thiết kế: Payment cho cư dân + nền tảng thanh toán an toàn

- Ngày: 2026-09-08
- Phạm vi: spec **A + B** trong lộ trình Payment 4 đợt (A nền tảng, B cư dân, C quản lý, D quản trị)
- Dịch vụ đụng tới: `identity-service`, `residence-service`, `billing-service`, `frontend`

## 1. Vấn đề

### 1.1 Cư dân không dùng được gì

`RESIDENT` hiện chỉ làm được 4 việc: đăng ký/đăng nhập, xem-sửa hồ sơ tài khoản
(`/auth/me`), đọc danh mục căn hộ toàn tòa, tải file tĩnh. Cổng đã mở
`/api/v1/billing/**` cho `RESIDENT` (`api-gateway/.../SecurityConfig.java:86`)
nhưng `InvoiceService.DUOC_XEM` chỉ chấp nhận ADMIN/MANAGER
(`InvoiceService.java:18`) nên cư dân **bị 403 ngay**. Giao diện lại đẩy
`RESIDENT` thẳng vào `/billing` — màn quản trị của cả tòa nhà, có nút "Tạo hóa
đơn" mà bấm vào là lỗi.

### 1.2 Không có đường từ tài khoản tới căn hộ

Câu "hóa đơn của **tôi**" hiện không trả lời được. Chuỗi
`userId → resident → apartment_code → invoice` đứt ngay mắt xích đầu:

- `residence.resident` không có cột `user_id`.
- `identity.app_user` không lưu `id_card` hay `apartment_code`.
- `IdentityEventListener.java:73` đang **comment** chính dòng
  `UUID id = UUID.fromString(userIdStr);`, nên `userId` từ sự kiện bị vứt đi và
  `residentService.create()` tự sinh UUID mới.

### 1.3 Bốn lỗ hổng thanh toán (trừ tiền 2 lần)

| # | Lỗi | Vị trí |
|---|---|---|
| 1 | `startMoMo` sinh `orderId` mới mỗi lần gọi, **không kiểm tra hóa đơn đã có đơn PENDING chưa** → bấm 2 lần / F5 / 2 tab là 2 `payUrl` hợp lệ, trả cả 2 thì MoMo trừ tiền 2 lần và cả 2 payment đều SUCCEEDED | `PaymentService.java:78-80` |
| 2 | Gọi HTTP ra MoMo **bên trong `@Transactional`** → MoMo tạo đơn xong mà timeout thì transaction rollback, dòng `Payment` biến mất, IPN về sau không khớp được, tiền đã trừ nhưng hệ thống không còn dấu vết | `PaymentService.java:66-82` |
| 3 | `recordManual` không có khóa idempotency → admin bấm 2 lần là 2 payment SUCCEEDED | `PaymentService.java:35-46` |
| 4 | `confirm` bắt `chanGhi(roles)` (chỉ ADMIN/MANAGER) → cư dân trả tiền xong, MoMo đá về `/billing/return`, gọi confirm và **nhận 403** | `MoMoPaymentController.java:21` |

Guard `if (!"PENDING".equals(p.getStatus())) return;` (`PaymentService.java:104`)
chỉ chống **replay cùng một orderId**; nó không chống nhiều orderId trên cùng
một hóa đơn.

## 2. Phạm vi

### Trong phạm vi

- Nối tài khoản ↔ căn hộ qua Kafka read model.
- Bảng `fee_type` (tạo + seed 6 loại) và `invoice_item.fee_type_code`.
- Trạng thái `PROCESSING`; job tự chuyển `OVERDUE`.
- Sửa triệt để 4 lỗ hổng ở §1.3.
- RESIDENT: 3.1 danh sách khoản phí, 3.2 thanh toán, 3.3 lịch sử giao dịch.

### Ngoài phạm vi

- 4.1 Payment Overview, 4.2 màn hình Fee Configuration, 4.4 Payment Gateway,
  4.5 Audit Log — thuộc spec D.
- Phần MANAGER: lọc theo cư dân, theo dõi công nợ, nhắc nhở, đối soát — spec C.
- Toàn bộ hệ thống thông báo — spec riêng sau D. Đợt này chỉ phát
  `billing.events` qua Kafka (đã có sẵn) để về sau cắm vào mà không phải sửa lại.

### Quyết định đã chốt

| Câu hỏi | Chốt |
|---|---|
| "Khoản phí" là gì | Hóa đơn kỳ (1 căn / 1 tháng) gồm nhiều dòng khoản phí; mỗi dòng có loại phí. Trạng thái ở cấp hóa đơn, **không** ở cấp dòng |
| Billing biết căn hộ của tôi bằng cách nào | Read model đồng bộ qua Kafka, giống `ApartmentRead` đã chạy |
| Thanh toán theo đơn vị nào | Cả hóa đơn, một giao dịch MoMo ↔ một hóa đơn |

## 3. Kiến trúc và luồng dữ liệu

```
identity-service              residence-service            billing-service
────────────────              ─────────────────            ───────────────
app_user                      resident                     resident_read (MỚI)
  id ──UserRegisteredEvent──►   user_id ✚                    user_id PK
                                apartment_code               apartment_code
                                id_card UQ                   resident_id
                                    │                             ▲
                                    └── resident.events (MỚI) ─────┘
                                        qua outbox → Kafka

GET /billing/invoices/toi
  X-User-Id ─► resident_read ─► apartment_code ─► invoice WHERE apartment_code = ?
```

Ba thay đổi:

1. Thêm cột `residence.resident.user_id`.
2. Bỏ comment dòng `UUID.fromString(userIdStr)` ở `IdentityEventListener.java:73`
   và gán vào `Resident`.
3. `resident.events` **đã được phát sẵn** — `ResidentService` gọi
   `outbox.record(ResidentEvent.daTao(r))` với đủ bộ `resident.registered` /
   `updated` / `deactivated` / `reactivated` / `deleted`, nhưng payload `TomTat`
   chỉ có `residentId`, `fullName`, `apartmentCode`, `status`. Chỉ cần **thêm
   `userId` vào payload**. `billing-service` thêm listener dựng `resident_read`
   — cùng khuôn với `ApartmentEventListener` đang chạy.

Billing không gọi chéo residence lúc chạy: residence chết thì cư dân vẫn xem và
trả được hóa đơn.

### Sự kiện hỏng

`IdentityEventListener` hiện **nuốt im lặng** sự kiện thiếu `idCard` / `gender` /
`apartmentCode` (chỉ `log.warn` rồi `return`), nên tài khoản do admin tạo qua
`POST /users` không bao giờ có hồ sơ cư dân, và cư dân đó đăng nhập vào là màn
hình trắng. Đợt này đưa các sự kiện hỏng vào bảng dead-letter
`residence.identity_event_dlq` để đối soát thay vì vứt.

## 4. Thay đổi schema

```sql
-- residence V5__resident_user_link.sql
ALTER TABLE residence.resident ADD COLUMN user_id UUID UNIQUE;
CREATE INDEX idx_resident_user_id ON residence.resident (user_id);

CREATE TABLE residence.identity_event_dlq (
    id          UUID PRIMARY KEY,
    payload     JSONB        NOT NULL,
    ly_do       VARCHAR(200) NOT NULL,
    received_at TIMESTAMPTZ  NOT NULL DEFAULT now());
```

```sql
-- billing V3__fee_type_and_resident_read.sql
CREATE TABLE billing.resident_read (
    user_id        UUID PRIMARY KEY,
    resident_id    UUID         NOT NULL,
    apartment_code VARCHAR(20)  NOT NULL,
    full_name      VARCHAR(100),
    status         VARCHAR(20)  NOT NULL,
    updated_at     TIMESTAMPTZ  NOT NULL);
CREATE INDEX idx_resident_read_apartment ON billing.resident_read (apartment_code);

CREATE TABLE billing.fee_type (
    code       VARCHAR(30) PRIMARY KEY,
    name       VARCHAR(100) NOT NULL,
    unit       VARCHAR(20)  NOT NULL,
    unit_price BIGINT       NOT NULL DEFAULT 0 CHECK (unit_price >= 0),
    active     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now());

INSERT INTO billing.fee_type (code, name, unit, unit_price) VALUES
    ('MANAGEMENT', 'Phí quản lý',  'tháng', 0),
    ('PARKING',    'Phí gửi xe',   'xe',    0),
    ('ELECTRIC',   'Phí điện',     'kWh',   0),
    ('WATER',      'Phí nước',     'm3',    0),
    ('SERVICE',    'Phí dịch vụ',  'tháng', 0),
    ('OTHER',      'Phí khác',     'lần',   0);

ALTER TABLE billing.invoice_item
    ADD COLUMN fee_type_code VARCHAR(30) REFERENCES billing.fee_type(code),
    ADD COLUMN quantity      NUMERIC(10,2) NOT NULL DEFAULT 1,
    ADD COLUMN unit_price    BIGINT        NOT NULL DEFAULT 0;

ALTER TABLE billing.invoice DROP CONSTRAINT invoice_trang_thai_hop_le;
ALTER TABLE billing.invoice ADD CONSTRAINT invoice_trang_thai_hop_le
    CHECK (status IN ('UNPAID','PROCESSING','PAID','OVERDUE','CANCELLED'));
```

Ràng buộc `invoice_mot_ky_mot_can UNIQUE (apartment_code, period)` **giữ nguyên**
— một căn một kỳ vẫn là một hóa đơn.

`fee_type` xóa mềm bằng `active`, không `DELETE`: hóa đơn cũ còn tham chiếu tới nó.

```sql
-- billing V4__payment_idempotency.sql
ALTER TABLE billing.payment
    ADD COLUMN pay_url    VARCHAR(500),
    ADD COLUMN expires_at TIMESTAMPTZ;

-- LỚP 1: chốt cuối, hai request đồng thời cũng không lách được
CREATE UNIQUE INDEX payment_mot_don_cho_moi_hoa_don
    ON billing.payment (invoice_id)
    WHERE status = 'PENDING' AND method = 'MOMO';

-- LỚP 3: idempotency-key tầng HTTP
CREATE TABLE billing.idempotency_key (
    key           VARCHAR(64) PRIMARY KEY,
    endpoint      VARCHAR(100) NOT NULL,
    request_hash  VARCHAR(64)  NOT NULL,
    status_code   SMALLINT,
    response_body JSONB,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now());

-- Mọi IPN đều ghi lại, kể cả mồ côi (hiện đang bị vứt im lặng)
CREATE TABLE billing.payment_ipn_log (
    id          UUID PRIMARY KEY,
    order_id    VARCHAR(50),
    raw_body    JSONB       NOT NULL,
    matched     BOOLEAN     NOT NULL,
    received_at TIMESTAMPTZ NOT NULL DEFAULT now());
CREATE INDEX idx_ipn_log_order ON billing.payment_ipn_log (order_id);
```

## 5. Chống trừ tiền hai lần — ba lớp

Riêng idempotency-key **không đủ**: nó chặn double-click và retry mạng, nhưng
không chặn F5 hay mở hai tab vì mỗi lần đều sinh khóa mới. Ba lớp xếp chồng:

### Lớp 1 — Ràng buộc DB (tính đúng đắn)

Partial unique index `payment_mot_don_cho_moi_hoa_don`. Hai request vào cùng
lúc: một cái thắng, cái kia dính constraint violation → bắt lỗi và trả về đơn
đang có. Đây là chốt duy nhất không thể lách.

### Lớp 2 — Tái dùng đơn đang chờ

`startMoMo` đổi thành:

1. Tìm payment `PENDING` + `MOMO` của hóa đơn.
2. Có và `expires_at > now` → **trả lại `pay_url` cũ**. Không gọi MoMo, không
   tạo đơn mới.
3. Có nhưng hết hạn → gọi `queryStatus(orderId)` chốt trạng thái thật trước
   (phòng khách vừa trả sát giờ), rồi mới cho tạo đơn mới.
4. Không có → tạo mới.

### Lớp 3 — Idempotency-Key tầng HTTP

Client gửi header `Idempotency-Key`. `request_hash` là SHA-256 của chuỗi
`method + "\n" + path + "\n" + body`. Cùng khóa + cùng `request_hash` → trả lại
`response_body` và `status_code` đã lưu, không chạy lại. Cùng khóa nhưng
`request_hash` khác → **422**, vì đó là dấu hiệu client dùng lại khóa cho một
yêu cầu khác. Áp cho `POST /invoices/toi/{id}/pay/momo` và
`POST /invoices/{id}/payments`.

Bản ghi khóa được ghi trong **cùng transaction** với thao tác nghiệp vụ, bằng
`INSERT ... ON CONFLICT DO NOTHING`: chèn được thì mình là người xử lý, chèn
trượt thì đọc bản ghi cũ ra trả về. Khóa quá 24 giờ bị job dọn.

Redis chỉ dùng làm khóa ngắn `SET NX EX 10` trên `invoice_id` để cắt burst trước
khi chạm DB. Đây là lớp tối ưu, **không phải** lớp đúng đắn.

### Sửa lỗi HTTP-trong-transaction

Tách `startMoMo` thành ba nhịp:

| Nhịp | Việc |
|---|---|
| TX1 | Lưu `Payment` PENDING kèm `orderId`, **commit** |
| Ngoài TX | Gọi `momo.createPayment(orderId, ...)` |
| TX2 | Cập nhật `pay_url` + `expires_at` |

Mấu chốt: `orderId` nằm trong DB **trước khi** gọi MoMo, nên IPN về luôn tìm
thấy kể cả khi MoMo timeout. Nếu nhịp 2 lỗi, payment PENDING còn lại với
`pay_url = NULL`; job dọn đánh `FAILED` sau khi `queryStatus` xác nhận MoMo cũng
không có đơn.

### Sửa IPN mồ côi

`handleIpn` ghi **mọi** IPN vào `payment_ipn_log` trước khi xử lý, kể cả khi
`findByOurOrderId` không thấy (`matched = false`), rồi mới trả 204. Dữ liệu này
chính là đầu vào cho phần đối soát ở spec C/D.

## 5b. Ranh giới transaction và khóa hàng

### Đoạn nào nằm trong transaction

| Đoạn | Transaction | Vì sao |
|---|---|---|
| `startMoMo` nhịp 1 | `@Transactional`: INSERT payment PENDING + invoice → `PROCESSING` | Nguyên tử: có payment thì phải có trạng thái hóa đơn tương ứng |
| Gọi `momo.createPayment` | **KHÔNG** transaction | Giữ transaction mở trong lúc chờ mạng sẽ giam hàng DB hàng giây và cạn connection pool; rollback khi timeout làm mất `orderId` — đúng lỗi 2 ở §1.3 |
| `startMoMo` nhịp 3 | `@Transactional`: UPDATE `pay_url`, `expires_at` | Nhỏ, nhanh |
| `settle()` (IPN và confirm dùng chung) | `@Transactional` — **một khối duy nhất**: UPDATE payment + tính lại trạng thái invoice + ghi outbox | Nếu payment SUCCEEDED commit mà invoice PAID không commit thì tiền đã trừ nhưng hóa đơn vẫn nợ |
| `recordManual` | `@Transactional` (đã có) | Ghi payment + chốt hóa đơn cùng lúc |
| Ghi `payment_ipn_log` | Transaction **riêng** (`REQUIRES_NEW`) | Nhật ký IPN phải còn lại kể cả khi transaction xử lý rollback |

### Transaction thôi chưa đủ — phải khóa hàng

Postgres mặc định `READ COMMITTED`. Hai IPN cùng `orderId` đến gần nhau — mà MoMo
**có retry IPN** — sẽ đua nhau:

```
T1: đọc payment.status = PENDING
T2: đọc payment.status = PENDING       <- cả hai cùng thấy PENDING
T1: set SUCCEEDED, ghi outbox, commit
T2: set SUCCEEDED, ghi outbox, commit  <- payment.received phát 2 lần
```

Guard `if (!"PENDING".equals(p.getStatus())) return;` là một phép đọc-rồi-ghi;
hai transaction song song vượt qua nó cùng lúc. Sửa bằng khóa bi quan:

```java
@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("select p from Payment p where p.ourOrderId = :orderId")
Optional<Payment> findByOurOrderIdForUpdate(String orderId);   // SELECT ... FOR UPDATE
```

T2 chờ T1 commit, đọc lại thấy `SUCCEEDED`, guard trả no-op đúng như mong đợi.

`chotHoaDonNeuDuTien` cũng phải khóa hàng invoice: hai payment **khác nhau** của
cùng một hóa đơn settle đồng thời sẽ cùng thấy `daTra >= totalAmount` và phát
`payment.received` hai lần.

```java
@Lock(LockModeType.PESSIMISTIC_WRITE)
Optional<Invoice> findWithLockById(UUID id);
```

**Thứ tự khóa cố định: payment trước, invoice sau — ở mọi đường đi.** Khóa ngược
thứ tự giữa `settle` và `recordManual` sẽ gây deadlock.

Lưu ý về Lớp 1: partial unique index chống được đua ở `startMoMo` mà **không cần**
khóa, vì việc chống trùng do chính DB đảm nhận khi INSERT. Khóa bi quan chỉ cần ở
đường settle, nơi thao tác là UPDATE trên hàng đã tồn tại.

## 6. API

### Mới cho RESIDENT

| METHOD | Path | Cây | Ghi chú |
|---|---|---|---|
| GET | `/billing/invoices/toi` | 3.1 | Lọc `period`, `status`; phân trang; trả kèm tổng nợ |
| GET | `/billing/invoices/toi/{id}` | 3.1 | Chi tiết + các dòng khoản phí kèm loại |
| POST | `/billing/invoices/toi/{id}/pay/momo` | 3.2 | Header `Idempotency-Key` bắt buộc |
| GET | `/billing/payments/toi` | 3.3 | Lọc `from` / `to`; phân trang. `payment` chỉ có `invoice_id` nên phải join `invoice` rồi lọc theo `apartment_code` của mình |
| GET | `/billing/payments/toi/{id}` | 3.3 | Thời gian, số tiền, phương thức, mã giao dịch, trạng thái |

**Vì sao tiền tố `/toi` thay vì nới quyền endpoint cũ:** nếu chỉ thêm `RESIDENT`
vào `InvoiceService.DUOC_XEM`, ai đó sau này quên gọi hàm lọc là cư dân xem được
hóa đơn cả tòa. Tách đường riêng thì việc lọc nằm trong chính đường dẫn — không
có cách nào quên. `list()` cũ giữ nguyên chỉ ADMIN/MANAGER.

Mọi đường `/toi` đi qua một chốt duy nhất `canHoCuaToi(userId)` tra
`resident_read`; không có bản ghi → 403. Cư dân mở id của căn khác → **404**,
không phải 403, để không tiết lộ hóa đơn đó tồn tại.

### Sửa endpoint sẵn có

- `GET /payments/{orderId}/confirm`: bỏ `chanGhi`, thay bằng kiểm quyền sở hữu
  giao dịch (ADMIN/MANAGER qua hết; RESIDENT phải đúng căn của mình).
- `POST /invoices/{id}/payments` (`recordManual`): nhận `Idempotency-Key`.
- `CreateInvoiceRequest.items[]`: thêm `feeTypeCode`, `quantity`, `unitPrice`.
- `POST /invoices/generate`: dòng sinh ra gán `fee_type_code = 'MANAGEMENT'`.

## 7. Máy trạng thái hóa đơn

```
UNPAID ──startMoMo──► PROCESSING ──IPN resultCode=0──► PAID
  │                        │
  │                        └── IPN lỗi / đơn hết hạn ──┐
  │                                                    ▼
  └── due_date < hôm nay (job 01:00) ──► OVERDUE ──startMoMo──► PROCESSING
                                                                │
  bất kỳ ── admin hủy ──► CANCELLED                             │
                                                                ▼
                          rời PROCESSING: due_date < hôm nay ? OVERDUE : UNPAID
```

Khi rời `PROCESSING` thì **tính lại từ `due_date`** chứ không nhớ trạng thái cũ —
tránh thêm cột và tránh hóa đơn quá hạn quay về `UNPAID`.

Job quá hạn:

```java
@Scheduled(cron = "${srp.billing.overdue-cron:0 0 1 * * *}")
void danhDauQuaHan();   // UPDATE invoice SET status='OVERDUE'
                        // WHERE status='UNPAID' AND due_date < CURRENT_DATE
```

`@EnableScheduling` đã bật sẵn tại `BillingServiceApplication.java:26` — không
cần đổi cấu hình.

## 8. Giao diện

Tách hẳn hai màn, **không dùng chung một component cho hai vai**:

| Route | Component | Role |
|---|---|---|
| `/billing` | `BillingManagementPage` (giữ nguyên) | ADMIN, MANAGER |
| `/phi-cua-toi` | `ResidentBillingPage` (**mới**) | RESIDENT |

`ResidentBillingPage`: danh sách khoản phí của căn mình nhóm theo kỳ (loại phí /
số tiền / hạn / trạng thái), nút thanh toán, tab lịch sử giao dịch.

Đổi `landingPath('RESIDENT')` sang `/phi-cua-toi` và **bỏ `RESIDENT` khỏi**
`ROUTE_ROLES['/billing']`. Sửa `/billing/return` để cư dân dùng được.

**Chỗ dễ sai nhất:** `Idempotency-Key` phải sinh **một lần cho mỗi hóa đơn** và
giữ ở `sessionStorage['srp.idem.<invoiceId>']` cho tới khi thanh toán xong. Sinh
UUID mới mỗi lần bấm thì khóa hoàn toàn vô dụng. Nút phải `disabled` trong lúc chờ.

## 9. Kiểm thử

| # | Kịch bản | Kỳ vọng |
|---|---|---|
| 1 | **Hai tab cùng trả**: 2 thread `CountDownLatch` gọi `startMoMo` cùng hóa đơn, Postgres thật | Đúng **1** payment PENDING; cả 2 nhận **cùng** `payUrl`; gateway mock gọi **đúng 1 lần** |
| 2 | **F5**: `startMoMo` 2 lần tuần tự | Cùng `payUrl`, không gọi MoMo lần 2 |
| 3 | **IPN lặp**: cùng IPN gửi 2 lần | SUCCEEDED 1 lần, hóa đơn PAID, tiền không cộng đôi |
| 4 | **MoMo timeout**: `createPayment` ném exception | Payment PENDING **vẫn còn trong DB**; IPN sau khớp được |
| 5 | **IPN mồ côi**: orderId lạ | Ghi `payment_ipn_log(matched=false)`, trả 204 |
| 6 | Cư dân mở hóa đơn căn khác | 404 |
| 7 | Cùng `Idempotency-Key` 2 lần | Cùng response, 1 payment |
| 8 | IPN sai số tiền | FAILED, hóa đơn **không** PAID |
| 9 | Job quá hạn | `UNPAID` + `due_date` hôm qua → `OVERDUE` |
| 10 | `resident.events` → `resident_read` | Đăng ký tài khoản mới → tra được căn hộ ở billing |
| 11 | **Hai IPN đồng thời** cùng `orderId`, 2 thread, Postgres thật | Payment SUCCEEDED 1 lần; outbox có **đúng 1** sự kiện `payment.received` |
| 12 | Hai payment khác nhau của cùng hóa đơn settle đồng thời | Hóa đơn PAID 1 lần, đúng 1 sự kiện |

Test 1 chạy trên Postgres thật: CI đã có service `postgres:17` và `TEST_DB_URL`
cho billing (`.github/workflows`), `InvoicePersistenceTest` là tiền lệ.

Test 1 là bằng chứng chính: nó tái hiện đúng lỗi trừ tiền hai lần rồi chứng minh
đã chặn.

## 10. Tiêu chí hoàn thành

1. Cư dân đăng ký tài khoản mới → hồ sơ cư dân tự tạo, `resident_read` ở billing
   tra được căn hộ.
2. Cư dân đăng nhập vào `/phi-cua-toi` thấy đúng khoản phí của căn mình, không
   thấy căn khác.
3. Cư dân trả MoMo thành công, quay về `/billing/return` **không bị 403**, hóa
   đơn chuyển PAID.
4. Bấm thanh toán 10 lần / mở 3 tab / F5 liên tục → đúng **một** đơn MoMo.
5. Cả 10 test ở §9 xanh trên CI.
6. `dev.sh smoke` vẫn PASS.

## 11. Rủi ro đã biết

| Rủi ro | Xử lý |
|---|---|
| `resident_read` là eventual consistency — cư dân vừa đăng ký, hóa đơn chưa tra được ngay | Chấp nhận; UI hiện "đang thiết lập hồ sơ" thay vì màn trắng |
| Không service nghiệp vụ nào có Spring Security; phân quyền là code tay đọc `X-Roles` | Ngoài phạm vi spec này, nhưng ghi nhận: nếu container billing lộ port thì ai cũng tự đặt `X-Roles: ADMIN`. Cần spec hardening riêng |
| Một tài khoản ↔ một căn hộ (`user_id UNIQUE`) | Chấp nhận cho khóa luận; chủ nhiều căn chưa hỗ trợ |
| Đơn MoMo hết hạn nhưng khách vẫn trả sát giờ | Lớp 2 bước 3 gọi `queryStatus` chốt trạng thái thật trước khi cho tạo đơn mới |
