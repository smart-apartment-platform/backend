# Chức năng hiện có

**Đề tài:** Nền tảng quản trị thông minh dành cho Ban quản lý chung cư — tích hợp AI Agent và Computer Vision để tự động hóa kiểm soát ra vào

| | |
|---|---|
| **Loại tài liệu** | Báo cáo hiện trạng chức năng |
| **Cập nhật** | 2026-08-25 |
| **Phạm vi** | `backend` @ `d18a0ca` · `frontend` @ `dcbb337` |
| **Cách xác lập** | Đọc mã nguồn + chạy thật toàn hệ thống và gọi từng endpoint |

Tài liệu này trả lời đúng một câu hỏi: **hôm nay chạy được cái gì.** Thiết kế đầy đủ nằm ở [`kien-truc-he-thong.md`](kien-truc-he-thong.md); cách dựng máy nằm ở [`../ONBOARDING.md`](../ONBOARDING.md). Mọi mục ở đây đều đã được gọi thử trên máy local, không có mục nào chỉ dựa vào việc "code có vẻ đúng".

Ký hiệu: **✅ chạy được** · **🟡 có khung, chưa có nghiệp vụ** · **❌ chưa có**

---

## 1. Tóm tắt

| Khối | Trạng thái |
|---|---|
| Hạ tầng Docker (PostgreSQL+pgvector, MongoDB, Redis, Kafka) | ✅ |
| API Gateway — định tuyến, xác thực JWT, phân quyền, rate-limit | ✅ |
| identity-service — đăng ký / đăng nhập / refresh / đăng xuất / hồ sơ | ✅ |
| residence-service — cư dân + căn hộ | ✅ CRUD + sự kiện Kafka qua Outbox |
| residence-service — hộ gia đình / phương tiện · access | 🟡 khung + bảng `outbox`, chưa có endpoint |
| billing-service — hóa đơn, thanh toán | ✅ CRUD hóa đơn + sinh hóa đơn theo kỳ + thanh toán thủ công + MoMo (`pay`/`confirm`/`ipn`) |
| ai-service (Python) | ❌ chưa có trong repo |
| Frontend — `/login`, `/accounts`, `/profile`, `/residents`, `/apartments`, `/households` | ✅ chạy hoàn toàn trên dữ liệu thật |
| Frontend — 3 màn hình nghiệp vụ còn lại | 🟡 giao diện đầy đủ, **dữ liệu vẫn là mock** |
| Đăng nhập trên frontend | ✅ login/logout/gia hạn token thật, chặn route theo vai trò |

**Luồng duy nhất chạy thông từ đầu đến cuối:** đăng nhập trên giao diện → nhận JWT → mọi lời gọi API kèm bearer token qua gateway → gateway kiểm tra quyền → tự gia hạn khi token hết hạn → đăng xuất thu hồi token ngay. Luồng này **đã có giao diện**. Mọi nghiệp vụ khác (cư dân, căn hộ, hóa đơn, camera) vẫn chạy trên dữ liệu mock.

---

## 2. Hạ tầng ✅

`docker compose -f docker-compose.infra.yml up -d` dựng 4 container, tất cả đều có healthcheck và đạt `healthy`:

| Container | Ảnh | Vai trò | Cổng host (mặc định `.env`) |
|---|---|---|---|
| `srp-postgres` | `pgvector/pgvector:pg17` | 5 schema + 5 user riêng | 55432 |
| `srp-mongo` | `mongo:8` | nhật ký, sự kiện AI | 57017 |
| `srp-redis` | `redis:8-alpine` | refresh token, blacklist, rate-limit | 56379 |
| `srp-kafka` | `apache/kafka:4.1.0` | message broker (KRaft, không ZooKeeper) | 29092 |

**Cách ly dữ liệu theo dịch vụ đã có hiệu lực ở tầng database.** [`infra/postgres/init.sql`](../infra/postgres/init.sql) tạo 5 schema `identity` / `residence` / `access` / `billing` / `ai`, mỗi schema một PostgreSQL user riêng. Viết sai sang schema của dịch vụ khác thì hỏng ngay lúc chạy (`ERROR: permission denied for schema billing`) chứ không lọt qua code review.

`srp-kafka-init` chạy một lần lúc khởi động, tạo sẵn 8 topic: `resident.events`, `vehicle.events`, `visitor.events`, `apartment.events`, `ai.recognition`, `access.events`, `security.alerts`, `billing.events`.

> ⚠️ `.env` trong repo đã đổi cổng host sang 55432/57017/56379 để tránh đụng PostgreSQL cài sẵn trên máy. Chạy dịch vụ Java từ IDE/CLI thì **phải** truyền `DB_PORT`, `REDIS_PORT`, `MONGO_URI` — Spring không đọc `.env`. Xem mục "Đụng port" trong [`../README.md`](../README.md).

---

## 3. API Gateway ✅

Cổng 8080. Là **điểm duy nhất** xác thực JWT trong toàn hệ thống; 4 dịch vụ phía sau không tự xác thực mà tin vào header gateway chuyển xuống.

### 3.1 Định tuyến

| Đường dẫn công khai | Đích | Ghi chú |
|---|---|---|
| `/api/v1/identity/**` | identity-service:8081 | `StripPrefix=3` |
| `/api/v1/residence/**` | residence-service:8082 | `StripPrefix=3` |
| `/api/v1/access/**` | access-service:8083 | `StripPrefix=3` |
| `/api/v1/billing/**` | billing-service:8084 | `StripPrefix=3` |
| `/api/v1/ai/**` | ai-service:8000 | `StripPrefix=3` — đích **chưa tồn tại** |
| `/ws/**` | access-service:8083 | không StripPrefix, WebSocket |

Phiên bản API (`v1`) nằm ở đường dẫn công khai; dịch vụ phía sau không biết đến nó.

### 3.2 Xác thực JWT ✅

- Thuật toán **RS256**. Gateway lấy khóa công khai qua **JWKS** (`/.well-known/jwks.json` của identity-service), nạp lười khi có request đầu tiên → gateway khởi động được cả khi identity-service chưa lên.
- Chỉ chấp nhận token do `srp-identity` phát hành (`issuer-uri`).
- Token mang claim `roles: ["ADMIN"]`. Spring Security mặc định chỉ đọc `scope`/`scp`, nên có bộ chuyển đổi riêng gắn tiền tố `ROLE_` để `hasRole("ADMIN")` khớp được.
- Stateless: không lưu `SecurityContext` vào session, mỗi request tự chứng minh bằng token.

### 3.3 Ma trận phân quyền ✅

Thứ tự luật quan trọng — luật hẹp phải đứng trước luật rộng.

| Đường dẫn | Quyền yêu cầu |
|---|---|
| `/api/v1/identity/auth/{register,login,refresh}` | công khai |
| `/api/v1/identity/.well-known/**` | công khai |
| `/api/v1/identity/swagger-ui.html`, `/swagger-ui/**`, `/v3/api-docs/**` | công khai *(chỉ dev, xem §7)* |
| `/actuator/health`, `/api/v1/*/actuator/health` | công khai |
| `/actuator/**`, `/api/v1/*/actuator/**` *(ngoài `/health`)* | `ADMIN` |
| `/api/v1/identity/auth/me`, `/auth/logout` | đã đăng nhập (mọi vai trò) |
| `/api/v1/identity/**` *(còn lại)* | `ADMIN` |
| `/api/v1/billing/**` | `ADMIN`, `MANAGER`, `RESIDENT` |
| `/api/v1/access/**`, `/ws/**` | `ADMIN`, `MANAGER`, `SECURITY` |
| `GET /api/v1/residence/**` | `ADMIN`, `MANAGER`, `RESIDENT` |
| `/api/v1/residence/**` *(POST, PUT, DELETE)* | `ADMIN`, `MANAGER` |
| `/api/v1/ai/**` | đã đăng nhập |

Ba ràng buộc nghiệp vụ đã được ép ở tầng này:

- **Bảo vệ không xem được dữ liệu tài chính.** `SECURITY` không nằm trong danh sách của `/api/v1/billing/**` → 403, kể cả khi hỏi thông qua AI Agent (agent dùng token của chính người hỏi).
- **Cư dân không truy cập nghiệp vụ kiểm soát ra vào.** `RESIDENT` không có trong `/api/v1/access/**`.
- **Cư dân chỉ ĐỌC được dữ liệu cư trú.** Tạo/sửa/xóa bản ghi cư dân, căn hộ, hộ gia đình, phương tiện là việc của ban quản lý.

`residence/**` tách theo **phương thức HTTP** chứ không theo đường dẫn, vì cả ba vai trò dùng chung một tập tài nguyên — khác nhau ở phạm vi bản ghi. `SECURITY` bị loại khỏi cả hai dòng: nghiệp vụ cổng đọc dữ liệu cư dân/xe từ **bản sao cục bộ** của access-service (đồng bộ qua Kafka, [mục 5.2](kien-truc-he-thong.md)), không gọi thẳng residence.

Ma trận đã kiểm chứng bằng 4 tài khoản thật × 4 phương thức × 4 tài nguyên:

| | `ADMIN` | `MANAGER` | `SECURITY` | `RESIDENT` |
|---|---|---|---|---|
| `GET` residents | qua | qua | **403** | **403** |
| `GET` apartments | qua | qua | **403** | qua |
| `POST` · `PATCH` · `DELETE` residents / apartments | qua | qua | **403** | **403** |

> Đo lại ngày 2026-09-03 (xem [`chuc-nang-theo-vai-tro.md`](chuc-nang-theo-vai-tro.md)): `RESIDENT` **bị chặn** ở `GET residents` — `ResidentService` chỉ cho `ADMIN`/`MANAGER` xem danh bạ vì bảng cư dân chứa CCCD, số điện thoại, ngày sinh. Nhưng `GET apartments` thì `RESIDENT` vẫn qua và đọc được **toàn bộ** danh mục căn hộ kèm tên người đang ở từng căn. `vehicles` chưa có backend nên không tính; `households` thì đã có endpoint, với luật còn khắt khe hơn cả apartments — `HouseholdService.list` chặn ở tầng dịch vụ bất kỳ ai không phải `ADMIN`/`MANAGER`, vì bản ghi hộ gia đình mang ngày sinh, số điện thoại và nghề nghiệp của từng thành viên.

**Chưa có: lọc theo phạm vi bản ghi.** Gateway chỉ chặn theo đường dẫn và phương thức, không biết bản ghi thuộc về ai. Việc "cư dân chỉ thấy dữ liệu của chính mình" phải làm bên trong từng dịch vụ — danh bạ cư dân đã chặn cứng cả vai trò, nhưng danh mục căn hộ thì chưa lọc theo căn hộ của người đăng nhập.

> **TODO khi làm residence-service:** cư dân cần GHI ở hai chỗ — tự đăng ký phương tiện của mình và đăng ký khách đến thăm. Lúc đó tách riêng `/residence/vehicles` và `/residence/visitors` cho `RESIDENT` ghi được.

### 3.4 Chống giả mạo header ✅

`JwtClaimsRelayFilter` **luôn xóa** `X-User-Id` / `X-Roles` do client gửi lên, kể cả trên request không có token, rồi mới ghi lại từ JWT đã verify. Không có bước này thì bất kỳ ai cũng tự xưng ADMIN chỉ bằng cách thêm header khi gọi qua gateway — vì dịch vụ phía sau tin tuyệt đối hai header này.

### 3.5 Thu hồi token khi đăng xuất ✅

JWT vốn không thu hồi được. Hệ thống xử lý bằng blacklist:

1. Đăng xuất → identity-service ghi `jwt:blacklist:<jti>` vào Redis với TTL bằng đúng hạn còn lại của token.
2. Mỗi request qua gateway → `JwtClaimsRelayFilter` kiểm tra `jti` trong Redis, trúng thì trả **401** kèm `"token da bi thu hoi, dang nhap lai"`.

Client phân biệt được "token bị thu hồi" với "token hết hạn" nhờ nội dung `detail` khác nhau.

### 3.6 Rate-limit ✅

Token bucket của Spring Cloud Gateway chạy bằng script Lua trên Redis (nguyên tử), áp cho **mọi** route qua `default-filters`:

- Đã đăng nhập → đếm theo `user:<sub>`, đổi IP cũng không lách được.
- Chưa đăng nhập → đếm theo `ip:<địa chỉ>`, giới hạn tốc độ gọi `/auth/login`. Sai mật khẩu trả `401`, không khóa tài khoản; vượt hạn mức trả `429` tạm thời và tự hồi theo thời gian.
- Mặc định 10 req/s, burst 20 (`RATE_LIMIT_RPS`, `RATE_LIMIT_BURST`). Vượt hạn mức → **429**.
- IP lấy từ phần tử cuối của `X-Forwarded-For` do nginx nối vào, nên mỗi khách một bình riêng và không giả được bằng header tự gửi.
- **Trần tổng mỗi dịch vụ**: 100 req/s cộng mọi người dùng (`SERVICE_RATE_LIMIT_RPS`). Vượt trần → **503** + `Retry-After: 1`, request không tới dịch vụ — một dịch vụ quá tải không kéo sập các dịch vụ khác.

### 3.7 Chịu lỗi: timeout + ngắt mạch ✅

Mặc định Spring Cloud Gateway chờ dịch vụ phía sau **vô hạn** — một dịch vụ treo sẽ giữ luồng của gateway mãi mãi và kéo sập cả cổng vào. Đã đặt:

- `connect-timeout` 2 giây, `response-timeout` 10 giây
- **Circuit breaker** (resilience4j) áp cho mọi route: ngắt mạch khi 50% trong 10 lần gọi gần nhất thất bại, mở hé lại sau 10 giây. Lời gọi chậm quá 5 giây cũng tính là thất bại.
- Ngắt mạch → `/fallback` trả **503** theo RFC 7807, không phải treo hay 500.

Đã kiểm chứng với billing-service đang tắt: trả 503 kèm `"dich vu tam thoi khong phan hoi"` thay vì chờ.

### 3.8 Mã định danh request ✅

`RequestIdFilter` gắn `X-Request-Id` cho mọi request, chuyển xuống dịch vụ phía sau và trả về trong header phản hồi. Tôn trọng mã có sẵn từ nginx/client để chuỗi không đứt; không có thì tự sinh UUID.

Các dịch vụ đưa mã này vào MDC (`RequestIdLogFilter`) nên mọi dòng log đều mang nó — không có thứ này thì một sự cố đi qua gateway rồi hai ba dịch vụ gần như không thể ghép log lại.

### 3.9 Định dạng lỗi thống nhất ✅

Toàn bộ lỗi trả về theo **RFC 7807** (`application/problem+json`), gồm cả 401/403 do Spring Security tự sinh (mặc định trả body rỗng) và 429 của rate-limiter. Client chỉ phải xử lý một định dạng lỗi:

```json
{
  "type": "https://smart-apartment-platform/errors/unauthorized",
  "title": "Unauthorized",
  "status": 401,
  "detail": "thieu hoac sai access token"
}
```

### 3.10 WebSocket ✅ (tầng bảo mật)

API `WebSocket` của trình duyệt không đặt được header `Authorization`. Gateway vì thế chấp nhận token qua query `?access_token=...` **chỉ trên `/ws/**`**; mọi đường dẫn khác vẫn bắt buộc dùng header.

> ⚠️ Đánh đổi: token nằm trong URL nên sẽ rơi vào access log của nginx và gateway (RFC 6750 §2.3 khuyến cáo không dùng). Cần che tham số này trong log trước khi triển khai thật.

Đã kiểm chứng phán quyết của tầng bảo mật; **luồng nghiệp vụ realtime chưa có** vì access-service chưa cài đặt endpoint `/ws`.

---

## 4. Quy ước chung của API

**Mọi endpoint liệt kê đều phân trang.** Trả về `{items, page, size, total, pages}` chứ không phải mảng trần — `total` là **tổng số bản ghi** thỏa điều kiện, không phải số bản ghi của trang hiện tại.

| Tham số | Mặc định | Trần |
|---|---|---|
| `page` | 0 | — |
| `size` | 20 | **200** |

Trần 200 là cứng: client gửi `size=100000` cũng chỉ nhận 200. Kiểu `Trang`/`PhanTrang` nằm ở module **`common-web`** — tách khỏi `common-lib` vì `common-lib` kéo theo `spring-kafka`, mà identity-service không dùng Kafka.

> Frontend hiện **kéo hết các trang** rồi tìm kiếm/lọc ở client. Đây là bước đệm; khi số bản ghi lớn phải chuyển lọc xuống backend trước.

**Mọi lỗi theo RFC 7807**, kể cả lỗi do Spring tự sinh (404, 405, UUID sai định dạng, body hỏng). Lỗi ràng buộc dữ liệu trả kèm trường `errors` liệt kê **từng trường** sai.

---

## 5. identity-service ✅

Cổng 8081. Dịch vụ **duy nhất** hiện có nghiệp vụ thật.

### 5.1 Endpoint

| Method | Đường dẫn qua gateway | Quyền | Chức năng |
|---|---|---|---|
| `POST` | `/api/v1/identity/auth/register` | công khai | Đăng ký. Trả `201` + `{id, username, roles}` |
| `POST` | `/api/v1/identity/auth/login` | công khai | Đăng nhập. Trả cặp access + refresh token |
| `POST` | `/api/v1/identity/auth/refresh` | công khai | Đổi refresh token lấy cặp token mới |
| `POST` | `/api/v1/identity/auth/logout` | đã đăng nhập | Xóa refresh token + blacklist `jti`. Trả `204` |
| `GET` | `/api/v1/identity/auth/me` | đã đăng nhập | Hồ sơ người đang đăng nhập |
| `PATCH` | `/api/v1/identity/auth/me` | đã đăng nhập | Tự sửa họ tên, email, đổi mật khẩu của chính mình |
| `GET` | `/api/v1/identity/users` | `ADMIN` | Liệt kê tài khoản |
| `POST` | `/api/v1/identity/users` | `ADMIN` | Tạo tài khoản (chọn được vai trò) |
| `PATCH` | `/api/v1/identity/users/{id}` | `ADMIN` | Sửa họ tên, email, vai trò, khóa/mở, đặt lại mật khẩu |
| `DELETE` | `/api/v1/identity/users/{id}` | `ADMIN` | Xóa tài khoản |
| `GET` | `/api/v1/identity/.well-known/jwks.json` | công khai | Khóa công khai cho gateway và ai-service |

### 5.5 residence-service — cư dân + căn hộ ✅

| Method | Đường dẫn qua gateway | Quyền | Chức năng |
|---|---|---|---|
| `GET` | `/api/v1/residence/residents` | `ADMIN`, `MANAGER` | Liệt kê. Gateway cho `RESIDENT` qua theo đường dẫn, nhưng **dịch vụ chặn thêm**: danh bạ đầy đủ chứa CCCD/điện thoại/email của cả tòa nhà |
| `POST` | `/api/v1/residence/residents` | `ADMIN`, `MANAGER` | Thêm cư dân |
| `PATCH` | `/api/v1/residence/residents/{id}` | `ADMIN`, `MANAGER` | Sửa một phần. **Không đổi được CCCD** — đổi CCCD nghĩa là một người khác |
| `DELETE` | `/api/v1/residence/residents/{id}` | `ADMIN`, `MANAGER` | Xóa |

| `GET` | `/api/v1/residence/apartments` | `ADMIN`, `MANAGER`, `RESIDENT` | Danh mục căn hộ, kèm danh sách người đang cư trú |
| `POST` `PATCH` `DELETE` | `/api/v1/residence/apartments{/id}` | `ADMIN`, `MANAGER` | Thêm / sửa / xóa. **Không đổi được mã căn hộ**; **không xóa được căn đang có người cư trú** |

`status` giữ nguyên tên nhưng nay chỉ còn mang nghĩa Ý ĐỊNH bật/tắt bảo trì (`MAINTENANCE` = bật, `OCCUPIED`/`VACANT` = tắt) — giá trị thật do số cư dân `ACTIVE` của căn quyết định, xem đoạn "Trạng thái căn hộ được suy ra" bên dưới.

Mã căn hộ theo định dạng `A1-101`, trùng với `resident.apartment_code`. Danh sách người ở của một căn được **suy ra** từ bảng cư dân (chỉ tính người `ACTIVE`), không lưu lặp — nhờ vậy xóa một cư dân là thẻ căn hộ cập nhật theo, không còn cảnh hiển thị tên người đã chuyển đi. Liệt kê dùng đúng **hai truy vấn**, không N+1.

Phí hằng tháng lưu **đủ số VND**, không lưu "nghìn đồng"; giao diện tự chia khi hiển thị.

**Trạng thái căn hộ được suy ra**, không nhập tay: chỉ `MAINTENANCE` là quyết định của con người, còn `OCCUPIED`/`VACANT` tính từ số người đang cư trú. Trước đây hai thứ này lệch nhau được — đặt căn `VACANT` rồi thêm cư dân vào là có dữ liệu tự mâu thuẫn.

**Mã căn hộ của cư dân phải có trong danh mục.** Không đặt khóa ngoại ở database (cố ý, để việc nhập liệu không kẹt theo thứ tự) nhưng chặn ở tầng dịch vụ — gõ nhầm một ký tự là cư dân trỏ tới một căn không tồn tại rồi biến mất khỏi mọi thống kê.

Mỗi thay đổi ghi một sự kiện vào bảng `outbox` **trong cùng transaction** với dữ liệu, rồi `OutboxPublisher` đẩy lên topic `resident.events` / `apartment.events`. Bốn loại sự kiện: `registered`, `updated`, `deactivated` (chuyển đi), `reactivated` (quay lại), `deleted` (xóa hẳn). Đã kiểm chứng message thật trên Kafka.

### 5.2 Vòng đời token

| | Access token | Refresh token |
|---|---|---|
| Dạng | JWT, ký RS256 | chuỗi ngẫu nhiên 32 byte (opaque) |
| Hạn | 15 phút | 7 ngày |
| Lưu ở | không lưu (stateless) | Redis, khóa `refresh:<token>` |
| Thu hồi | blacklist `jti` khi đăng xuất | `DEL` một lệnh, tức thì |

**Refresh token xoay vòng:** mỗi lần `/refresh` thì token cũ bị xóa ngay, chỉ dùng được **một lần**. Refresh token cố tình **không** phải JWT — nó chỉ là khóa tra cứu Redis nên thu hồi được tức thì.

Claim trong access token: `sub` (UUID người dùng), `username`, `roles`, `jti`, `iss`, `iat`, `exp`.

Ở máy dev, để trống `JWT_PRIVATE_KEY`/`JWT_PUBLIC_KEY` thì dịch vụ **tự sinh cặp RSA 2048 lúc khởi động** — token mất hiệu lực sau mỗi lần restart. Demo/production bắt buộc nạp từ secret.

### 5.3 Dữ liệu

Schema `identity`, quản lý bằng Flyway (`V1__init.sql`, `V2__auth.sql`):

| Bảng | Nội dung |
|---|---|
| `app_user` | `id` UUID, `username` unique, `password_hash` (BCrypt), `full_name`, `email` unique, `enabled`, `created_at` |
| `role` | 4 bản ghi cố định: `ADMIN`, `MANAGER`, `SECURITY`, `RESIDENT` |
| `user_role` | bảng nối, khóa chính `(user_id, role_code)` |

Mật khẩu băm bằng **BCrypt**. Migration seed sẵn **một** tài khoản `admin` (vai trò `ADMIN`).

### 5.4 Quy tắc nghiệp vụ đã cài

- Trùng `username` hoặc `email` → **409**.
- Người tự đăng ký luôn nhận vai trò `RESIDENT`; **chưa có endpoint đổi vai trò** — hiện phải sửa thẳng bảng `user_role`.
- Đăng nhập sai, hoặc tài khoản `enabled = false` → **401** với cùng một thông báo (không tiết lộ tài khoản có tồn tại hay không).
- Đăng xuất **idempotent**: token đã hết hạn hoặc sai chữ ký vẫn trả `204`.
- `/auth/me` không tự verify JWT mà đọc `X-User-Id` / `X-Roles` do gateway chuyển xuống — đúng nguyên tắc xác thực một lần tại biên.

---

## 6. access 🟡 · billing ✅ · residence một phần ✅

`access-service` hiện chỉ có **một** file Java (lớp `Application`) và **một** migration tạo bảng `outbox`. **Chưa có entity, repository, controller hay endpoint nghiệp vụ nào.** Gọi vào chỉ nhận `404` từ Spring.

Cái đã sẵn sàng để dùng khi bắt đầu viết nghiệp vụ:

- Kết nối PostgreSQL với user riêng của từng schema, Flyway đã chạy.
- Bảng `outbox` (`id`, `topic`, `aggregate_id`, `event_type`, `schema_version`, `payload` JSONB, `created_at`, `published_at`) + index riêng cho bản ghi chưa gửi.
- `common-lib` với **Outbox Pattern**: `OutboxRecorder` ghi sự kiện vào cùng transaction với dữ liệu nghiệp vụ, `OutboxPublisher` quét mỗi giây và đẩy lên Kafka. Nhờ vậy không mất sự kiện khi service chết giữa chừng.
- Danh mục 8 topic trong `Topics.java`, đã tạo sẵn trên Kafka.
- Route + luật phân quyền ở gateway đã sẵn — endpoint mới **mặc định đóng**, không hở.

`access-service` có tắt sẵn health indicator của mail (stack chưa có container SMTP, nếu bật thì `/actuator/health` luôn 503 và làm hỏng healthcheck Docker).

**`billing-service` đã ra khỏi nhóm "chỉ có khung".** Nay có entity/repository/controller đầy đủ: CRUD hóa đơn (`InvoiceController`), sinh hóa đơn theo kỳ (`POST /invoices/generate`), thanh toán thủ công (`PaymentController`), và cổng MoMo sandbox thật qua `MoMoGateway` (`POST /invoices/{id}/pay/momo` trả `payUrl`, `POST /payments/momo/ipn` nhận callback, `settle` chốt hóa đơn khi đủ tiền). Đã gọi thật qua gateway và nhận `payUrl` MoMo sandbox hợp lệ (`https://test-payment.momo.vn/...`). Chi tiết theo vai trò xem [`chuc-nang-theo-vai-tro.md`](chuc-nang-theo-vai-tro.md).

---

## 7. Frontend — 6 màn hình ✅ thật, 3 màn hình 🟡 mock

React 19 + Vite 8 + TypeScript + react-router 7 + lucide-react. Repo riêng: `smart-apartment-platform/frontend`.

> **Đã nối một phần.** Xác thực, quản lý tài khoản và hồ sơ cá nhân gọi backend thật — **không còn tài khoản mock nào trong hệ thống**. `billing-service` nay cũng có endpoint thật (xem mục 6) — `/billing` ra khỏi danh sách dùng mock. Năm màn hình nghiệp vụ còn lại (cư dân, căn hộ, hộ gia đình, phương tiện, camera) vẫn lấy dữ liệu từ [`src/mocks/api.ts`](../frontend/src/mocks/api.ts) — mảng trong bộ nhớ kèm `setTimeout` giả độ trễ mạng — vì residence/access chưa có endpoint nào cho hộ gia đình/phương tiện. F5 là mất sạch thay đổi trên các màn hình đó.

### 7.1 Khung ứng dụng

- Sidebar 7 mục, đánh dấu mục đang mở theo route.
- Chuyển **giao diện sáng / tối**, ghi nhớ bằng `localStorage`. ✅
- Menu thu gọn trên màn hình hẹp. ✅
- Dropdown hồ sơ người dùng ở góc phải, có nút **Đăng xuất** hoạt động thật. ✅
- **Màn hình đăng nhập** `/login`, giữ phiên qua F5, tự gia hạn token khi hết hạn. ✅
- **Ẩn menu theo vai trò** và chặn route bằng `RequireAuth` / `RequireRole`. ✅

> Lớp chặn ở frontend chỉ để giao diện gọn, **không phải lớp bảo mật**. Ai sửa được `localStorage` thì mở được trang, nhưng mọi lời gọi API của họ vẫn nhận 403 từ gateway.

### 7.2 Các màn hình và vai trò

> ⚠️ **Frontend hiện KHÔNG phân quyền.** Không có màn hình đăng nhập, không lưu token, không đọc vai trò. Mọi màn hình đều mở cho bất kỳ ai gõ đúng URL. Cột "Vai trò dự kiến" dưới đây là **thiết kế** — lấy từ [mục 9.2](kien-truc-he-thong.md#92-phân-quyền-theo-vai-trò) và luật đang chạy ở gateway — chứ **chưa** được cài đặt ở frontend.

| Route | Màn hình | Vai trò dự kiến | Đường dẫn API tương ứng | Luật gateway hiện có |
|---|---|---|---|---|
| `/accounts` | Quản lý tài khoản ✅ **dữ liệu thật** | `ADMIN` | `/api/v1/identity/users` | ✅ `hasRole(ADMIN)` |
| `/residents` | Quản lý cư dân ✅ **dữ liệu thật** | `ADMIN`, `MANAGER` | `/api/v1/residence/residents` | ✅ gateway chặn theo đường dẫn, dịch vụ chặn thêm theo vai trò |
| `/apartments` | Quản lý căn hộ ✅ **dữ liệu thật** | `ADMIN`, `MANAGER` | `/api/v1/residence/apartments` | ✅ gateway chặn theo đường dẫn và phương thức |
| `/households` | Quản lý hộ gia đình | `ADMIN`, `MANAGER` | `/api/v1/residence/**` | ✅ ghi: `ADMIN`+`MANAGER` · đọc: thêm `RESIDENT` · `SECURITY` bị chặn |
| `/vehicles` | Quản lý phương tiện | `ADMIN`, `MANAGER` | `/api/v1/residence/**` | ✅ ghi: `ADMIN`+`MANAGER` · đọc: thêm `RESIDENT` · `SECURITY` bị chặn |
| `/billing` | Phí & Hóa đơn | `ADMIN`, `MANAGER`, `RESIDENT`¹ | `/api/v1/billing/**` | ✅ đúng 3 vai trò, `SECURITY` bị chặn |
| `/cameras` | Camera an ninh | `ADMIN`, `MANAGER`, `SECURITY` | `/api/v1/access/**` | ✅ đúng 3 vai trò, `RESIDENT` bị chặn |
| `/profile` | Hồ sơ cá nhân ✅ **dữ liệu thật** | mọi vai trò | `/api/v1/identity/auth/me` | ✅ "đã đăng nhập" |

¹ `RESIDENT` chỉ được thấy hóa đơn của căn hộ mình — ràng buộc này thuộc tầng bản ghi, **chưa cài ở đâu cả**.

**Chưa có màn hình cho:** kiểm soát ra vào tại cổng, cảnh báo an ninh thời gian thực, dashboard vận hành, khách thăm, AI Agent hỏi đáp.

### 7.3 Chi tiết từng màn hình

#### `/accounts` — Quản lý tài khoản · `ADMIN` · ✅ **dữ liệu thật**

Màn hình nghiệp vụ **duy nhất** chạy hoàn toàn trên PostgreSQL. Tạo tài khoản xong F5 vẫn còn.

- **Xem chi tiết** — ID, tên đăng nhập, họ tên, email, vai trò, ngày tạo, trạng thái.
- **Thêm** — tên đăng nhập, mật khẩu (≥8), họ tên, email, vai trò.
- **Sửa** — họ tên, email, vai trò, trạng thái. Tên đăng nhập **không sửa được**: mọi dịch vụ khác tham chiếu tài khoản qua id.
- **Xóa** · **Khóa / Mở khóa** ngay trên dòng.
- **Chọn nhiều dòng** · **Tìm kiếm** theo tên đăng nhập, họ tên **và** email · **Lọc** theo vai trò.
- **3 thẻ thống kê** đếm từ dữ liệu thật.
- **Xuất dữ liệu** — CSV của đúng những dòng đang hiển thị sau khi lọc (có BOM để Excel đọc đúng tiếng Việt).

**Hai chốt chặn an toàn ở backend**, giao diện hiện đúng lý do khi bị từ chối:
- Không ai tự khóa hoặc tự xóa tài khoản của chính mình.
- Không được khóa, xóa hay hạ vai trò của **quản trị viên cuối cùng còn hoạt động** — nếu không, một thao tác nhầm là phải sửa thẳng database mới vào lại được.

Nút khóa đổi giao diện trước cho mượt nhưng **hoàn tác** nếu máy chủ từ chối, để màn hình không hiển thị một trạng thái không tồn tại trong database.

> Chưa có phân trang phía máy chủ: `GET /users` trả về toàn bộ danh sách. Khi số tài khoản lớn thì phải làm ở backend trước.

#### `/residents` — Quản lý cư dân · `ADMIN`, `MANAGER`

- **Thêm / Sửa** — họ tên, tòa nhà, căn hộ, số điện thoại, email, CCCD/CMND, giới tính, ngày vào cư trú, trạng thái cư trú (`Đang cư trú` / `Đã chuyển đi`), link ảnh đại diện.
- **Xóa** — có modal xác nhận.
- **Tìm kiếm** · **Lọc** theo tòa nhà và trạng thái cư trú.

#### `/apartments` — Quản lý căn hộ · `ADMIN`, `MANAGER`

- **Thêm / Sửa** — số căn hộ, tòa, tầng, diện tích, số phòng ngủ, số phòng vệ sinh, công tắc bảo trì, phí hằng tháng, ghi chú.
- **Xóa** — có modal xác nhận.
- **Lọc** theo tòa (A/B/C/D) và trạng thái (`Còn trống` / `Đã có người ở` / `Đang bảo trì`).
- **3 thẻ thống kê** theo trạng thái.

#### `/households` — Quản lý hộ gia đình · `ADMIN`, `MANAGER`

Màn hình duy nhất có dữ liệu lồng nhau.

- **Thêm / Sửa hộ** — căn hộ, ngày chuyển đến, trạng thái (`Đã duyệt` / `Chờ duyệt` / `Đã chuyển đi`). Chủ hộ không gõ tay: đánh dấu bằng radio ở danh sách thành viên bên dưới, backend suy ra tên chủ hộ từ đó.
- **Quản lý thành viên trong hộ** — thêm/xóa từng người với họ tên, đánh dấu chủ hộ (radio), quan hệ với chủ hộ (9 mã: Vợ/Chồng, Con, Bố/Mẹ, Anh/Chị/Em, Ông/Bà, Cháu, Họ hàng, Người thuê, Khác), ngày sinh, điện thoại, nghề nghiệp.
- **Xóa hộ** · **Lọc** theo trạng thái duyệt · **3 thẻ thống kê**.

#### `/vehicles` — Quản lý phương tiện · `ADMIN`, `MANAGER`

- **Thêm / Sửa** — biển số, loại xe (Ô tô / Xe máy / Xe đạp), hãng, màu, tên chủ xe, căn hộ, trạng thái đăng ký, ngày đăng ký.
- **Xóa** · **Lọc** theo loại xe **và** trạng thái (`Đã đăng ký` / `Chờ duyệt` / `Hết hạn`).
- **Thẻ thống kê** theo loại xe và theo trạng thái.

#### `/billing` — Phí & Hóa đơn · `ADMIN`, `MANAGER`, `RESIDENT`

Bố cục hai cột: danh sách hóa đơn bên trái, chi tiết hóa đơn đang chọn bên phải.

- **Tạo / Sửa hóa đơn** — căn hộ, tên cư dân, tháng (`MM/YYYY`), hạn thanh toán, trạng thái, ngày thanh toán, ghi chú, và **4 khoản phí**: quản lý, nước, gửi xe, khác. Tổng tiền tự cộng.
- **Xóa** · **Tìm kiếm** theo căn hộ / tên cư dân / mã hóa đơn · **Lọc** theo trạng thái.
- **3 thẻ thống kê**: Đã thanh toán · Chưa thanh toán · Quá hạn.

#### `/cameras` — Camera an ninh · `ADMIN`, `MANAGER`, `SECURITY`

Quản lý **danh mục thiết bị**, chưa có luồng video hay nhận diện.

- **Thêm / Sửa** — tên camera, vị trí lắp đặt, địa chỉ IP, độ phân giải, hãng sản xuất, trạng thái.
- **Xóa** · **Lọc** theo trạng thái · **3 thẻ thống kê**: Trực tuyến / Mất kết nối / Bảo trì.

#### `/profile` — Hồ sơ cá nhân · mọi vai trò · ✅ **dữ liệu thật**

- **Xem** họ tên, email, tên đăng nhập, vai trò của chính mình. ✅
- **Sửa** họ tên và email → `PATCH /auth/me`. ✅
- **Đổi mật khẩu** ✅ — bắt buộc kèm mật khẩu hiện tại và phải khớp; giao diện kiểm tra thêm hai lần nhập mới có trùng nhau không.

Không sửa được vai trò ở đây: `UpdateMeRequest` cố ý không có trường `roles`/`enabled`, nếu không thì bất kỳ ai cũng tự nâng mình lên `ADMIN` bằng một request.

Ba thứ đã bỏ so với bản đầu vì không có nguồn dữ liệu nào tạo ra chúng:
- **Số điện thoại, căn hộ, ảnh đại diện** — thuộc **bản ghi cư dân** bên residence-service ([mục 6.2](kien-truc-he-thong.md)), không thuộc tài khoản đăng nhập. Trang ghi rõ một dòng thay vì để ô trống.
- **Tab "Hoạt động"** — 3 dòng lịch sử đăng nhập viết cứng.
- **Khối "Xác thực 2 bước (2FA)"** — hệ thống chưa có 2FA.

### 7.4 Điểm chung mọi màn hình danh sách

Bộ khung skeleton lúc đang tải · thông báo toast sau mỗi thao tác · modal xác nhận trước khi xóa · đóng modal bằng `Esc` hoặc bấm ra ngoài · khóa cuộn nền khi modal mở.

### 7.5 Phần trang trí, chưa có chức năng ❌

Chỉ còn trên **sáu màn hình nghiệp vụ đang dùng mock**. `/accounts`, `/profile` và `/login` đã dọn sạch.

- Thanh phân trang ở cuối bảng: hai mũi tên bị `disabled`, số trang cứng là `1`.
- Nút **Xuất dữ liệu**: không gắn xử lý *(riêng `/accounts` đã xuất CSV thật)*.
- Chuông thông báo và bánh răng cài đặt ở header: không gắn xử lý.
- Các mức tăng trưởng `+12%`, `+4%` trên thẻ thống kê: giá trị cứng.

### 7.6 Nối với backend

[`vite.config.ts`](../frontend/vite.config.ts) proxy `/api` và `/ws` sang gateway `localhost:8080`, giống hệt cách nginx làm ở production — frontend luôn gọi đường dẫn tương đối, trình duyệt thấy cùng origin, **gateway không cần mở CORS**.

**Đã nối thật:**

| Việc | Endpoint |
|---|---|
| Đăng nhập | `POST /identity/auth/login` |
| Đọc hồ sơ phiên (khôi phục sau F5) | `GET /identity/auth/me` |
| Gia hạn khi gặp 401 | `POST /identity/auth/refresh` |
| Đăng xuất | `POST /identity/auth/logout` |
| Tự sửa hồ sơ, đổi mật khẩu | `PATCH /identity/auth/me` |
| Liệt kê / tạo / sửa / xóa tài khoản | `/identity/users` |

Refresh token **xoay vòng** nên mọi lần gia hạn dùng chung một promise đang bay ([`api/client.ts`](../frontend/src/api/client.ts), biến `refreshing`). Không gom lại thì nhiều request cùng gặp 401 sẽ cùng gọi `/auth/refresh`, chỉ request đầu thành công và người dùng bị đá ra ngoài oan. Đã kiểm chứng: làm hỏng access token rồi bắn 5 request đồng thời → **đúng 1** lần gọi refresh, 5/5 thành công.

**Chưa nối được** — các hàm còn lại trong `src/mocks/api.ts` chưa có endpoint để thay:

| Màn hình | Thiếu gì |
|---|---|
| `/vehicles` | residence-service chưa có nghiệp vụ này |
| `/cameras` | access-service rỗng |

`/billing` đã ra khỏi bảng này — `billing-service` nay có endpoint thật (CRUD hóa đơn, sinh hóa đơn theo kỳ, thanh toán thủ công và MoMo), xem mục 6.

Hệ thống chưa có chỗ lưu ảnh đại diện, nên header và `/profile` vẽ chữ cái đầu của tên đăng nhập thay cho ảnh.

**Form đăng nhập tắt tự động điền** (`autocomplete="off"`, ô mật khẩu dùng `new-password`, tên trường đặt lạ): máy dev thường đã lưu mật khẩu `localhost` của dự án khác, Chrome điền đè vào ô tên đăng nhập và người dùng phải xóa đi mới gõ được. Đánh đổi: trình quản lý mật khẩu cũng không tự điền nữa.

## 8. Rủi ro đã biết

| Mức | Vấn đề | Vị trí |
|---|---|---|
| Cao | Trang tài liệu API mở công khai. Có `TODO` yêu cầu gỡ hoặc chặn bằng RBAC trước khi triển khai | `SecurityConfig.java` |
| Cao | Dịch vụ phía sau tin tuyệt đối header của gateway. Chỉ an toàn khi container dịch vụ **không** publish port ra ngoài | `identity/SecurityConfig.java` |
| Trung bình | Token WebSocket nằm trong URL nên rơi vào access log | `gateway/config/SecurityConfig.java` |
| Trung bình | Swagger UI **chưa dùng được trọn vẹn qua gateway**: `swagger-ui.html` trả `302` tới `/swagger-ui/index.html`, đường dẫn này mất tiền tố `/api/v1/identity` nên vào gateway lại `401`. Truy cập thẳng `:8081/swagger-ui.html` thì bình thường | springdoc chưa biết prefix công khai |
| Trung bình | Chưa có TLS. Nginx mới chạy HTTP thuần trên cổng 80 | `infra/nginx/nginx.conf` |
| Thấp | Mật khẩu `admin` và toàn bộ credential dev nằm trong `.env.example`, `docker-compose*.yml` | dev-only, đã ghi rõ |

**Kiểm thử tự động: 80 test.** Backend:

| Bộ test | Số | Phủ gì |
|---|---|---|
| `UserServiceTest` | 12 | băm mật khẩu, trùng username, vai trò lạ, chống tự khóa/tự xóa, chống hết sạch quản trị viên |
| `AuthServiceUpdateMeTest` | 7 | tự sửa hồ sơ, đổi mật khẩu bắt buộc xác nhận mật khẩu cũ, không tự nâng vai trò |
| `UserControllerTest` | 7 | ràng buộc dữ liệu vào, mã trạng thái, định dạng lỗi RFC 7807 |
| `ResidentServiceTest` | 14 | ràng buộc dữ liệu, quyền xem danh bạ, và **từng loại sự kiện outbox** |
| `ApartmentServiceTest` | 11 | suy ra người ở, không N+1, chặn xóa căn có người cư trú |
| `ApiGatewayApplicationTests` | 1 | nạp context |

**Phủ không đều — hai lỗ hổng cần biết:**

Hai lỗ hổng ghi ở bản trước **đã lấp**: residence-service giờ có test tầng controller (`ApiExceptionHandler` của nó trước đây chưa từng chạy trong test), và gateway có test cho 401/403/503.

**Chính hai bộ test mới này bắt được hai lỗi thật:**
- Token **thiếu** trả RFC 7807, nhưng token **sai** trả `401` với **body rỗng** — cùng một mã, hai dạng phản hồi. Nguyên nhân: `exceptionHandling` chỉ bắt trường hợp thiếu token, token sai rơi vào entry point mặc định của Spring Security.
- `RequestIdFilter` là `GlobalFilter` nên **chỉ chạy cho request được định tuyến** — `/actuator/**` và `/fallback` của chính gateway không hề có mã request, mà đó lại đúng là chỗ cần lần vết khi có sự cố. Đã đổi thành `WebFilter`.

**Vẫn còn thiếu:** test cho vòng đời token và cho việc outbox thực sự đẩy được lên Kafka.

**Vẫn chưa có test nào** cho các luật phân quyền ở gateway, vòng đời token, hay việc outbox thực sự đẩy được lên Kafka. Frontend không có test tự động — mọi kiểm chứng ở frontend đều làm thủ công bằng trình duyệt.

`npm run build` của frontend **đã xanh** (trước đây hỏng với 20 lỗi `TS6133`). Nhưng repo frontend **vẫn chưa có CI nào** chặn nếu nó hỏng lại.

---

## 9. Chưa có

| Hạng mục | Ghi chú |
|---|---|
| Nghiệp vụ cư dân / căn hộ / phương tiện / khách | residence-service còn trống |
| Nghiệp vụ kiểm soát ra vào, cảnh báo realtime | access-service còn trống |
| `ai-service` (Python) — nhận diện khuôn mặt, biển số, AI Agent | chưa có trong repo |
| Lọc dữ liệu theo phạm vi bản ghi | gateway không làm được, phải làm trong từng dịch vụ |
| Tìm kiếm / lọc phía máy chủ | phân trang đã có, nhưng frontend vẫn kéo hết các trang rồi lọc ở client |
| Nhật ký phiên đăng nhập | chưa có bảng nào ghi lại, nên không hiện được "hoạt động gần đây" |
| Frontend gọi API thật cho **dữ liệu nghiệp vụ** | xác thực, tài khoản, hồ sơ và hóa đơn (billing) đã nối xong; 5 màn hình còn lại chờ backend có endpoint |
| TLS, triển khai AWS | mục 10.3 của tài liệu kiến trúc |

---

## 10. Tự kiểm chứng nhanh

Dựng hạ tầng và 3 dịch vụ theo [`../ONBOARDING.md`](../ONBOARDING.md), rồi:

```bash
# 1. Health công khai — chỉ trả status, không lộ chi tiết hạ tầng
curl -s localhost:8080/api/v1/identity/actuator/health         # {"status":"UP"}

# 2. Actuator khác đòi ADMIN
curl -s -o /dev/null -w '%{http_code}\n' localhost:8080/actuator/env        # 401

# 3. Đăng ký → đăng nhập
curl -s -X POST localhost:8080/api/v1/identity/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"username":"thu01","password":"MatKhau12345","fullName":"Thu Nghiem","email":"thu01@srp.local"}'

LOGIN=$(curl -s -X POST localhost:8080/api/v1/identity/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"thu01","password":"MatKhau12345"}')
AT=$(echo "$LOGIN" | jq -r .accessToken)
RT=$(echo "$LOGIN" | jq -r .refreshToken)

# 4. Hồ sơ của chính mình
curl -s -H "Authorization: Bearer $AT" localhost:8080/api/v1/identity/auth/me
#    -> {"userId":"...","username":"thu01","roles":["RESIDENT"]}

# 5. RESIDENT không được đụng nghiệp vụ kiểm soát ra vào
curl -s -o /dev/null -w '%{http_code}\n' \
  -H "Authorization: Bearer $AT" localhost:8080/api/v1/access/su-kien        # 403

# 6. Chống giả mạo header — token thật là RESIDENT, header tự khai là ADMIN.
#    Gateway xóa header của client rồi ghi lại từ JWT, nên vẫn ra RESIDENT.
curl -s -H "Authorization: Bearer $AT" \
  -H 'X-User-Id: 00000000-0000-0000-0000-000000000001' -H 'X-Roles: ADMIN' \
  localhost:8080/api/v1/identity/auth/me
#    -> vẫn {"username":"thu01","roles":["RESIDENT"]}

# 7. Refresh token chỉ dùng được một lần
curl -s -X POST localhost:8080/api/v1/identity/auth/refresh \
  -H 'Content-Type: application/json' -d "{\"refreshToken\":\"$RT\"}"        # cặp token mới
curl -s -X POST localhost:8080/api/v1/identity/auth/refresh \
  -H 'Content-Type: application/json' -d "{\"refreshToken\":\"$RT\"}"        # 401, đã bị xoay vòng

# 8. Đăng xuất thu hồi access token ngay lập tức
curl -s -X POST localhost:8080/api/v1/identity/auth/logout \
  -H 'Content-Type: application/json' -H "Authorization: Bearer $AT" \
  -d "{\"refreshToken\":\"$RT\"}"                                            # 204
curl -s -H "Authorization: Bearer $AT" localhost:8080/api/v1/identity/auth/me
#    -> 401 "token da bi thu hoi, dang nhap lai"

# 9. Rate-limit: 40 request liên tiếp không token
for i in $(seq 1 40); do
  curl -s -o /dev/null -w '%{http_code} ' localhost:8080/api/v1/identity/actuator/health
done
#    -> khoảng 17 lần 200 rồi chuyển sang 429
```
