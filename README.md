# Smart Residence Platform

Nền tảng quản trị chung cư thông minh: quản lý cư dân, căn hộ, hộ gia đình, phương tiện, khách thăm, tiện ích, hóa đơn và thanh toán; kiểm soát ra vào tại cổng bằng nhận diện khuôn mặt và quét QR; tuần tra bảo vệ; cảnh báo an ninh thời gian thực; trợ lý AI trả lời và thao tác thay người dùng bằng ngôn ngữ tự nhiên.

| Tài liệu | Nội dung |
|---|---|
| [`docs/kien-truc-he-thong.md`](docs/kien-truc-he-thong.md) | Thiết kế kiến trúc (nguồn chân lý; thay đổi kiến trúc phải qua ADR trong `docs/adr/`) |
| [`docs/chuc-nang-hien-co.md`](docs/chuc-nang-hien-co.md) | Từng chức năng đã chạy được, kèm lệnh tự kiểm chứng |
| [`docs/chuc-nang-theo-vai-tro.md`](docs/chuc-nang-theo-vai-tro.md) | Chức năng theo 4 vai trò |
| [`docs/postman/`](docs/postman/) | Postman collection 208 request (có ca lỗi 4xx) |
| [`ONBOARDING.md`](ONBOARDING.md) | Dành cho người phát triển mới |

---

## Chạy nhanh (dành cho người chấm)

Cách này dựng **toàn bộ hệ thống bằng Docker** — không cần cài Java hay Maven. Cơ sở dữ liệu tự được tạo khi khởi động.

### Yêu cầu

| Thứ | Ghi chú |
|---|---|
| Docker Desktop | Cấp cho Docker **≥ 8 GB RAM** (Settings → Resources). Hệ thống có 16 container (`kafka-init` tạo topic xong thì tự dừng). |
| Git | Có quyền đọc hai repo `smart-apartment-platform/backend` và `smart-apartment-platform/frontend` |
| Node.js ≥ 22 | Chỉ để nạp dữ liệu mẫu (bước 4) |
| Cổng 80 trống | nginx là cổng duy nhất mở ra máy |

### 1. Lấy mã nguồn

Giao diện web nằm ở repo riêng, phải clone vào thư mục `frontend/` **bên trong** repo backend:

```bash
git clone https://github.com/smart-apartment-platform/backend.git smart-apartment-platform
```

```bash
cd smart-apartment-platform && git clone https://github.com/smart-apartment-platform/frontend.git frontend
```

### 2. (Tùy chọn) Khóa cho trợ lý AI

Mọi biến môi trường đều có giá trị mặc định, nên **bỏ qua bước này hệ thống vẫn chạy đủ** — chỉ riêng trợ lý AI trả lời "chưa được cấu hình". Muốn dùng trợ lý AI:

```bash
cp .env.example .env
```

rồi điền `AGENT_LLM_API_KEY` và `AGENT_EMBEDDING_API_KEY` (khóa Google Gemini) trong `.env`.

### 3. Dựng và chạy

```bash
docker compose up -d --build
```

Lần đầu mất khoảng 10–20 phút (build 6 dịch vụ Java, ai-service Python và giao diện React). Kiểm tra trạng thái:

```bash
docker compose ps
```

Hạ tầng và `ai-service` hiện `healthy`; các dịch vụ Java hiện `Up` (residence-service chờ ai-service sẵn sàng mới khởi động). Khoảng 1 phút sau khi tất cả `Up`, http://localhost/api/v1/identity/actuator/health trả `{"status":"UP"}` là dùng được.

> **Báo lỗi `address already in use` / `port is already allocated`?** Máy đã có chương trình khác (vd PostgreSQL cài sẵn) giữ cổng đó. Tạo `.env` (bước 2) và đổi cổng bị trùng, ví dụ:
>
> ```dotenv
> POSTGRES_HOST_PORT=55432
> MONGO_HOST_PORT=57017
> REDIS_HOST_PORT=56379
> ```
>
> rồi chạy lại lệnh trên. Các cổng này chỉ để công cụ trên máy kết nối vào CSDL; hệ thống bên trong Docker không bị ảnh hưởng.

Bước này tự làm hết phần cơ sở dữ liệu:
- `infra/postgres/init.sql` tạo 6 schema và 6 user PostgreSQL riêng cho từng dịch vụ;
- Flyway của từng dịch vụ tạo bảng (`backend/<dịch vụ>/src/main/resources/db/migration/`);
- tài khoản quản trị `admin` / `admin123` được tạo sẵn;
- Kafka topic được tạo bởi container `kafka-init`.

### 4. Nạp dữ liệu mẫu

Tạo tòa nhà, căn hộ, tài khoản theo vai trò, cư dân, hóa đơn, lịch tuần tra… bằng cách gọi API thật qua gateway (chạy lại nhiều lần không bị trùng):

```bash
SEED_GATEWAY=http://localhost node tools/seed/index.mjs
```

### 5. Dùng thử

| Địa chỉ | Là gì |
|---|---|
| http://localhost | Giao diện web |
| http://localhost/api/v1/docs | **Swagger UI** — tài liệu API của cả 5 dịch vụ (chọn dịch vụ ở góc trên bên phải) |
| http://localhost/api/v1/identity/actuator/health | Kiểm tra nhanh backend còn sống |

Tài khoản sau khi nạp dữ liệu mẫu:

| Vai trò | Tài khoản | Mật khẩu |
|---|---|---|
| Quản trị hệ thống (ADMIN) | `admin` | `admin123` |
| Ban quản lý (MANAGER) | `huong.tran` | `Seed@2026` |
| Bảo vệ (SECURITY) | `hung.le` | `Seed@2026` |
| Cư dân (RESIDENT), căn A1-101 | `hai.nguyen` | `Seed@2026` |

Các mật khẩu trên chỉ dùng cho môi trường phát triển.

> Bảo vệ chỉ được **ghi** (mở cửa, ghi nhận bưu kiện, chấm tuần tra…) khi đang trong ca trực. Muốn thử ngoài giờ, đặt `PATROL_ENFORCE_SHIFT=false` trong `.env` rồi chạy lại bước 3.

Gọi API trong Swagger UI: đăng nhập qua `POST /auth/login` của **Identity Service**, chép `accessToken`, bấm **Authorize** và dán token.

### Dừng và dọn dẹp

```bash
docker compose down
```

Xóa luôn dữ liệu (về trạng thái ban đầu):

```bash
docker compose down -v
```

---

## Thành phần

| Dịch vụ | Công nghệ | Vai trò |
|---|---|---|
| `api-gateway` | Spring Cloud Gateway | Cổng vào duy nhất: xác thực JWT, phân quyền theo đường dẫn, rate limit, audit log, Swagger UI gộp |
| `identity-service` | Spring Boot | Tài khoản, đăng nhập, JWT RS256, quyền chi tiết |
| `residence-service` | Spring Boot | Cư dân, căn hộ, hộ gia đình, hợp đồng thuê, phương tiện, khách, tiện ích, yêu cầu dịch vụ, bưu kiện, khẩn cấp |
| `access-service` | Spring Boot | Ra vào tại cổng, quét mặt, cửa tự động (MQTT), camera, cảnh báo, sự cố, tuần tra |
| `billing-service` | Spring Boot | Hóa đơn, loại phí, thanh toán (MoMo, chuyển khoản), báo cáo doanh thu |
| `agent-service` | Spring Boot + Spring AI | Trợ lý AI: trả lời, tra cứu, soạn thao tác cho người dùng xác nhận; kho tri thức (pgvector) |
| `ai-service` | Python (FastAPI) | Nhận diện khuôn mặt, chống ảnh giả, OCR CCCD |
| `frontend` *(repo riêng)* | React + Vite | Giao diện web |

| Hạ tầng | Phiên bản | Vai trò |
|---|---|---|
| PostgreSQL + pgvector | 17 | Dữ liệu nghiệp vụ, mỗi dịch vụ một schema; embedding |
| MongoDB | 8 | Audit log, hội thoại trợ lý AI |
| Redis | 8 | Rate limit, blacklist token, pub/sub WebSocket |
| Kafka (KRaft) | 4.1 | Sự kiện giữa các dịch vụ (Transactional Outbox) |
| Mosquitto | 2.0 | MQTT tới bộ điều khiển cửa ESP32 |
| go2rtc | 1.9 | Chuyển luồng camera RTSP lên web (MediaMTX phát camera giả, bật bằng profile `camera-gia`) |
| Mailpit | 1.20 | Hộp thư giả lập — xem thư tại http://localhost:8025 |

Ngôn ngữ và khung: Java 21, Spring Boot 3.5, Spring Cloud 2025.0, Maven (qua `./mvnw`), Flyway.

---

## Cấu trúc thư mục

```
smart-apartment-platform/
├── backend/                      # Maven multi-module
│   ├── common-lib/               # sự kiện dùng chung + Transactional Outbox
│   ├── common-web/               # tiện ích web dùng chung (phân trang)
│   ├── api-gateway/              # cổng 8080
│   ├── identity-service/         # cổng 8081 — schema identity
│   ├── residence-service/        # cổng 8082 — schema residence
│   ├── access-service/           # cổng 8083 — schema access
│   ├── billing-service/          # cổng 8084 — schema billing
│   └── agent-service/            # cổng 8085 — schema agent
├── ai-service/                   # Python, cổng 8000
├── frontend/                     # (clone repo frontend vào đây — đã nằm trong .gitignore)
├── firmware/door-esp32/          # bộ điều khiển cửa ESP32
├── infra/                        # init.sql PostgreSQL, tạo topic Kafka, nginx, mosquitto
├── tools/seed/                   # nạp dữ liệu mẫu qua API
├── docs/                         # kiến trúc, ADR, chức năng, Postman, sơ đồ
├── docker-compose.infra.yml      # chỉ hạ tầng
├── docker-compose.yml            # toàn bộ hệ thống (include hạ tầng)
└── docker-compose.prod.yml       # ghi đè cho máy chủ demo (image dựng sẵn)
```

Mỗi dịch vụ Java chia theo tầng: `controller/` → `service/` → `repository/`, cùng `entity/`, `dto/`, `exception/`, `config/` (và `client/`, `event/`, `tools/` khi có).

---

## Tài liệu API

- **Swagger UI gộp ở gateway**: `/api/v1/docs` — http://localhost/api/v1/docs khi chạy bằng Docker, http://localhost:8080/api/v1/docs khi chạy dịch vụ từ IDE. Chọn dịch vụ ở ô "Select a definition".
- **OpenAPI JSON** của từng dịch vụ: `/api/v1/<dịch vụ>/v3/api-docs` (`identity`, `residence`, `access`, `billing`, `agent`).
- **Postman**: import [`docs/postman/SRP.postman_collection.json`](docs/postman/) cùng một environment trong thư mục đó; hướng dẫn trong [`docs/postman/README.md`](docs/postman/README.md).

Tài liệu API mở công khai để tiện phát triển và chấm bài; cần đóng lại trước khi triển khai thật.

---

## Chạy để phát triển

Hạ tầng trong Docker, dịch vụ Java chạy từ IDE hoặc dòng lệnh — nhẹ RAM và sửa code nhanh hơn. Cần **Java 21** (`java -version`).

```bash
cp .env.example .env              # sửa cổng nếu bị trùng, xem bên dưới
docker compose -f docker-compose.infra.yml up -d
```

```bash
cd backend && ./mvnw -B install -DskipTests    # chạy một lần, và sau mỗi lần sửa common-lib
```

Mỗi dịch vụ một cửa sổ terminal:

```bash
./mvnw -pl identity-service spring-boot:run
```

(lặp lại với `residence-service`, `access-service`, `billing-service`, `agent-service`, `api-gateway`). Đừng thêm `-am` vào `spring-boot:run` — Maven sẽ chạy goal trên POM cha và báo `Unable to find a suitable main class`.

Giao diện: trong `frontend/` chạy `npm ci && npm run dev`, mở http://localhost:5173 (Vite tự chuyển `/api` tới gateway 8080). Nạp dữ liệu mẫu: `node tools/seed/index.mjs` (mặc định gọi gateway 8080).

**Spring không tự đọc `.env`.** Nếu đổi cổng hạ tầng trong `.env` (vd `POSTGRES_HOST_PORT=55432`), phải đặt biến tương ứng trong môi trường của tiến trình Java: `DB_PORT=55432`, `REDIS_PORT=56379`, `MONGO_URI=mongodb://localhost:57017/srp_logs`, `KAFKA_BOOTSTRAP_SERVERS=localhost:29092`.

### Bảng cổng

| Dịch vụ | Trong mạng Docker | Trên máy khi chạy từ IDE |
|---|---|---|
| nginx (web + `/api` + `/ws`) | 80 | — |
| api-gateway | 8080 | 8080 |
| identity / residence / access / billing / agent | 8081 / 8082 / 8083 / 8084 / 8085 | như trong Docker |
| ai-service | 8000 | 8000 |
| PostgreSQL | 5432 | `POSTGRES_HOST_PORT` |
| MongoDB | 27017 | `MONGO_HOST_PORT` |
| Redis | 6379 | `REDIS_HOST_PORT` |
| Kafka | `kafka:9092` | `KAFKA_HOST_PORT` (29092) |
| MQTT | 1883 | `MQTT_HOST_PORT` |

Khi chạy toàn bộ bằng Docker, chỉ nginx mở cổng ra máy; các dịch vụ chỉ gọi được nhau trong mạng `srp-net`.

### Trợ lý AI

Biến môi trường của `agent-service` (đặt trong `.env` khi chạy Docker, trong môi trường tiến trình khi chạy từ IDE):

| Biến | Ý nghĩa |
|---|---|
| `AGENT_LLM_API_KEY` | Khóa API của LLM (để trống: trợ lý báo chưa cấu hình) |
| `AGENT_LLM_MODEL`, `AGENT_CLASSIFIER_MODEL` | Mô hình chat và mô hình phân loại câu hỏi |
| `AGENT_LLM_FALLBACK_MODELS` | Mô hình dự phòng khi mô hình chính quá tải (cách nhau dấu phẩy) |
| `AGENT_LLM_BASE_URL`, `AGENT_LLM_COMPLETIONS_PATH` | Đổi nhà cung cấp (vd Grok: `https://api.x.ai`, `/v1/chat/completions`) |
| `AGENT_EMBEDDING_API_KEY`, `AGENT_EMBEDDING_MODEL` | Embedding cho kho tri thức (Gemini) |

Nội quy mẫu để nạp kho tri thức: [`docs/noi-quy-mau.md`](docs/noi-quy-mau.md).

---

## Xác thực và phân quyền

Gateway kiểm JWT (RS256, khóa công khai lấy từ JWKS của identity-service) **một lần** tại biên, rồi chuyển danh tính xuống dịch vụ phía sau qua header `X-User-Id` / `X-Roles` / `X-Perms`. Header do client tự gửi bị gateway xóa trước, nên không thể tự xưng vai trò khác.

| Method | Đường dẫn qua gateway | Cần token | Ghi chú |
|---|---|---|---|
| POST | `/api/v1/identity/auth/login` | không | trả `accessToken` (15 phút) + `refreshToken` (7 ngày) |
| POST | `/api/v1/identity/auth/refresh` | không | xoay vòng: token cũ hết hiệu lực ngay |
| POST | `/api/v1/identity/auth/logout` | có | đưa `jti` vào blacklist trên Redis |
| GET | `/api/v1/identity/auth/me` | có | thông tin người đang đăng nhập |

Bốn vai trò: `ADMIN` (quản trị hệ thống), `MANAGER` (ban quản lý), `SECURITY` (bảo vệ), `RESIDENT` (cư dân). Gateway chặn theo đường dẫn và phương thức; từng dịch vụ kiểm thêm quyền chi tiết và phạm vi bản ghi (cư dân chỉ thấy dữ liệu của căn mình). Bảo vệ ngoài ca trực bị khóa thao tác ghi.

**Định dạng lỗi** theo RFC 7807 (`application/problem+json`) ở mọi dịch vụ, kể cả lỗi do gateway sinh ra. Lỗi validation liệt kê mọi trường sai trong trường `errors`.

**Rate limit** (token bucket trên Redis): mặc định 10 request/giây, tối đa 20 dồn một lúc, tính theo người dùng (chưa đăng nhập thì theo IP). Đăng nhập, đăng ký, quên mật khẩu có hạn mức riêng chặt hơn theo IP. Vượt hạn mức trả `429` kèm `Retry-After`. Mỗi dịch vụ còn có trần tổng `SERVICE_RATE_LIMIT_RPS` (mặc định 100 request/giây), vượt trả `503`.

---

## Cơ sở dữ liệu

Một instance PostgreSQL, **mỗi dịch vụ một schema và một user riêng** — user của dịch vụ này không có quyền trên schema của dịch vụ khác, nên vi phạm ranh giới dữ liệu bị chặn ngay ở tầng database. Script tạo schema và user: [`infra/postgres/init.sql`](infra/postgres/init.sql) (tự chạy khi container PostgreSQL khởi động lần đầu).

Cấu trúc bảng do **Flyway** quản lý trong `backend/<dịch vụ>/src/main/resources/db/migration/`; Hibernate chạy `ddl-auto: validate` (chỉ đối chiếu, không tự sửa bảng). Không sửa migration đã chạy — thêm file `V<n>__...sql` mới.

Mật khẩu trong `init.sql` và `.env.example` chỉ dùng cho môi trường phát triển.

---

## Build và kiểm thử

```bash
cd backend && ./mvnw clean verify
```

Phần lớn test là unit test và test web (MockMvc/WebTestClient). Các test `*PersistenceTest` / integration cần PostgreSQL ở `localhost:55432` (đổi bằng `TEST_DB_URL`), MongoDB `57017`, Redis `56379` — dựng bằng `docker-compose.infra.yml` với các cổng đó trong `.env`. CI chạy toàn bộ trong [`.github/workflows/ci.yml`](.github/workflows/ci.yml).

Mỗi dịch vụ có `Dockerfile` riêng nhưng **build context là `backend/`** (cần POM cha và `common-lib`):

```bash
docker build -f backend/identity-service/Dockerfile -t srp/identity-service ./backend
```

Triển khai lên máy chủ demo và CI/CD: [`docs/van-hanh-demo.md`](docs/van-hanh-demo.md).
