# Khẩn cấp (SOS) — cư dân báo, bảo vệ tiếp nhận ưu tiên

**Ngày:** 2026-10-05
**Phạm vi:** cư dân bấm báo khẩn cấp theo loại; hệ thống xác định căn hộ/vị trí, cảnh báo nổi bật
cho bảo vệ và quản lý ở mọi trang, ghi nhận thời gian phản hồi và xử lý — cho RESIDENT, SECURITY, MANAGER.
**Repo:** backend (repo này) + frontend (repo riêng `frontend/`).

---

## 1. Vấn đề

- Cư dân không có cách báo khẩn cấp. `security_incident` (access-service) chỉ do bảo vệ tự nhập,
  không có căn hộ, không có mốc tiếp nhận/xử lý; cư dân và quản lý bị gateway chặn ở `/access/**`.
- Bảo vệ và quản lý không có kênh thông báo nào; màn `/security` chỉ làm mới 30 giây/lần,
  chuông ở header là nút chết. Một ca cháy có thể nằm im tới nửa phút mà không ai thấy.

## 2. Quyết định

| Câu hỏi | Chọn | Lý do |
|---|---|---|
| Cơ chế cảnh báo | **Polling 3 giây** | Trễ tối đa ~3s, không phải dựng WebSocket (chưa có). WS để sau. |
| Vòng đời | **NEW → ACKNOWLEDGED → RESOLVED**, cư dân hủy được khi còn NEW (CANCELLED) | Đo được thời gian phản hồi và thời gian xử lý; còi có điểm dừng rõ ràng (tiếp nhận). |
| Quản lý | **Xem + được báo** (banner, không còi), không thao tác | Bảo vệ là người xử lý tại chỗ. |
| Service sở hữu | **residence-service** | Biết cư dân/căn hộ trực tiếp, không trễ Kafka, cư dân thấy trạng thái ngay. Vẫn ghi outbox event làm chỗ nối cho WS/access sau này. |

## 3. Dữ liệu — `V27__khan_cap.sql` (residence)

Bảng `emergency`:

| Cột | Kiểu | Ghi chú |
|---|---|---|
| `id` | uuid PK | |
| `type` | varchar(20) not null | `FIRE`, `MEDICAL`, `SECURITY`, `GAS_LEAK`, `OTHER` (check constraint) |
| `note` | varchar(500) | Vị trí cụ thể / mô tả, không bắt buộc (vd "hầm B2") |
| `apartment_code` | varchar not null | **Chụp từ hồ sơ cư dân phía server**, không nhận từ client |
| `block` | varchar | Chụp từ `Apartment` |
| `floor` | smallint | Chụp từ `Apartment` |
| `reporter_user_id` | uuid not null | `X-User-Id` |
| `reporter_name` | varchar not null | Chụp từ `Resident` |
| `reporter_phone` | varchar | Chụp từ `Resident` — để bảo vệ gọi lại |
| `status` | varchar(20) not null | `NEW`, `ACKNOWLEDGED`, `RESOLVED`, `CANCELLED` (check constraint) |
| `created_at` | timestamptz not null | |
| `acknowledged_at`, `acknowledged_by` | timestamptz, uuid | |
| `resolved_at`, `resolved_by` | timestamptz, uuid | |
| `resolution_note` | varchar(1000) | |
| `cancelled_at` | timestamptz | |

Chỉ mục: `(status, created_at)` cho truy vấn ca đang mở. Tra ca của một người dựa vào partial unique index bên dưới (quy mô khóa luận không cần thêm chỉ mục `(reporter_user_id, status)`).
Partial unique index `ON emergency(reporter_user_id) WHERE status IN ('NEW','ACKNOWLEDGED')`
— chặn hai ca mở của cùng một người ở mức DB (an toàn khi bấm đúp/đua).

## 4. Luật nghiệp vụ

1. **Tạo:** cư dân phải có hồ sơ `ACTIVE` gắn căn hộ (`residentOf(userId)`), nếu không: chưa gắn hồ sơ → 400, hồ sơ không còn hiệu lực → 403 (cùng cách `VisitorService.register`).
2. **Một ca mở mỗi người:** đã có ca NEW/ACKNOWLEDGED → **409**; giao diện gọi lại `GET .../active` và hiển thị ca đang mở.
3. **Hủy:** chỉ người báo, chỉ khi `NEW` → `CANCELLED`, ghi `cancelled_at`. Trạng thái khác → 409.
4. **Tiếp nhận:** chỉ SECURITY, chỉ khi `NEW` → `ACKNOWLEDGED`, ghi `acknowledged_at/by`. Hai bảo vệ bấm cùng lúc: người sau nhận 409 (đọc có khóa hàng `PESSIMISTIC_WRITE`, cùng cách `ApartmentRepository.findByCodeForUpdate`).
5. **Đóng ca:** chỉ SECURITY, chỉ khi `ACKNOWLEDGED` → `RESOLVED`, ghi `resolved_at/by`, `resolution_note` (không bắt buộc).
6. **Outbox:** mỗi lần chuyển trạng thái ghi `EmergencyEvent` (`raised`/`acknowledged`/`resolved`/`cancelled`) lên topic mới `emergency.events` (thêm vào `Topics` và `create-topics.sh`). Chưa có consumer.

Thời gian phản hồi = `acknowledged_at − created_at`; thời gian xử lý = `resolved_at − created_at`.
Tính ở server, trả trong response dạng giây.

## 5. API

Prefix gateway `/api/v1`.

**Cư dân** (nằm dưới `/residence/resident/**`, gateway đã cho RESIDENT):

| Method | Path | Mô tả |
|---|---|---|
| POST | `/residence/resident/emergencies` | `{type, note?}` → 201 `EmergencyResponse` |
| GET | `/residence/resident/emergencies/active` | Ca đang mở (NEW/ACK) hoặc ca vừa đóng/hủy gần nhất trong 30 phút; 204 nếu không có |
| POST | `/residence/resident/emergencies/{id}/cancel` | → 200 |

**Bảo vệ / quản lý** — luật gateway mới cho `/residence/emergencies/**`, đặt **trước** luật `/residence/**` tổng quát:
GET cho `SECURITY, MANAGER, ADMIN`; POST chỉ `SECURITY`.

| Method | Path | Mô tả |
|---|---|---|
| GET | `/residence/emergencies/active` | Mọi ca NEW + ACKNOWLEDGED, NEW trước rồi `created_at` tăng dần. Endpoint nhẹ cho poll 3s. |
| GET | `/residence/emergencies?status=&page=&size=` | Lịch sử, mới nhất trước, có `responseSeconds`, `handleSeconds` |
| POST | `/residence/emergencies/{id}/acknowledge` | → 200 |
| POST | `/residence/emergencies/{id}/resolve` | `{note?}` → 200 |

`EmergencyResponse`: `id, type, note, apartmentCode, block, floor, reporterName, reporterPhone, status,
createdAt, acknowledgedAt, resolvedAt, cancelledAt, resolutionNote, responseSeconds, handleSeconds`.

## 6. Giao diện — ưu tiên để bảo vệ thấy ngay

### 6.1 Banner khẩn cấp toàn cục (`EmergencyAlertBar`, gắn trong `Layout`)
- Bật cho SECURITY và MANAGER, ở **mọi trang**; poll `GET /residence/emergencies/active` mỗi 3 giây.
  Nhịp poll chạy trong Web Worker (timer luồng chính bị trình duyệt giãn tới ~1 phút khi tab ẩn lâu),
  poll ngay khi tab hiện lại; không chồng poll, mỗi poll quá 5 giây tính là mất kết nối.
  Giả định vận hành: máy trực của bảo vệ để tab hệ thống luôn mở.
- Ca **NEW**: banner nền đỏ, cố định trên cùng, đè lên nội dung. Mỗi ca một dòng:
  icon theo loại + nhãn tiếng Việt (Cháy, Y tế, An ninh, Rò rỉ gas, Khác), **mã căn – block – tầng** (chữ lớn),
  tên + SĐT người báo, ghi chú, đồng hồ "đã chờ m:ss" đếm lên, nút **Tiếp nhận** (chỉ SECURITY).
- Thứ tự: NEW trước, ca chờ lâu nhất trước. `FIRE` và `GAS_LEAK` tô đỏ đậm nhất.
- **Âm thanh (chỉ SECURITY):** còi lặp bằng Web Audio API (không cần file) khi còn ít nhất một ca NEW, dừng khi hết NEW.
  Nếu trình duyệt chặn phát tự động → hiện nút "Bật âm thanh cảnh báo" trong banner.
- Tiêu đề tab nhấp nháy `🚨 KHẨN CẤP` khi còn ca NEW.
- Ca **ACKNOWLEDGED**: thanh vàng thu gọn "Đang xử lý: <căn> – <loại>", nút **Đã xử lý** (mở ô ghi chú, chỉ SECURITY).
- MANAGER: thấy cùng banner, không còi, không nút thao tác.
- Lỗi mạng khi poll: giữ dữ liệu cũ, hiện "mất kết nối" (trong banner đỏ, hoặc dải riêng khi không có ca mới); không làm biến mất cảnh báo.

### 6.2 Trang lịch sử khẩn cấp
- Trang `/emergencies` (bảo vệ + quản lý, mục "Khẩn cấp" ở sidebar): lịch sử phân trang có lọc trạng thái
  (lọc "Chờ tiếp nhận"/"Đang xử lý" để xem ca đang mở), cột thời gian phản hồi / xử lý. Chỉ xem — thao tác nằm ở banner.
- Là trang riêng chứ không phải tab vì `/security` trên `main` frontend là `SecurityOperationsPage` một trang.

### 6.3 Cư dân
- Nút đỏ lớn **Khẩn cấp** ở trang tổng quan cổng cư dân, hiện ngay và độc lập với phần còn lại của trang
  (lỗi/chậm ở phí, khách… không được làm mất nút SOS).
- Bấm → lưới 5 ô loại lớn → ô ghi chú vị trí (không bắt buộc, gợi ý "mặc định: căn hộ của bạn") → nút xác nhận **Gửi** (chống bấm nhầm).
- Sau khi gửi: thẻ trạng thái, poll 5 giây: "Đã gửi – đang chờ bảo vệ" → "Bảo vệ đã tiếp nhận lúc HH:mm" → "Đã xử lý". Nút **Hủy (báo nhầm)** khi còn NEW.
- Nhận 409 → hiển thị luôn ca đang mở thay vì báo lỗi.

## 7. Kiểm thử

**Backend (residence-service):**
- `EmergencyServiceTest` (Mockito): tạo lấy căn hộ từ hồ sơ server; 409 khi đã có ca mở; hủy chỉ khi NEW và đúng người;
  tiếp nhận chỉ khi NEW; đóng chỉ khi ACK; tính `responseSeconds`/`handleSeconds`; ghi outbox đúng loại event.
- `EmergencyControllerTest` (`@WebMvcTest`): mã trạng thái, validate `type`.
- `EmergencyPersistenceTest` (`@DataJpaTest`, Postgres dev, đếm tương đối): partial unique index chặn ca mở thứ hai; truy vấn active đúng thứ tự.
- Gateway: kiểm tra luật mới (RESIDENT bị 403 ở `/residence/emergencies/**`, MANAGER bị 403 khi POST).

**Frontend:** `tsc -b`, oxlint; chạy thật trên trình duyệt: cư dân bấm → bảo vệ thấy banner + còi ≤3s ở trang khác `/security`
→ tiếp nhận (còi tắt, cư dân thấy "đã tiếp nhận") → đóng ca; quản lý thấy banner không có nút.

## 8. Ngoài phạm vi
WebSocket/SSE, push điện thoại, SMS/gọi tự động, hiển thị tên bảo vệ xử lý (chỉ lưu id + giờ),
gộp với `security_incident`, thống kê/biểu đồ thời gian phản hồi.
