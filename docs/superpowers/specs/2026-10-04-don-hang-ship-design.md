# Đơn hàng ship — bảo vệ nhận hộ, cư dân xác nhận lấy

**Ngày:** 2026-10-04
**Phạm vi:** bảo vệ ghi nhận hàng shipper gửi, cư dân xem và xác nhận lấy, bảo vệ giao tận tay —
cho SECURITY, RESIDENT, ADMIN, MANAGER.
**Thay thế:** luồng giao hàng dựa trên `resident_visitor` (mục đích "Giao hàng", HOLD/HANDOVER).
Luồng khách thăm (`visitor`, spec `2026-10-02-khach-tham-hop-nhat-design.md`) không đổi.

---

## 1. Vấn đề

Hàng shipper gửi hiện được ghi như **một lượt khách** trong `resident_visitor`:

- Trộn khái niệm "khách" với "hàng"; không có số lượng kiện.
- Cư dân không có danh sách đơn chưa nhận / đã nhận.
- Cư dân không có cách báo "tôi xuống lấy"; bảo vệ không biết ai đang chờ.
- Tra cứu cư dân của bảo vệ không tìm được theo số điện thoại.

**Quyết định:** tạo thực thể riêng `parcel` trong residence-service, gỡ luồng giao hàng cũ.

## 2. Luồng nghiệp vụ

1. Shipper đưa hàng cho bảo vệ, đọc SĐT / tên / mã căn hộ người nhận.
2. Bảo vệ tìm → danh sách cư dân ACTIVE **có tài khoản** → chọn một người → nhập số lượng
   kiện (≥ 1) và ghi chú (tùy chọn) → Lưu. Một lần lưu = **một bản ghi** có `quantity`.
3. Người nhận được thông báo cá nhân và thấy đơn ở mục "Chưa nhận".
4. Cư dân bấm **"Xác nhận lấy hàng"** → đơn chuyển `REQUESTED`.
5. Bảo vệ thấy đơn ở mục **"Cư dân đang chờ lấy"** (đầu tab, badge số lượng) → giao hàng →
   bấm **Đã giao** → `PICKED_UP`, cư dân nhận thông báo đã giao.

Đơn thuộc về **đúng cư dân được chọn**: chỉ người đó thấy, nhận thông báo và xác nhận lấy.
Thành viên khác cùng căn không thấy.

## 3. Dữ liệu — residence-service, `V25__don_hang.sql`

Bảng `parcel`:

| Cột | Kiểu | Ghi chú |
|---|---|---|
| `id` | UUID PK | |
| `resident_id` | UUID NOT NULL | không khóa ngoại — bản ghi lịch sử, như visitor.nguoi_moi_id |
| `recipient_user_id` | UUID NOT NULL | tài khoản người nhận, chụp tại lúc tạo |
| `resident_name` | VARCHAR(100) NOT NULL | chụp tại lúc tạo |
| `apartment_code` | VARCHAR NOT NULL | chụp tại lúc tạo, để lọc/hiển thị |
| `quantity` | INT NOT NULL | CHECK `quantity BETWEEN 1 AND 99` |
| `note` | VARCHAR(255) | tùy chọn |
| `status` | VARCHAR NOT NULL | CHECK trong `WAITING, REQUESTED, PICKED_UP, CANCELLED` |
| `received_by` | UUID NOT NULL | bảo vệ tạo |
| `received_at` | TIMESTAMPTZ NOT NULL | |
| `requested_at` | TIMESTAMPTZ | khi cư dân bấm lấy |
| `closed_by` | UUID | bảo vệ giao hoặc hủy |
| `closed_at` | TIMESTAMPTZ | |

Index: `(recipient_user_id, status)`, `(status, received_at)`.

### Trạng thái

```
WAITING ──(cư dân xác nhận lấy)──▶ REQUESTED ──(bảo vệ Đã giao)──▶ PICKED_UP
   │                                                    ▲
   ├──────────────(bảo vệ Đã giao, cư dân đi ngang)─────┘
   └──(bảo vệ Hủy — nhập nhầm)──▶ CANCELLED
```

- `CANCELLED` chỉ từ `WAITING`. Đơn đã `REQUESTED` thì không hủy được (cư dân đang xuống).
- Mọi chuyển trạng thái dùng `UPDATE parcel SET … WHERE id = ? AND status IN (…)`; 0 dòng → 409.
  Hai bảo vệ cùng bấm Đã giao thì chỉ một người thành công.

## 4. API — `/api/v1/residence/parcels`

Controller đọc `X-User-Id`, `X-Roles` từ header gateway, như `VisitorController`.

| Endpoint | Role | Hành vi |
|---|---|---|
| `GET /recipients?query=` | SECURITY | Cư dân ACTIVE có `userId`, khớp tên / SĐT / mã căn hộ (contains, không phân biệt hoa thường), tối đa 20. Trả `residentId, fullName, phone, apartmentCode, block` |
| `POST /` `{residentId, quantity, note}` | SECURITY | Tạo `WAITING`; ghi thông báo PERSONAL `PARCEL_ARRIVED` cho `recipient_user_id` |
| `GET /?status=&query=&page=&size=` | SECURITY, ADMIN, MANAGER: mọi đơn · RESIDENT: chỉ đơn có `recipient_user_id` = mình | Phân trang `PageResponse`. Mặc định sắp `REQUESTED` trước, rồi `received_at` mới nhất. `query` lọc theo mã căn / tên (không áp cho RESIDENT). `status` nhận nhiều giá trị, cách nhau dấu phẩy |
| `POST /{id}/request-pickup` | RESIDENT, chủ đơn | `WAITING → REQUESTED`, set `requested_at`. Đơn của người khác → 404 |
| `POST /{id}/hand-over` | SECURITY | `WAITING`/`REQUESTED → PICKED_UP`; thông báo `PARCEL_PICKED_UP` |
| `POST /{id}/cancel` | SECURITY | `WAITING → CANCELLED`; không thông báo |

Response đơn: `id, residentName, apartmentCode, quantity, note, status, receivedAt, requestedAt, closedAt`.

**Lỗi:**
- `POST /` với cư dân không ACTIVE hoặc không có tài khoản → 422.
- Chuyển trạng thái không hợp lệ → 409.
- Role không đúng cho endpoint → 403.

**Thông báo cư dân** dùng bảng `resident_notification` hiện có (audience `PERSONAL`, `user_id` =
người nhận), ví dụ: "Bạn có 3 kiện hàng tại chốt bảo vệ" / "Bạn đã nhận 3 kiện hàng".

**Gateway** (`SecurityConfig`): thêm luật `/api/v1/residence/parcels`, `/api/v1/residence/parcels/**`
→ `hasAnyRole("ADMIN","MANAGER","SECURITY","RESIDENT")`, đặt **trước** luật `/residence/**`
tổng quát, cạnh luật `/visitors/**`. Phân quyền chi tiết làm ở service.

**Bảo vệ "nhận thông báo"** không cần kho thông báo mới: chính đơn `REQUESTED` là thông báo.
Frontend bảo vệ hỏi `GET /parcels?status=REQUESTED` mỗi 5 giây.

## 5. Gỡ luồng giao hàng cũ

**Backend**
- residence: `createSecurityDelivery`, `updateSecurityDelivery`, `notifyDeliveryResidents`,
  endpoint `/resident/internal/security/deliveries*`, DTO liên quan, nhánh duyệt shipper của
  cư dân trên `resident_visitor`.
- access: `createDelivery`, `deliveries`, `updateDelivery` trong `AccessSecurityController` /
  `AccessSecurityService`, `CreateDeliveryRequest`, `DeliveryActionRequest`.
- Dòng shipper cũ trong `resident_visitor` để nguyên, không migrate.

**Hệ quả cần biết:** luồng cũ cho cư dân **duyệt / từ chối shipper lên tận cửa**. Luồng mới
không có bước này — shipper luôn để hàng ở chốt bảo vệ.

**Frontend:** bỏ `createDelivery/deliveries/updateDelivery` trong `api/access.ts`, khối
"Shipper đang chờ xác nhận" và "Hàng đang giữ tại chốt" trong `ResidentPortalPage.tsx`, phần
shipper trong `TongQuanTab.tsx` và `ManagerOperationsPage.tsx`.

## 6. Frontend (repo `frontend`, nhánh riêng)

Module mới `src/api/parcels.ts` gọi các endpoint mục 4.

### 6.1 Bảo vệ — `GiaoHangTab.tsx` (viết lại)
- **Ghi nhận hàng:** ô tìm (debounce 300 ms) → danh sách cư dân (tên, SĐT, căn hộ) → bấm chọn →
  ô số lượng (mặc định 1) + ghi chú → Lưu. Lưu xong xóa form, giữ ô tìm trống.
- **Cư dân đang chờ lấy** (`REQUESTED`), nổi bật, ở trên: tên, căn hộ, số kiện, chờ bao lâu,
  nút **Đã giao**.
- **Đang giữ** (`WAITING`): nút **Đã giao**, **Hủy** (có hỏi lại).
- Tự làm mới 5 giây. Badge số `REQUESTED` trên tab Giao hàng ở `SecurityLayout`; toast khi số
  `REQUESTED` tăng so với lần trước.
- `TongQuanTab`: thẻ "Cư dân đang chờ lấy hàng" thay cho "shipper đang chờ".

### 6.2 Cư dân — mục "Đơn hàng" trong `ResidentPortalPage`
- Route `/resident/parcels`, mục sidebar "Đơn hàng"; thêm vào `ROUTE_ROLES`.
- Tab **Chưa nhận** (`WAITING`, `REQUESTED`): đơn `WAITING` có nút **Xác nhận lấy hàng**; đơn
  `REQUESTED` hiển thị "Đang chờ bảo vệ giao".
- Tab **Đã nhận** (`PICKED_UP`), mới nhất trước. Đơn `CANCELLED` không hiển thị cho cư dân.
- Dashboard cư dân: thẻ số kiện chưa nhận.

### 6.3 Admin / Manager
- Trang "Đơn hàng" chỉ xem: bảng đơn, lọc trạng thái + ô tìm căn hộ/tên, phân trang.

## 7. Kiểm thử

**residence**
- `ParcelServiceTest`: mọi chuyển trạng thái hợp lệ / không hợp lệ; RESIDENT không xem/xác nhận
  được đơn người khác (404); RESIDENT không gọi được hand-over/cancel (403); tạo đơn cho cư dân
  MOVED_OUT hoặc không có tài khoản → 422; tạo / giao ghi đúng một thông báo cho đúng người.
- `ParcelPersistenceTest` (Postgres thật, như `VisitorPersistenceTest`): CHECK `quantity`,
  `status`; tìm người nhận khớp SĐT; danh sách sắp `REQUESTED` trước.
- `ParcelHandOverConcurrencyTest`: hai luồng cùng hand-over → đúng một thành công, một 409.
- `ParcelControllerTest` (`@WebMvcTest`): đọc header, mã lỗi.

**gateway**
- SECURITY, RESIDENT, ADMIN, MANAGER gọi được `/residence/parcels/**`; RESIDENT vẫn bị chặn ở
  `/residence/residents`.

**Đầu cuối** — curl + jq qua gateway với `$TOKEN_BV` và `$TOKEN_CD`: bảo vệ tìm theo SĐT → tạo
3 kiện → cư dân thấy thông báo và đơn `WAITING` → request-pickup → bảo vệ thấy trong
`status=REQUESTED` → hand-over → cư dân thấy `PICKED_UP`.

## 8. Các lát PR

| Lát | Nội dung | Phụ thuộc |
|---|---|---|
| 1. BE | V25, `Parcel*` ở residence, gateway, test mục 7 | — |
| 2. FE | Mục 6.1, 6.2, 6.3 | 1 |
| 3. Dọn | Mục 5 (BE + FE); cập nhật `docs/chuc-nang-theo-vai-tro.md` | 2 |

Contract giữa lát 1 và 2 là mục 4.

## 9. Ngoài phạm vi

- Ảnh chụp kiện hàng, mã vận đơn, tên đơn vị vận chuyển.
- Push thời gian thực (WebSocket/SSE), kho thông báo cho bảo vệ.
- Cư dân hủy yêu cầu lấy, ủy quyền người khác lấy hộ.
- Nhắc đơn để lâu chưa lấy.
