# Cảnh báo tự động + WebSocket

**Ngày:** 2026-10-06
**Phạm vi:** access-service tự sinh cảnh báo khi hệ thống từ chối ở cổng (người lạ, xe chưa đăng ký,
không đủ quyền) và đẩy realtime qua WebSocket tới SECURITY, MANAGER, ADMIN.
**Repo:** backend (repo này) + frontend (repo riêng `frontend/`).
**Thứ tự:** phần B trong chuỗi B (cảnh báo) → C (biển số + cổng mô phỏng) → A (MANAGER xem an ninh, bỏ số liệu giả).

---

## 1. Vấn đề

- Mô tả đề tài yêu cầu "cảnh báo khi phát hiện người lạ / xe chưa đăng ký / không đủ quyền". Hiện mặt
  lạ chỉ thành một dòng `access_event` DENIED với `identifier = UNKNOWN`; không ai được báo.
- Topic `security.alerts` có trong `Topics` nhưng chưa ai publish. Gateway đã route `/ws/**` tới
  access-service và nhận `?access_token`, nhưng access-service chưa có WebSocket handler nào.
- `security_incident` chỉ do bảo vệ tự nhập.

## 2. Quyết định

| Câu hỏi | Chọn | Lý do |
|---|---|---|
| Lưu cảnh báo | **Bảng riêng `security_alert`** | Cảnh báo do máy sinh, nhiều và lặp; sự cố do người ghi, cần điều tra. Tách thì tab Sự cố không bị ngập; bảo vệ "chuyển thành sự cố" khi cần. |
| Nguồn cảnh báo | **Mọi dòng `access_event` DENIED do hệ thống quyết định** | Một điểm móc duy nhất; phần C (biển số) cắm vào cùng chỗ. |
| Giao thức realtime | **WebSocket thuần, bản tin JSON `{type, data}`** | Chỉ một luồng phát chung, không cần định tuyến topic như STOMP; không thêm thư viện FE. |
| Fan-out | **Redis pub/sub kênh `ws:broadcast`** | Đúng kiến trúc 2.0 (mục 5.1, 6.5); nhiều instance access-service vẫn nhận đủ. |
| Truyền nội bộ | **Spring event, không vòng qua Kafka**; vẫn ghi outbox `security.alerts` | Đúng ghi chú mục 5.3 / ADR-0010: Kafka là seam tách `notification-service` + truy vết. |
| MANAGER/ADMIN | **Chỉ nhận toast realtime** ở phần này | Màn xem lịch sử cảnh báo + nhật ký thuộc phần A. |

## 3. Phân loại

`AlertClassifier` nhận `AccessEvent` vừa ghi, trả về loại cảnh báo hoặc rỗng:

| Điều kiện trên `access_event` | `loai` | `muc_do` |
|---|---|---|
| `decision != DENIED` | — (không cảnh báo) | |
| `operator_id` có giá trị **và** `access_method = FACE_SCAN` (bảo vệ tự bấm từ chối) | — | |
| `FACE_SCAN`, `identifier = UNKNOWN` | `NGUOI_LA` | `CAO` |
| `FACE_SCAN`, cư dân đã biết | `KHONG_DU_QUYEN` | `TRUNG_BINH` |
| `GATE_SCAN` (khách) | `KHONG_DU_QUYEN` | `TRUNG_BINH` |
| `subject_type = VEHICLE` | `XE_CHUA_DANG_KY` | `TRUNG_BINH` |
| `subject_type = RESIDENT` (xác minh CCCD tay) | `KHONG_DU_QUYEN` | `TRUNG_BINH` |
| Còn lại | — | |

Xác minh tay qua `/access-events/verify` có `operator_id` nhưng **vẫn cảnh báo**: quyết định DENIED
ở đó do hệ thống tra cứu ra, không phải bảo vệ tự chọn. Chỉ nhánh xác nhận khuôn mặt
(`/face/confirm`) là bảo vệ tự quyết.

## 4. Dữ liệu — `V8__canh_bao.sql` (access)

Bảng `security_alert`:

| Cột | Kiểu | Ghi chú |
|---|---|---|
| `id` | uuid PK | |
| `loai` | varchar(30) not null | CHECK `NGUOI_LA`, `XE_CHUA_DANG_KY`, `KHONG_DU_QUYEN` |
| `muc_do` | varchar(20) not null | CHECK `CAO`, `TRUNG_BINH` |
| `dinh_danh` | varchar(120) not null | `identifier` của event (resident id / mã khách / biển số / CCCD / `UNKNOWN`) |
| `ten_doi_tuong` | varchar(150) | `subject_name` của event |
| `can_ho` | varchar(50) | |
| `cong` | varchar(50) | `gate` của event; xác minh tay không có cổng → null |
| `mo_ta` | text not null | Lý do từ chối (`note` của event) |
| `access_event_id` | uuid not null | Event đầu tiên sinh ra cảnh báo |
| `so_lan` | int not null default 1 | Số lần lặp đã gộp |
| `lan_dau` | timestamptz not null | |
| `lan_cuoi` | timestamptz not null | |
| `trang_thai` | varchar(20) not null | CHECK `MOI`, `DA_XU_LY`, `DA_CHUYEN_SU_CO` |
| `incident_id` | uuid | Khi chuyển thành sự cố |
| `nguoi_xu_ly` | uuid | `X-User-Id` |
| `xu_ly_luc` | timestamptz | |
| `ghi_chu` | varchar(500) | |

Index: `(trang_thai, lan_cuoi DESC)`, `(loai, dinh_danh, cong, lan_cuoi DESC)` cho tra gộp.

**Gộp (chống spam):** trước khi tạo mới, tìm cảnh báo cùng `loai` + `dinh_danh` + `cong` (so sánh
`IS NOT DISTINCT FROM` cho `cong` null), `trang_thai = MOI`, `lan_cuoi >= now - 60s`. Có → `so_lan + 1`,
`lan_cuoi = now`, không tạo dòng. Quét mặt vốn đã gộp khung hình 30 giây ở `FaceScanService`, nên một
người lạ đứng lâu chỉ thành một cảnh báo với `so_lan` tăng dần.

**Giữ dữ liệu:** xóa cảnh báo `lan_cuoi` quá 90 ngày, chạy chung `AccessRetentionService`.

## 5. Luồng ghi

```
FaceScanService / ScanService / AccessSecurityService.verify
   └─ ghi access_event (như cũ)
   └─ alertService.tuEvent(savedEvent)          ← dòng duy nhất thêm vào mỗi chỗ
        @Transactional (REQUIRED)
        ├─ AlertClassifier → rỗng thì dừng
        ├─ gộp hoặc INSERT security_alert
        ├─ outbox.record(SecurityAlertEvent)     → security.alerts (alert.raised / alert.repeated)
        └─ publishEvent(AlertChanged)            → Spring event nội bộ
AlertBroadcaster @TransactionalEventListener(AFTER_COMMIT, fallbackExecution = true)
   └─ Redis PUBLISH ws:broadcast {type, data}
RedisWsSubscriber (mỗi instance)
   └─ gửi tới mọi WebSocket session đang mở
```

- `verify` đã có `@Transactional` → cảnh báo commit **cùng** event. `FaceScanService` và `ScanService`
  ghi event không trong transaction → `tuEvent` tự mở transaction riêng ngay sau.
- Ở hai luồng không-transaction, **lỗi ghi cảnh báo được log ERROR và nuốt**: quyết định DENIED đã
  nằm trong `access_event`, kiosk không được vỡ vì một bước phụ. Luồng `verify` thì lỗi rollback cả hai
  (giữ đúng bảo đảm outbox).
- Xử lý / chuyển sự cố cũng phát `AlertChanged` → bản tin `canh-bao.cap-nhat`.

## 6. API (access-service, gateway `/api/v1/access/**` = SECURITY)

| Method + path | Mô tả |
|---|---|
| `GET /security/alerts?trangThai=MOI&page&size` | Mặc định `MOI`, sắp `lan_cuoi DESC`, size mặc định 50 |
| `GET /security/alerts/dem-moi` | `{ "soLuong": n }` cho huy hiệu menu |
| `PATCH /security/alerts/{id}/xu-ly` body `{ghiChu?}` | `MOI → DA_XU_LY`; khác `MOI` → `409` |
| `POST /security/alerts/{id}/chuyen-su-co` body `{ghiChu?}` | Tạo `security_incident` (title theo loại, type = `loai`, severity = `HIGH`/`MEDIUM`, location = `cong` hoặc "Không rõ", description = `mo_ta` + ghi chú, reporter = người bấm); alert → `DA_CHUYEN_SU_CO`, lưu `incident_id`. Khác `MOI` → `409` |

DTO `AlertResponse`: mọi cột ở mục 4 trừ `nguoi_xu_ly`, tên trường camelCase.

## 7. WebSocket

- Endpoint **`/ws/realtime`** trong access-service. Route gateway `access-ws` không StripPrefix nên service
  nhận nguyên path. **Không dùng `/ws` trơn:** `SecurityConfig.bearerTokenConverter` chỉ đọc
  `?access_token` khi path bắt đầu bằng `/ws/` — `/ws` trơn sẽ `401`. Vite (`/ws` → ws) và nginx
  (`location /ws/`) đã proxy sẵn.
- Allowed origins: `*` ở handler (nguồn gốc đã được nginx/Vite cùng origin và gateway xác thực token).
- Xác thực đã nằm ở gateway (`hasAnyRole ADMIN, MANAGER, SECURITY` + `?access_token`). Handler đọc
  `X-Roles` / `X-User-Id` từ handshake để log; **không** lọc theo vai trò ở phần này vì cả ba vai trò
  đều nhận cảnh báo.
- Bản tin server → client:

```json
{ "type": "canh-bao.moi",      "data": { ...AlertResponse } }
{ "type": "canh-bao.cap-nhat", "data": { ...AlertResponse } }
```

  `canh-bao.moi` cho cả lần đầu lẫn lần gộp (FE thay thế theo `id`). Client không gửi gì; server bỏ
  qua mọi tin client gửi lên.
- Gửi tới session bằng `ConcurrentWebSocketSessionDecorator` (giới hạn thời gian + buffer) để một
  client chậm không chặn các client khác; session lỗi thì đóng và bỏ khỏi danh sách.
- Redis chết: cảnh báo vẫn trong DB, chỉ mất đẩy realtime; log WARN, không ném.

## 8. Frontend

- `src/realtime/useRealtime.ts`: một kết nối duy nhất mở trong `Layout` cho ADMIN/MANAGER/SECURITY,
  URL `ws(s)://<host>/ws/realtime?access_token=<token>`; tự kết nối lại lùi dần 1s → 2s → 5s → 10s (trần);
  cho phép component đăng ký handler theo `type`. Token hết hạn → lấy token mới từ auth store ở
  lần kết nối lại.
- Toast cảnh báo mới (cả ba vai trò): loại + định danh/tên + cổng + giờ; `NGUOI_LA` màu đỏ.
- **SECURITY:** tab mới **Cảnh báo** (`/security/canh-bao`) trong Kiểm soát ra vào: danh sách `MOI`,
  mỗi dòng có `so_lan`, nút **Đã xử lý** và **Chuyển thành sự cố** (ô ghi chú tùy chọn). Nhận
  `canh-bao.moi` / `canh-bao.cap-nhat` thì cập nhật danh sách tại chỗ; mỗi lần kết nối lại thì tải lại
  danh sách. Huy hiệu menu dùng `GET /security/alerts/dem-moi` trong `useNavBadges` và được làm mới
  khi có bản tin.
- MANAGER/ADMIN chỉ toast ở phần này.

## 9. Lỗi và biên

| Tình huống | Xử lý |
|---|---|
| ai-service chết khi quét mặt | Như cũ (fail-closed, không có event DENIED tự động → không cảnh báo) |
| Hai bảo vệ cùng bấm xử lý | Cập nhật có điều kiện `WHERE trang_thai = 'MOI'`; người sau nhận `409` |
| Gộp đua (hai event cùng lúc) | Chấp nhận có thể ra hai dòng; không khóa |
| WebSocket mất kết nối | FE tự nối lại + tải lại danh sách; không mất cảnh báo |

## 10. Kiểm thử

- Unit: `AlertClassifier` đủ các dòng bảng mục 3; quy tắc gộp (trong/ngoài 60s, khác cổng, đã xử lý).
- `@DataJpaTest` trên DB nháp (không dùng `srp` dùng chung): V8 chạy, CHECK đúng, truy vấn gộp, cập
  nhật có điều kiện.
- Service: `xu-ly`, `chuyen-su-co` (tạo incident, 409 khi lặp); outbox có dòng `security.alerts`.
- Tích hợp WebSocket: `@SpringBootTest(webEnvironment = RANDOM_PORT)` + `StandardWebSocketClient` thật;
  gọi `alertService.tuEvent(...)` → client nhận `canh-bao.moi`. Redis dùng instance dev; thiếu Redis thì
  test bỏ qua có điều kiện.
- FE: `npm run build` + lint; E2E tay: quét mặt lạ ở `/quet-mat` → toast ở tab SECURITY và tab MANAGER,
  tab Cảnh báo hiện dòng, bấm xử lý thì tab kia tự gỡ.

## 11. Ngoài phạm vi

- Email cảnh báo (chưa có SMTP trong stack).
- Snapshot S3 cho người lạ.
- Chuyển banner khẩn cấp từ polling sang WebSocket (rẻ khi hạ tầng này đã có — làm sau).
- MANAGER xem danh sách / lịch sử cảnh báo (phần A).
- Biển số tự động (phần C — sẽ gọi `alertService.tuEvent` như ba nguồn trên).
