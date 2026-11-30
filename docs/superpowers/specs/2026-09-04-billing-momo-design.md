# Thiết kế — Phí & Hóa đơn + thanh toán MoMo sandbox

| | |
|---|---|
| **Ngày** | 2026-09-04 |
| **Dịch vụ** | `billing-service` (cổng 8084, schema `billing`) |
| **Trạng thái** | Chờ duyệt → kế hoạch thực thi |
| **Xác lập** | Brainstorming có kiểm chứng: đo hiện trạng bằng 4 tài khoản thật, đọc kiến trúc đã chốt |

## 1. Bối cảnh

`billing-service` hiện chỉ có khung (`BillingServiceApplication` + `V1__init_outbox.sql`), không entity, không controller. Mọi lời gọi `/api/v1/billing/**` trả `404`. Màn hình `/billing` ở frontend chạy dữ liệu giả trong `src/mocks/api.ts` — F5 mất sạch.

Mục tiêu: dựng nghiệp vụ phí & hóa đơn thật (PostgreSQL là nguồn chân lý), thêm thanh toán online qua **MoMo sandbox** (API ngoài thật), nối frontend vào backend thật.

### 1.1. Va chạm phạm vi — cần ADR

Tài liệu kiến trúc [mục 2.2](../../kien-truc-he-thong.md) liệt kê **"Cổng thanh toán trực tuyến (VNPay/Momo)" là ngoài phạm vi có chủ đích**, lý do: "Mô tả yêu cầu quản lý hóa đơn, không yêu cầu thu tiền trực tuyến. Ghi nhận thanh toán thủ công." Bảng chốt kiến trúc yêu cầu mọi thay đổi quyết định đóng băng phải qua một ADR mới.

**Quyết định (chủ dự án, 2026-09-04):** mở rộng phạm vi để thêm MoMo sandbox, nhưng **giữ ghi nhận thủ công làm đường nền** (an toàn cho khóa luận: demo vẫn chạy khi MoMo hỏng). Deliverable đầu tiên là ADR ghi nhận việc này.

## 2. Phạm vi

### Trong phạm vi
- CRUD hóa đơn + item hóa đơn (schema `billing`).
- Sinh hóa đơn hàng loạt theo kỳ từ danh mục căn hộ.
- Ghi nhận thanh toán **thủ công** (đường nền, đúng mô tả gốc).
- Thanh toán **MoMo sandbox**: tạo yêu cầu, xác nhận qua Query API (nguồn chân lý), IPN tùy chọn khi có tunnel.
- Publish `billing.events` qua Outbox.
- Consume `apartment.events` → bản đọc cục bộ `apartment_read` (consumer Kafka đầu tiên của hệ thống).
- Nối frontend `/billing` vào backend thật; xóa phần billing khỏi mock.

### Ngoài phạm vi lần này (ghi rõ, có chủ đích)
- **RESIDENT tự xem/tự trả hóa đơn của mình.** Cần liên kết tài khoản↔căn hộ (identity-service chưa có) và lọc theo phạm vi bản ghi. Lần này ADMIN/MANAGER thao tác; luồng MoMo vẫn demo được đầy đủ.
- **Consumer `access` chặn gửi xe khi nợ quá hạn** đã được triển khai bổ sung sau bản thiết kế: access giữ
  `billing_overdue_read`, chặn xe chiều IN theo căn hộ và mở lại khi nhận PAID/CANCELLED; chiều OUT luôn được phép.
- **`fee_schedules`** (mẫu phí định kỳ). Schema kiến trúc có liệt kê nhưng chưa cần — item hóa đơn để tự do như mock.
- **Thanh toán một phần (partial).** v1 chỉ hỗ trợ trả đủ; Σ payment SUCCEEDED ≥ total thì hóa đơn PAID.
- **VNPay và nhà cung cấp khác.** Trừu tượng hóa qua interface để cắm sau, nhưng chỉ hiện thực MoMo.

## 3. Mô hình dữ liệu — `V2__billing.sql`

Theo đúng lệ `V3__apartment.sql`: khóa chính UUID, khóa tự nhiên có UNIQUE, ràng buộc CHECK, **không FK xuyên schema**, tiền lưu VND đầy đủ (BIGINT), giao diện tự chia 1000.

**`invoice`**
| Cột | Kiểu | Ghi chú |
|---|---|---|
| id | UUID PK | |
| code | VARCHAR(30) UNIQUE NOT NULL | ví dụ `INV-2026-0001` |
| apartment_code | VARCHAR(20) NOT NULL | trùng định dạng `apartment.code`; kiểm tồn tại ở tầng dịch vụ, không FK |
| period | VARCHAR(7) NOT NULL | kỳ phí `YYYY-MM` |
| status | VARCHAR(20) NOT NULL | CHECK ∈ (UNPAID, PAID, OVERDUE, CANCELLED) |
| issue_date | DATE NOT NULL | |
| due_date | DATE NOT NULL | |
| total_amount | BIGINT NOT NULL | CHECK ≥ 0, VND đầy đủ |
| note | VARCHAR(500) | |
| created_at | TIMESTAMPTZ NOT NULL DEFAULT now() | |

- `UNIQUE (apartment_code, period)` — mỗi căn một hóa đơn mỗi kỳ (nền tảng cho `generate` idempotent).
- Index trên `apartment_code`, `status`.

**`invoice_item`**
| Cột | Kiểu | Ghi chú |
|---|---|---|
| id | UUID PK | |
| invoice_id | UUID NOT NULL | **FK → invoice(id) ON DELETE CASCADE** (cùng schema, cùng cụm dữ liệu) |
| name | VARCHAR(100) NOT NULL | "Phí quản lý", "Phí gửi xe"… |
| amount | BIGINT NOT NULL | CHECK ≥ 0 |
| sort_order | SMALLINT NOT NULL DEFAULT 0 | |

**`payment`**
| Cột | Kiểu | Ghi chú |
|---|---|---|
| id | UUID PK | |
| invoice_id | UUID NOT NULL | FK → invoice(id) |
| amount | BIGINT NOT NULL | CHECK > 0 |
| method | VARCHAR(10) NOT NULL | CHECK ∈ (MANUAL, MOMO) |
| status | VARCHAR(10) NOT NULL | CHECK ∈ (PENDING, SUCCEEDED, FAILED) |
| our_order_id | VARCHAR(50) UNIQUE | orderId gửi MoMo; NULL với MANUAL |
| provider_txn_id | VARCHAR(50) | transId MoMo trả về |
| paid_at | TIMESTAMPTZ | |
| raw_response | JSONB | phản hồi MoMo, để đối soát |
| created_at | TIMESTAMPTZ NOT NULL DEFAULT now() | |

**`apartment_read`** — bản đọc cục bộ dựng từ `apartment.events`
| Cột | Kiểu | Ghi chú |
|---|---|---|
| code | VARCHAR(20) PK | khóa tự nhiên |
| block | VARCHAR(10) | |
| monthly_fee | BIGINT NOT NULL DEFAULT 0 | |
| status | VARCHAR(20) NOT NULL | |
| updated_at | TIMESTAMPTZ NOT NULL DEFAULT now() | |

> Quy tắc đóng băng: dữ liệu tài chính (invoice/payment) **luôn đọc thẳng** từ billing, không nhân bản. `apartment_read` chỉ là bản sao dữ liệu căn hộ (thuộc residence) để billing tự lập hóa đơn mà không gọi mạng — đúng CQRS-lite (mục 5.2).

## 4. API — `/api/v1/billing/**`

Gateway hiện đặt **một luật duy nhất** cho `/api/v1/billing/**` — `hasAnyRole(ADMIN, MANAGER, RESIDENT)` áp cho **mọi phương thức** (`SecurityConfig` dòng 85), khác `residence/**` vốn tách theo HTTP method. Tức là gateway **không chặn ghi**: RESIDENT vẫn `POST` qua được. Vì vậy giới hạn ghi cho ADMIN/MANAGER **bắt buộc làm ở tầng dịch vụ** (đọc `X-Roles` do gateway chuyển xuống, như `ResidentService` đã làm). IPN là ngoại lệ công khai — thêm `/api/v1/billing/payments/momo/ipn` vào `PUBLIC_PATHS`.

| Method | Đường dẫn | Vai trò | Việc |
|---|---|---|---|
| GET | `/invoices` | ADMIN, MANAGER | `Trang<InvoiceResponse>`, kèm item; lọc `?status=&apartment=&period=` |
| GET | `/invoices/{id}` | ADMIN, MANAGER | một hóa đơn + item + payment |
| POST | `/invoices` | ADMIN, MANAGER | tạo thủ công; kiểm apartment_code trong `apartment_read` |
| PATCH | `/invoices/{id}` | ADMIN, MANAGER | sửa item/due_date/note khi còn UNPAID; hủy (CANCELLED) |
| POST | `/invoices/generate?period=YYYY-MM` | ADMIN, MANAGER | sinh hàng loạt, idempotent theo (căn, kỳ) |
| POST | `/invoices/{id}/payments` | ADMIN, MANAGER | ghi nhận thanh toán thủ công |
| POST | `/invoices/{id}/pay/momo` | ADMIN, MANAGER | tạo yêu cầu MoMo, trả `payUrl` |
| GET | `/payments/{orderId}/confirm` | ADMIN, MANAGER | gọi MoMo Query API, verify, settle |
| POST | `/payments/momo/ipn` | **công khai** (PUBLIC_PATHS) | MoMo POST server-to-server, verify, settle |

Lỗi trả RFC 7807 như các dịch vụ hiện có (`ApiException` + `ApiExceptionHandler`).

## 5. Tích hợp MoMo

### 5.1. Trừu tượng hóa
Interface `PaymentGateway` (cùng tinh thần `GateController` của kiến trúc):
```
createPayment(orderId, amount, orderInfo, redirectUrl, ipnUrl) -> { payUrl }
queryStatus(orderId) -> { resultCode, transId, amount, verified }
verifyIpn(payload) -> { orderId, resultCode, transId, amount, verified }
```
Hiện thực `MoMoGateway`. "…" nhà cung cấp khác cắm sau, không sửa nghiệp vụ hóa đơn.

### 5.2. Cấu hình (env, KHÔNG commit)
`application.yml` đọc: `MOMO_ENDPOINT`, `MOMO_PARTNER_CODE`, `MOMO_ACCESS_KEY`, `MOMO_SECRET_KEY`, `MOMO_REDIRECT_URL`, `MOMO_IPN_URL`. Điền placeholder vào `.env.example`, giá trị thật vào `.env` (đã gitignore, như quy tắc key AWS mục 6.6.7). MoMo có test creds sandbox công khai; ghi rõ trong ADR/README.

### 5.3. An toàn
- **Verify HMAC-SHA256** mọi phản hồi từ MoMo (create-response, query-response, IPN) bằng `secretKey`. Chữ ký sai → từ chối, không settle.
- **Idempotent** theo `our_order_id`: hàm `settle(orderId, momoResult)` chỉ chuyển PENDING→SUCCEEDED một lần; gọi lại là no-op. Query (mục 6.3) và IPN (mục 6.4) dùng chung hàm này.
- **Không tin client**: amount lấy từ `payment` trong DB, đối chiếu với amount MoMo trả; lệch → FAILED + cảnh báo log.
- Đường `/payments/momo/ipn` là public ở gateway nhưng chỉ hành động khi chữ ký hợp lệ.

## 6. Luồng

### 6.1. Sinh hóa đơn
- **Thủ công:** `POST /invoices` → kiểm `apartment_code` trong `apartment_read` → total = Σ item → lưu invoice(UNPAID)+item trong một transaction → `outbox.record(billing.events: invoice-issued)` → `201`.
- **Hàng loạt:** `POST /invoices/generate?period=2026-09` → duyệt căn OCCUPIED trong `apartment_read`, mỗi căn tạo hóa đơn "Phí quản lý" = monthly_fee, bỏ qua căn đã có hóa đơn kỳ đó → `201 { đã tạo, bỏ qua }`.

### 6.2. Thanh toán thủ công
`POST /invoices/{id}/payments {amount, method:MANUAL}` → lưu payment(MANUAL, SUCCEEDED, paid_at=now) → nếu Σ SUCCEEDED ≥ total: invoice→PAID → `outbox.record(payment-received)` → `200`.

### 6.3. MoMo — giai đoạn A (tạo yêu cầu)
`POST /invoices/{id}/pay/momo`:
1. Sinh `our_order_id` duy nhất, lưu payment(MOMO, PENDING).
2. `MoMoGateway.createPayment(...)` (signature HMAC) → MoMo `/v2/gateway/api/create`.
3. Verify chữ ký create-response → lưu `payUrl` → trả FE.
4. FE chuyển hướng trình duyệt tới `payUrl`.

### 6.4. MoMo — giai đoạn B (xác nhận, nguồn chân lý)
1. Người dùng trả trong MoMo sandbox → MoMo redirect về `<FE>/billing/return?orderId=...&resultCode=...`.
2. **FE không tin resultCode** → `GET /payments/{orderId}/confirm`.
3. billing → `MoMoGateway.queryStatus(orderId)` → MoMo `/v2/gateway/api/query` → verify HMAC + đối chiếu amount.
4. `settle(orderId, result)`: resultCode==0 & còn PENDING → SUCCEEDED + transId + paid_at + raw_response → invoice PAID → `outbox.record(payment-received)`. Idempotent.
5. FE hiện trạng thái cuối.

### 6.4'. IPN song song (khi có tunnel ngrok/cloudflared)
`POST /payments/momo/ipn` → `MoMoGateway.verifyIpn` → cùng `settle(...)`. Cái nào tới trước chốt, cái sau no-op. Trả `204` (MoMo cần 2xx, không thì retry). Demo không cần tunnel vẫn xong nhờ 6.4.

### 6.5. Sự kiện
- Mọi đổi trạng thái tài chính → outbox cùng transaction → `OutboxPublisher (@Scheduled 1s)` → Kafka
  `billing.events` (invoice-issued/payment-received/overdue/invoice.cancelled). residence dùng event để
  thông báo hóa đơn; access dùng event để cập nhật `billing_overdue_read` và quyết định xe tại cổng.
- `residence` tạo/sửa căn hộ → `apartment.events` → Kafka → **billing `@KafkaListener`** (consumer đầu tiên hệ thống) cập nhật `apartment_read`.

## 7. Frontend

- `src/api/invoices.ts` theo khuôn `apartments.ts`: quy đổi VND↔nghìn đồng, gọi `/billing/*`.
- `BillingManagementPage.tsx`: đổi import từ `mocks/api` sang `api/invoices`; thêm nút **"Thanh toán MoMo"** trên hóa đơn UNPAID → `pay/momo` → redirect.
- Route `/billing/return`: đọc `orderId`, gọi `confirm`, hiện kết quả.
- Xóa phần billing (`invoices`, `getInvoices`, `createInvoice`…) khỏi `src/mocks/api.ts` vì hết người gọi.

## 8. Kiểm thử

Theo lệ repo (căn hộ có ~11 test):
- **Service test:** tạo hóa đơn (kiểm apartment_code, tính total), sinh hàng loạt idempotent, ghi nhận thủ công + chuyển PAID, settle idempotent, đối chiếu amount lệch → FAILED.
- **Controller test:** phân quyền (RESIDENT/SECURITY bị chặn ghi), RFC 7807, mã trạng thái.
- **MoMoGateway test:** dựng chữ ký đúng vector, verify chữ ký sai bị từ chối — dùng HTTP client **giả**, không gọi sandbox thật trong unit test.
- **Smoke thật:** một script tách riêng gọi MoMo sandbox thật (documented, không vào CI).

## 9. Rủi ro & phụ thuộc

| Rủi ro | Giảm nhẹ |
|---|---|
| Consumer Kafka đầu tiên của hệ thống (`apartment.events`→`apartment_read`) — chưa từng chạy | Test consumer riêng; seed lại `apartment_read` bằng cách replay hoặc endpoint đồng bộ tay khi cần |
| Cần creds MoMo sandbox | Dùng test creds công khai của MoMo; ghi vào `.env.example` (placeholder) + ADR |
| URL tunnel đổi mỗi phiên (ngrok free) | Đã chọn Query API làm nguồn chân lý; IPN chỉ là phụ |
| `access-service` rỗng nên `billing.events` chưa có consumer | Chấp nhận: publish làm seam, đúng Outbox Pattern (như apartment/resident hiện tại) |
| Van xả tiến độ: billing có thể gộp vào residence nếu trễ (mục 4.3) | Giữ code billing tự chứa để nếu gộp thì bê nguyên package |

## 10. Thứ tự thực thi (chi tiết sẽ ở kế hoạch)

1. ADR 0012 + cập nhật mục 2.2 / Lịch sử thay đổi.
2. `V2__billing.sql` + entity + repository.
3. Nghiệp vụ hóa đơn: CRUD + generate + thanh toán thủ công + outbox `billing.events`. Test.
4. Consumer `apartment.events` → `apartment_read`. Test.
5. `PaymentGateway` + `MoMoGateway` + config. Test chữ ký/idempotency.
6. Endpoint MoMo: pay/confirm/ipn + PUBLIC_PATHS. Test.
7. Frontend: `invoices.ts`, nút MoMo, route return, gỡ mock.
8. Smoke thật với MoMo sandbox; cập nhật `chuc-nang-theo-vai-tro.md` + `chuc-nang-hien-co.md`.
