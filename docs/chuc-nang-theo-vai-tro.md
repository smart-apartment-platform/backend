# Chức năng theo vai trò

**Đề tài:** Nền tảng quản trị thông minh dành cho Ban quản lý chung cư — tích hợp AI Agent và Computer Vision để tự động hóa kiểm soát ra vào

| | |
|---|---|
| **Loại tài liệu** | Báo cáo hiện trạng, cắt theo vai trò người dùng |
| **Cập nhật** | 2026-09-04 |
| **Phạm vi** | `backend` @ `55e58b8` · `frontend` @ `6cb4c73` |
| **Cách xác lập** | Tạo 4 tài khoản thật (mỗi vai trò một cái), gọi từng endpoint qua gateway và đăng nhập thật vào giao diện bằng trình duyệt |

[`chuc-nang-hien-co.md`](chuc-nang-hien-co.md) trả lời "hệ thống chạy được cái gì". Tài liệu này trả lời câu khác: **một người thuộc vai trò X đăng nhập vào lúc này thì làm được gì, và còn thiếu gì.** Quyền theo thiết kế lấy từ [mục 9.2](kien-truc-he-thong.md#92-phân-quyền-theo-vai-trò); phạm vi chức năng lấy từ [mục 2.1](kien-truc-he-thong.md#21-trong-phạm-vi-bắt-buộc--theo-mô-tả-đề-tài).

Mọi con số HTTP dưới đây là kết quả gọi thật, không suy từ mã nguồn.

Ký hiệu: **✅ chạy thật** (backend có endpoint + giao diện gọi đúng) · **🟡 chỉ có giao diện** (dữ liệu giả trong `src/mocks/api.ts`) · **❌ chưa có gì**

---

## 1. Tóm tắt

| Vai trò | Chạy thật | Chỉ có giao diện | Chưa có gì |
|---|---|---|---|
| `ADMIN` | Đăng nhập · Hồ sơ · **Tài khoản** · **Cư dân** · **Căn hộ** · **Hóa đơn** | Hộ gia đình · Phương tiện · Camera | Khách thăm · Ra vào · Cảnh báo · AI Agent · Dashboard |
| `MANAGER` | Đăng nhập · Hồ sơ · **Cư dân** · **Căn hộ** · **Hóa đơn** | Hộ gia đình · Phương tiện · Camera | Khách thăm · Ra vào · Cảnh báo · AI Agent · Dashboard |
| `RESIDENT` | Đăng nhập · Hồ sơ | — | Mọi thứ còn lại (`/billing` nay gọi backend thật nhưng RESIDENT nhận `403`) |
| `SECURITY` | Đăng nhập · Hồ sơ | Camera | Mọi thứ còn lại |

**Đọc bảng này theo một câu:** `ADMIN` và `MANAGER` đã có nghiệp vụ thật để làm; `RESIDENT` và `SECURITY` đăng nhập vào chỉ xem được hồ sơ của chính mình, mọi màn hình khác của họ là dữ liệu giả hoặc bị chặn quyền.

---

## 2. Nền tảng dùng chung cho cả 4 vai trò ✅

Đây là phần duy nhất mọi vai trò đều dùng được thật.

| Chức năng | Endpoint | Kết quả đo |
|---|---|---|
| Đăng nhập | `POST /api/v1/identity/auth/login` | `200` + `accessToken` / `refreshToken` |
| Xem phiên hiện tại | `GET /api/v1/identity/auth/me` | `200` với cả 4 vai trò |
| Làm mới token | `POST /api/v1/identity/auth/refresh` | `200`, token cũ bị xoay vòng |
| Đăng xuất | `POST /api/v1/identity/auth/logout` | `204`; sau đó access token → `401`, refresh token → `401` |
| Hồ sơ cá nhân | `GET` · `PATCH /api/v1/identity/auth/me` | `200`; màn hình `/profile` mở được với cả 4 vai trò |
| Tự đăng ký | `POST /api/v1/identity/auth/register` | `201`, tài khoản mới luôn nhận vai trò `RESIDENT` |

Hai điểm cần biết:

- **Đăng xuất thu hồi token ngay lập tức.** Không phải chỉ xóa ở trình duyệt — đã kiểm chứng access token bị chặn ngay sau khi gọi.
- **`register` có ở backend nhưng giao diện cố tình không mở.** Màn hình đăng nhập ghi rõ "hệ thống không mở đăng ký tự do". Endpoint vẫn công khai ở gateway, ai biết đường dẫn vẫn gọi được và tự tạo được tài khoản `RESIDENT`.

---

## 3. `ADMIN`

**Quyền theo thiết kế:** toàn quyền.

### Chạy thật ✅

| Chức năng | Backend | Giao diện |
|---|---|---|
| Quản lý tài khoản | `/api/v1/identity/users` — `GET` `200`, `POST` `201` | `/accounts` gọi thật `GET /identity/users` |
| Danh bạ cư dân | `/api/v1/residence/residents` — `GET` `200`, `POST`/`PATCH`/`DELETE` qua được | `/residents` gọi thật |
| Danh mục căn hộ | `/api/v1/residence/apartments` — `GET` `200`, `POST`/`PATCH`/`DELETE` qua được | `/apartments` gọi thật, hiển thị người đang ở suy ra từ bảng `resident` |
| Hóa đơn & thanh toán | `/api/v1/billing/invoices` — `GET`/`POST`/`PATCH` qua được; `POST /invoices/generate`, thanh toán thủ công và `POST /invoices/{id}/pay/momo` trả `payUrl` MoMo sandbox thật (`https://test-payment.momo.vn/...`) | `/billing` gọi thật |

Đăng nhập xong vào thẳng `/accounts`, menu hiện đủ 7 mục.

### Còn thiếu ❌

Kiểm soát ra vào · nhận diện khuôn mặt/biển số · cảnh báo an ninh · AI Agent · dashboard vận hành. Ba mục trong menu (`hộ gia đình`, `phương tiện`, `camera`) mở ra được nhưng là dữ liệu giả. Khách thăm nay đã có — xem [mục 12](#12-khách-thăm-cập-nhật-2026-10-06).

---

## 4. `MANAGER`

**Quyền theo thiết kế:** cư dân, căn hộ, hóa đơn, doanh thu, cảnh báo, dashboard.

### Chạy thật ✅

Giống hệt `ADMIN` **trừ quản lý tài khoản** — `GET /identity/users` trả `403`, và mục "Quản lý tài khoản" không xuất hiện trong menu. Đăng nhập xong vào thẳng `/residents`, menu 6 mục.

### Còn thiếu ❌

Doanh thu — nằm trong quyền của vai trò này — **chưa có backend**. Cảnh báo và dashboard cũng chưa có. Xem [mục 7](#7-một-dịch-vụ-chưa-có-endpoint-nào).

---

## 5. `RESIDENT`

**Quyền theo thiết kế:** chỉ dữ liệu của chính mình.

### Chạy thật ✅

Đăng nhập, xem/sửa hồ sơ cá nhân. Hết.

### Đo được nhưng không dùng tới

`GET /api/v1/residence/apartments` trả `200` cho vai trò này — đọc được **toàn bộ** danh mục căn hộ của tòa nhà, kèm tên người đang ở từng căn. Giao diện không mở đường vào `/apartments` cho `RESIDENT`, nhưng gọi thẳng API thì lấy được. Trong khi đó `GET /residents` trả `403`, chặn ở [`ResidentService`](../backend/residence-service/src/main/java/vn/edu/srp/residence/ResidentService.java) chứ không phải ở gateway.

### Còn thiếu ❌

- **Hóa đơn của chính mình** — `billing-service` giờ có backend thật, nhưng chỉ cho `ADMIN`/`MANAGER` xem (`InvoiceService.DUOC_XEM`). Sau khi đăng nhập, `RESIDENT` bị đưa vào `/billing`, màn hình gọi `GET /api/v1/billing/invoices` thật nhưng nhận `403` — chưa có luồng "xem hóa đơn của chính mình" (self-pay, ngoài phạm vi đề tài).
- **Lọc theo phạm vi bản ghi.** Đây là khoảng trống lớn nhất của vai trò này: gateway chỉ chặn theo đường dẫn và phương thức, chưa dịch vụ nào biết "bản ghi này thuộc về ai". Nguyên tắc "chỉ dữ liệu của chính mình" hiện chưa được thực thi ở đâu cả.
- Xem lịch sử ra vào của căn hộ mình · phương tiện của mình. (Đăng ký khách thăm nay đã có — xem [mục 12](#12-khách-thăm-cập-nhật-2026-10-06).)

---

## 6. `SECURITY`

**Quyền theo thiết kế:** kiểm soát ra vào, cảnh báo, lịch sử — **không** xem dữ liệu tài chính.

### Chạy thật ✅

Đăng nhập, xem/sửa hồ sơ cá nhân. Hết.

Phần "không xem được tài chính" thì đã đúng: `GET /api/v1/billing/**` trả `403` ngay tại gateway. Nhưng đó là chặn một thứ chưa tồn tại.

### Còn thiếu ❌

**Toàn bộ nghiệp vụ của vai trò này.** `access-service` không có endpoint nào. Nhận diện khuôn mặt, nhận diện biển số, đối chiếu quyền, mở cổng, nhật ký ra vào, cảnh báo người lạ/xe lạ — chưa có gì.

Màn hình `/cameras` hiển thị 6 camera với trạng thái "Trực tuyến"/"Mất kết nối", dòng "CCTV Server: OK" và "Storage: 78%". Tất cả là chuỗi cứng trong mã nguồn giao diện.

---

## 7. Một dịch vụ chưa có endpoint nào

`access-service` (cổng 8083) khởi động được, `actuator/health` trả `UP`, kết nối đủ database — nhưng **không có `@RestController` nào**. Mọi đường dẫn nghiệp vụ đều trả `404` với chính vai trò được gateway cho phép:

```
GET /api/v1/access/cameras     ADMIN 404 · MANAGER 404 · RESIDENT 403 · SECURITY 404
```

`403` là gateway chặn đúng vai trò; `404` là vai trò qua được gateway nhưng phía sau không có gì.

`billing-service` (cổng 8084) không còn thuộc nhóm này — nay có CRUD hóa đơn, sinh hóa đơn theo kỳ, thanh toán thủ công và MoMo (`pay`/`confirm`/`ipn`), xem mục 3 và mục 4.

---

## 8. Ma trận phân quyền đã đo

Bốn tài khoản thật × bốn phương thức. Với lệnh ghi, body gửi rỗng và id không tồn tại để phân biệt "bị chặn" (`403`) với "được phép nhưng dữ liệu sai" (`400`/`404`) mà không tạo dữ liệu rác.

| Endpoint | `ADMIN` | `MANAGER` | `RESIDENT` | `SECURITY` |
|---|---|---|---|---|
| `GET /identity/auth/me` | 200 | 200 | 200 | 200 |
| `GET /identity/users` | **200** | 403 | 403 | 403 |
| `POST /identity/users` | 400 | 403 | 403 | 403 |
| `GET /residence/residents` | **200** | **200** | **403** | 403 |
| `GET /residence/apartments` | **200** | **200** | **200** | 403 |
| `POST /residence/apartments` | 400 | 400 | 403 | 403 |
| `PATCH /residence/apartments/{id}` | 404 | 404 | 403 | 403 |
| `PATCH /residence/residents/{id}` | 404 | 404 | 403 | 403 |
| `DELETE /residence/apartments/{id}` | 404 | 404 | 403 | 403 |

**`RESIDENT` bị chặn ở `/residents` nhưng qua được `/apartments`** — hai chỗ này chặn ở hai tầng khác nhau. Gateway cho `RESIDENT` đọc mọi thứ dưới `/residence/**`; riêng danh bạ cư dân bị `ResidentService` chặn thêm vì chứa CCCD, số điện thoại, ngày sinh. Danh mục căn hộ không có tầng chặn thứ hai.

---

## 9. Ba màn hình chỉ có giao diện 🟡

| Màn hình | Vai trò vào được | Nguồn dữ liệu |
|---|---|---|
| `/households` | ADMIN, MANAGER | `src/mocks/api.ts` — mảng trong bộ nhớ |
| `/vehicles` | ADMIN, MANAGER | như trên |
| `/cameras` | ADMIN, MANAGER, SECURITY | như trên |

Mảng nằm trong bộ nhớ tab, không dùng `localStorage` — **F5 là mất sạch mọi thay đổi**.

`/billing` đã ra khỏi danh sách này — nay gọi `billing-service` thật (CRUD hóa đơn, sinh hóa đơn theo kỳ, thanh toán thủ công và MoMo), xem mục 3 và mục 4.

Hai điểm phải xử lý khi nối backend thật cho các màn hình còn lại:

1. **Mã căn hộ trong mock không khớp dữ liệu thật.** Mock dùng `A-101`, `B-201`, `C-305`; danh mục thật là `A1-101`, `B2-202`, `C3-210`. Nối thẳng sẽ tạo bản ghi trỏ vào căn hộ không tồn tại.
2. **Chưa có topic Kafka cho hộ gia đình và phương tiện** trong 8 topic hiện có.

---

## 10. Tự kiểm chứng lại

```bash
# Dựng cả hệ thống
.claude/skills/run-smart-apartment-platform/dev.sh up

# Lấy token của một vai trò rồi gọi thử
TOKEN=$(curl -s -X POST localhost:8080/api/v1/identity/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"test.manager","password":"TestSrp@2026"}' | jq -r .accessToken)

curl -s -o /dev/null -w '%{http_code}\n' localhost:8080/api/v1/identity/users \
  -H "Authorization: Bearer $TOKEN"          # 403 — MANAGER không quản lý tài khoản

curl -s -o /dev/null -w '%{http_code}\n' localhost:8080/api/v1/residence/residents \
  -H "Authorization: Bearer $TOKEN"          # 200 — MANAGER xem được danh bạ
```

Bốn tài khoản thử nghiệm (`test.admin`, `test.manager`, `test.resident`, `test.security`) dùng chung mật khẩu `TestSrp@2026`, tạo ngày 2026-09-03 — **DEV ONLY**, xóa trước khi demo.

---

## 11. Một dòng sai trong tài liệu cũ

[`chuc-nang-hien-co.md`](chuc-nang-hien-co.md) mục "Ma trận đã kiểm chứng" ghi `RESIDENT` `GET residents` = "qua", và khẳng định "`RESIDENT` hiện `GET` được dữ liệu của **mọi** cư dân". Đo lại ngày 2026-09-03 cho kết quả `403`: `ResidentService` chỉ cho `ADMIN` và `MANAGER` xem danh bạ. Mã đã siết, dòng tài liệu đó chưa cập nhật theo.

---

## 12. Khách thăm (cập nhật 2026-10-06)

Mục này **không phải kết quả đo lại** như các mục trên; nó ghi lại thay đổi theo spec [`2026-10-02-khach-tham-hop-nhat-design.md`](superpowers/specs/2026-10-02-khach-tham-hop-nhat-design.md) (lát 4 — dọn hệ thống cũ).

Khách thăm giờ **chỉ còn một hệ thống**: bảng `residence.visitor`, API `/api/v1/residence/visitors/**` (`VisitorController`) và cổng quét `POST /api/v1/access/security/gate/scan`. Hệ thống cũ `resident_visitor` chỉ còn giữ **phiếu shipper**.

| Vai trò | Làm được gì |
|---|---|
| `RESIDENT` | Đăng ký khách trước (khoảng giờ hiệu lực) → chờ ban quản lý duyệt → nhận mã QR gửi khách. Xác nhận hoặc từ chối khách vãng lai bảo vệ báo lên cho căn mình. Xem lượt khách của mình tại `GET /visitors/toi`. |
| `MANAGER` / `ADMIN` | Duyệt hoặc từ chối lượt cư dân đăng ký trước; xem toàn bộ lượt khách. Ô "khách chờ duyệt" ở tổng quan quản lý đếm lượt `CU_DAN` đang `CHO_DUYET`. |
| `SECURITY` | Tạo lượt khách vãng lai tại quầy (chờ cư dân xác nhận; được ghi đè sau khi gọi điện, bắt buộc ghi chú). Quét QR vào/ra ở tab **Khách thăm**; xem danh sách khách đang trong tòa. |

Đã gỡ cùng hệ thống cũ:

- `POST /resident/visitors`, `DELETE /resident/visitors/{id}` — cư dân đăng ký/hủy khách kiểu cũ (theo ngày).
- `GET /resident/admin/visitors`, `PATCH /resident/admin/visitors/{id}` — hàng đợi duyệt khách kiểu cũ.
- `GET /resident/internal/visitors/verify` và nhánh `VISITOR` của `POST /access/security/access-events/verify`: gõ tay mã khách giờ trả `400` "khach tham dung quet ma tai tab Khach tham".
- Migration `V28__xoa_khach_tham_cu.sql` xóa các dòng khách thăm cũ trong `resident_visitor`, không chuyển đổi sang bảng mới.

Giữ nguyên cho shipper: `GET /resident/visitors` (nay chỉ trả phiếu giao hàng), `PATCH /resident/visitors/{id}/decision`, `/resident/internal/security/deliveries*`, `/resident/internal/shippers/verify`. Tra cứu `GET /security/visitors?kind=...` vẫn còn nhưng chỉ trả shipper (`kind=VISITOR` luôn rỗng). *(Toàn bộ phần shipper này đã gỡ ở lát 3 đơn hàng — xem mục 13.)*

---

## 13. Đơn hàng (cập nhật 2026-10-06)

Mục này ghi lại thay đổi theo spec [`2026-10-04-don-hang-ship-design.md`](superpowers/specs/2026-10-04-don-hang-ship-design.md) (lát 3 — gỡ luồng giao hàng cũ). Shipper **luôn để hàng ở chốt bảo vệ**; đơn nằm ở bảng `residence.parcel`, API `/api/v1/residence/parcels/**` (`ParcelController`).

| Vai trò | Làm được gì |
|---|---|
| `SECURITY` | Tab **Giao hàng**: tìm cư dân theo SĐT / tên / mã căn → chọn người nhận → nhập số kiện (và ghi chú) → Lưu. Thấy đơn cư dân đang chờ lấy, giao hàng rồi bấm **Đã giao**. |
| `RESIDENT` | Mục **Đơn hàng**: thấy đơn của chính mình, bấm **Xác nhận lấy hàng**; nhận thông báo khi hàng đến và khi đã giao. |
| `MANAGER` / `ADMIN` | Trang **Đơn hàng**: chỉ xem. |

Đã gỡ luồng cũ trên `resident_visitor` (cư dân duyệt shipper lên tận cửa, tra cứu / xác minh shipper bằng mã):

- `GET /resident/visitors`, `PATCH /resident/visitors/{id}/decision` — cư dân xem / duyệt phiếu shipper.
- `/resident/internal/security/deliveries*`, `/resident/internal/shippers/verify`, `/resident/internal/security/visitors` — gọi nội bộ từ access-service.
- `POST|GET /security/deliveries`, `PATCH /security/deliveries/{id}`, `GET /security/visitors` ở access-service.
- Nhánh `SHIPPER` của `POST /access/security/access-events/verify` giờ trả `400` "hang shipper ghi nhan o tab Giao hang".

Bảng `resident_visitor` và các dòng shipper cũ **để nguyên**, không migrate; không còn mã Java nào đọc / ghi bảng này.
---

## 14. Cảnh báo tự động (cập nhật 2026-10-06)

Theo spec [`2026-10-06-canh-bao-tu-dong-design.md`](superpowers/specs/2026-10-06-canh-bao-tu-dong-design.md). Mọi lượt bị **hệ thống** từ chối ở cổng sinh một cảnh báo; lặp lại cùng đối tượng, cùng cổng trong 60 giây được gộp (`so_lan`).

| Nguồn | Loại |
|---|---|
| Quét mặt không nhận ra | `NGUOI_LA` (mức cao) |
| Quét mặt cư dân bị từ chối, quét mã khách bị từ chối, xác minh CCCD tay bị từ chối | `KHONG_DU_QUYEN` |
| Xác minh biển số tay bị từ chối | `XE_CHUA_DANG_KY` |

| Vai trò | Làm được gì |
|---|---|
| `SECURITY` | Tab **Cảnh báo** (`/security/canh-bao`): danh sách cảnh báo mới cập nhật realtime, **Đã xử lý** hoặc **Chuyển thành sự cố**; huy hiệu menu; toast. |
| `MANAGER` / `ADMIN` | Nhận toast realtime. Chưa có màn xem lịch sử cảnh báo (phần A). |

Realtime: WebSocket `/ws/realtime` qua gateway (`?access_token`), access-service phát tán qua Redis `ws:broadcast`. Cảnh báo cũng ghi outbox lên Kafka `security.alerts` (chưa có consumer ngoài). Giữ 90 ngày.
