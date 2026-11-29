# Smart Residence Platform

Nền tảng quản trị chung cư thông minh cho Ban quản lý: quản lý cư dân / căn hộ / phương tiện / khách thăm / hóa đơn dịch vụ, kiểm soát ra vào tại cổng bằng Computer Vision (nhận diện khuôn mặt + biển số), AI Agent trả lời bằng ngôn ngữ tự nhiên, và dashboard vận hành thời gian thực.

Kiến trúc là nguồn chân lý duy nhất: **[`docs/kien-truc-he-thong.md`](docs/kien-truc-he-thong.md)** (v2.0 — đã chốt). Mọi thay đổi kiến trúc phải qua một ADR mới, không sửa ngầm trong lúc code.

> 🆕 **Người mới vào dự án đọc [`ONBOARDING.md`](ONBOARDING.md)** — đường đi có thứ tự từ lúc clone đến khi gọi được API, kèm 7 lỗi hay gặp và quy ước làm việc.

> 📋 **Muốn biết hôm nay chạy được cái gì đọc [`docs/chuc-nang-hien-co.md`](docs/chuc-nang-hien-co.md)** — từng chức năng kèm trạng thái, phần nào chỉ là giao diện, và lệnh tự kiểm chứng. Cắt theo vai trò người dùng thì đọc [`docs/chuc-nang-theo-vai-tro.md`](docs/chuc-nang-theo-vai-tro.md).

> **Trạng thái hiện tại:** hết tuần 2. 5 dịch vụ Java + gateway khởi động được, kết nối đủ 4 kho dữ liệu, **xác thực JWT RS256 + rate-limit đã hoạt động**. **Chưa có nghiệp vụ cư dân/hóa đơn, chưa có `ai-service`.**

---

## Công nghệ

| Thành phần | Phiên bản | Vai trò |
|---|---|---|
| Java | 21 (LTS) | Runtime 5 dịch vụ backend |
| Spring Boot | 3.5.16 | Khung ứng dụng |
| Spring Cloud | 2025.0.3 (Gateway 4.3.5) | API Gateway |
| Maven | 3.9.16 (qua wrapper `./mvnw`) | Build multi-module |
| PostgreSQL + pgvector | 17 / 0.8.6 | Nguồn chân lý nghiệp vụ + embedding khuôn mặt |
| MongoDB | 8 | Nhật ký và sự kiện AI |
| Redis | 8 | Dữ liệu truy cập thường xuyên, pub/sub |
| Kafka | 4.1.0 (KRaft) | Trao đổi sự kiện giữa dịch vụ |
| Flyway | theo BOM Spring Boot | Migration schema, mỗi dịch vụ tự quản |

---

## Cấu trúc thư mục

```
smart-apartment-platform/
├── backend/                    # Maven multi-module
│   ├── pom.xml                 # POM cha
│   ├── mvnw, mvnw.cmd          # Maven Wrapper (script-only)
│   ├── common-lib/             # DTO sự kiện + Transactional Outbox (mục 5.5)
│   ├── api-gateway/            # cổng 8080          — kèm Dockerfile riêng
│   ├── identity-service/       # cổng 8081 — schema `identity`
│   ├── residence-service/      # cổng 8082 — schema `residence`
│   ├── access-service/         # cổng 8083 — schema `access`
│   └── billing-service/        # cổng 8084 — schema `billing`
├── infra/
│   ├── postgres/init.sql       # 5 schema + 5 user riêng (mục 6.2)
│   ├── kafka/create-topics.sh  # 8 topic (mục 5.3)
│   └── nginx/                  # TLS + static React (mục 10.3)
├── docs/
│   ├── kien-truc-he-thong.md   # thiết kế (nguồn chân lý)
│   └── chuc-nang-hien-co.md    # hiện trạng: cái gì đã chạy được
├── docker-compose.infra.yml    # chỉ hạ tầng
├── docker-compose.yml          # toàn bộ hệ thống
└── .github/workflows/ci.yml
```

Trợ lý AI là `backend/agent-service` (Spring AI, cổng 8085). Phần Computer Vision (`ai-service/`, Python) chưa có trong repo.

`frontend/` (React) nằm ở **repo riêng** [`smart-apartment-platform/frontend`](https://github.com/smart-apartment-platform/frontend). Clone vào `./frontend` để chạy chung — thư mục này đã nằm trong `.gitignore` của repo backend.

---

## Yêu cầu máy

- **RAM tối thiểu 16GB** nếu chạy toàn bộ 11 container ([mục 10.2](docs/kien-truc-he-thong.md#102--yêu-cầu-máy-phát-triển)). Máy 8GB bắt buộc dùng Cách 1 bên dưới.
- **Java 21** — kiểm tra bằng `java -version`. Spring Boot 3.5 không chạy đúng trên JDK quá mới; nếu máy có nhiều JDK, đặt `JAVA_HOME` trỏ Java 21 trước khi build.
- Docker Desktop.

---

## Cách 1 — Hạ tầng trong Docker, dịch vụ Java chạy từ IDE *(khuyến nghị)*

Nhẹ RAM nhất, hot-reload nhanh nhất khi đang code.

```bash
cp .env.example .env          # sửa nếu port bị trùng, xem mục "Đụng port" bên dưới
docker compose -f docker-compose.infra.yml up -d
```

Chờ tới khi tất cả `healthy`:

```bash
docker compose -f docker-compose.infra.yml ps
```

Rồi chạy từng dịch vụ (từ IDE, hoặc dòng lệnh):

```bash
cd backend
./mvnw -B install -DskipTests     # CHẠY MỘT LẦN — đưa common-lib vào ~/.m2
```

Sau đó mỗi dịch vụ chạy ở một cửa sổ terminal riêng:

```bash
./mvnw -pl identity-service  spring-boot:run
./mvnw -pl residence-service spring-boot:run
./mvnw -pl access-service    spring-boot:run
./mvnw -pl billing-service   spring-boot:run
./mvnw -pl api-gateway       spring-boot:run
```

> **Đừng thêm `-am` vào `spring-boot:run`.** `-am` kéo cả POM cha vào reactor, Maven sẽ chạy goal `run` trên POM cha và hỏng với `Unable to find a suitable main class`. `-am` chỉ dùng với `package` / `install`.
>
> Bước `install` ở trên là bắt buộc cho `residence`, `access`, `billing` — ba dịch vụ này phụ thuộc `common-lib`; thiếu nó Maven báo không tìm thấy `common-lib:0.1.0-SNAPSHOT`. Chạy lại `install` mỗi khi sửa `common-lib`.

Kiểm chứng — gọi **xuyên gateway** tới từng dịch vụ:

```bash
curl -s localhost:8080/api/v1/identity/actuator/health
curl -s localhost:8080/api/v1/residence/actuator/health
curl -s localhost:8080/api/v1/access/actuator/health
curl -s localhost:8080/api/v1/billing/actuator/health
```

Cả 4 phải trả `{"status":"UP", ...}`. Đó chính là chốt chặn cuối tuần 2 trong [lộ trình](docs/kien-truc-he-thong.md#111-kế-hoạch-16-tuần).

## Cách 2 — Chạy toàn bộ bằng Docker

```bash
docker compose up -d --build     # lần đầu build 5 image Java, khá lâu
curl -s localhost/api/v1/residence/actuator/health
```

Ở chế độ này chỉ **nginx** mở cổng 80 ra host. Các dịch vụ Java không publish cổng nào — đúng nguyên tắc [mục 9.1](docs/kien-truc-he-thong.md#91-xác-thực-và-phân-quyền): chỉ gateway nằm sau nginx, dịch vụ nội bộ không expose ra ngoài.

---

## Bảng cổng

| Dịch vụ | Trong mạng Docker | Trên host (Cách 1) |
|---|---|---|
| nginx | 80 | 80 |
| api-gateway | 8080 | 8080 |
| identity-service | 8081 | 8081 |
| residence-service | 8082 | 8082 |
| access-service | 8083 | 8083 |
| billing-service | 8084 | 8084 |
| agent-service | 8085 | 8085 |
| ai-service *(CV, chưa có)* | 8000 | 8000 |
| PostgreSQL | 5432 | `POSTGRES_HOST_PORT` |
| MongoDB | 27017 | `MONGO_HOST_PORT` |
| Redis | 6379 | `REDIS_HOST_PORT` |
| Kafka | `kafka:9092` | `KAFKA_HOST_PORT` → 29092 |

Kafka có hai listener ([mục 10.3](docs/kien-truc-he-thong.md#103-cấu-hình-môi-trường)): `kafka:9092` cho container, `localhost:29092` cho dịch vụ chạy từ IDE. Cổng 9092 **cố tình không publish** ra host vì listener đó quảng bá tên `kafka:9092`, client trên host sẽ không phân giải được.

### Trợ lý AI (agent-service)

Chạy như các dịch vụ Java khác (`./mvnw -pl agent-service spring-boot:run`), truy cập qua gateway tại `/api/v1/agent/**`. Dịch vụ cần PostgreSQL (schema `agent`, có pgvector), MongoDB và Redis, cùng các biến môi trường sau (đặt trong môi trường tiến trình, Spring không tự đọc `.env`):

| Biến | Ý nghĩa |
|---|---|
| `AGENT_LLM_API_KEY` | Khóa API của LLM |
| `AGENT_LLM_MODEL` | Tên mô hình chat |
| `AGENT_LLM_BASE_URL` | Địa chỉ API của LLM (Grok: `https://api.x.ai`) |
| `AGENT_LLM_COMPLETIONS_PATH` | Đường dẫn completions (Grok: `/v1/chat/completions`) |
| `AGENT_CLASSIFIER_MODEL` | Mô hình nhỏ phân loại chủ đề. Khi dùng Grok phải đặt thành model Grok (vd bằng `AGENT_LLM_MODEL`), nếu không x.ai trả 404 và phân loại chủ đề bị tắt ngầm |
| `AGENT_EMBEDDING_API_KEY` | Khóa API embedding (luôn dùng Gemini) |
| `AGENT_EMBEDDING_MODEL` | Tên mô hình embedding (mặc định `gemini-embedding-001`, 768 chiều) |

Nội quy mẫu để nạp kho tri thức: [`docs/noi-quy-mau.md`](docs/noi-quy-mau.md). Đánh giá nhanh chất lượng (cần `curl`, `jq`, hệ thống đang chạy): `tools/agent-eval/chay-danh-gia.sh [gemini|grok]`. Thiết kế chi tiết: [mục 8](docs/kien-truc-he-thong.md#8-thiết-kế-ai-agent).

### Đụng port với dự án khác

Nếu máy đã có container khác giữ 5432 / 6379 / 27017, đổi trong `.env`:

```dotenv
POSTGRES_HOST_PORT=55432
MONGO_HOST_PORT=57017
REDIS_HOST_PORT=56379
```

Rồi khi chạy dịch vụ Java từ IDE, đặt biến môi trường tương ứng trong run config:

```
DB_PORT=55432
REDIS_PORT=56379
MONGO_URI=mongodb://localhost:57017/srp_logs
```

Spring **không** tự đọc file `.env` — biến phải nằm trong môi trường của tiến trình.

---

## Xác thực và phân quyền

Gateway verify JWT **một lần** tại biên rồi chuyển claims xuống dịch vụ phía sau qua header `X-User-Id` / `X-Roles` ([mục 9.1](docs/kien-truc-he-thong.md#91-xác-thực-và-phân-quyền)). Dịch vụ phía sau không tự verify chữ ký.

| Method | Đường dẫn qua gateway | Cần token | Ghi chú |
|---|---|---|---|
| POST | `/api/v1/identity/auth/register` | không | tạo tài khoản, vai trò mặc định `RESIDENT` |
| POST | `/api/v1/identity/auth/login` | không | trả `accessToken` (15 phút) + `refreshToken` (7 ngày) |
| POST | `/api/v1/identity/auth/refresh` | không | **xoay vòng**: token cũ bị vô hiệu ngay |
| POST | `/api/v1/identity/auth/logout` | có | đưa `jti` vào blacklist Redis |
| GET | `/api/v1/identity/auth/me` | có | đọc `X-User-Id`/`X-Roles` do gateway đặt |
| GET | `/api/v1/identity/.well-known/jwks.json` | không | khóa công khai để verify |

Thử nhanh (hạ tầng + identity + gateway đang chạy):

```bash
curl -X POST localhost:8080/api/v1/identity/auth/login -H 'Content-Type: application/json' \
     -d '{"username":"admin","password":"admin123"}'

curl -H "Authorization: Bearer <accessToken>" localhost:8080/api/v1/identity/auth/me
```

Tài khoản `admin` / `admin123` được seed sẵn trong `V2__auth.sql` — **DEV ONLY**, đổi trước khi demo.

### Phân quyền theo vai trò

Bốn vai trò ([mục 9.2](docs/kien-truc-he-thong.md#92-phân-quyền-theo-vai-trò)) tương ứng bảng chức năng của đề tài: `ADMIN` = System Administrator, `MANAGER` = Ban quản lý, `SECURITY` = Bảo vệ, `RESIDENT` = Cư dân.

Gateway chặn theo **đường dẫn**, đã kiểm chứng bằng token thật của cả 4 vai trò:

| Đường dẫn | ADMIN | MANAGER | SECURITY | RESIDENT |
|---|:---:|:---:|:---:|:---:|
| `/api/v1/billing/**` — hóa đơn, doanh thu | ✅ | ✅ | **⛔ 403** | ✅ |
| `/api/v1/access/**`, `/ws/**` — ra vào, cảnh báo | ✅ | ✅ | ✅ | **⛔ 403** |
| `/api/v1/identity/**` — quản trị tài khoản | ✅ | ⛔ | ⛔ | ⛔ |
| `/api/v1/identity/auth/me`, `/auth/logout` | ✅ | ✅ | ✅ | ✅ |
| `/api/v1/residence/**`, `/api/v1/ai/**` | ✅ | ✅ | ✅ | ✅ |

Ô `SECURITY` × `billing` chính là cam kết ở [mục 8.2](docs/kien-truc-he-thong.md#82-nguyên-tắc-thiết-kế): bảo vệ hỏi doanh thu sẽ không nhận được câu trả lời — kể cả khi hỏi qua AI Agent, vì agent gọi API bằng chính token của người đang đăng nhập.

JWT mang claim `roles: ["ADMIN"]`, còn Spring Security mặc định chỉ đọc `scope` với tiền tố `SCOPE_`. Gateway phải cấu hình `JwtGrantedAuthoritiesConverter` đọc claim `roles` và gắn tiền tố `ROLE_` — thiếu bước này thì `hasRole()` không bao giờ khớp và **mọi** request đều `403` dù token ghi đúng vai trò.

> **Chưa làm — lọc theo bản ghi.** Hai dòng cuối bảng cho cả 4 vai trò vào cùng một đường dẫn vì khác biệt nằm ở *phạm vi bản ghi* (cư dân chỉ được thấy dữ liệu của chính mình), mà gateway không biết bản ghi thuộc về ai. Phần này phải làm trong từng dịch vụ, cùng lúc với endpoint nghiệp vụ tương ứng.

### Định dạng lỗi

Toàn hệ thống trả lỗi theo **RFC 7807** (`application/problem+json`), kể cả lỗi do chính gateway sinh ra:

```json
{
  "type": "https://smart-apartment-platform/errors/forbidden",
  "title": "Forbidden",
  "status": 403,
  "detail": "khong du quyen truy cap tai nguyen nay"
}
```

Lỗi validation trả về **toàn bộ** các trường sai trong một lần, ở trường mở rộng `errors`:

```json
{ "status": 400, "detail": "du lieu gui len khong hop le",
  "errors": { "username": "size must be between 3 and 50",
              "password": "size must be between 8 and 2147483647",
              "email": "must be a well-formed email address" } }
```

Phản hồi `429` kèm `Retry-After` và các header `X-RateLimit-*`.

Tài liệu API: **`/api/v1/identity/swagger-ui/index.html`** (springdoc). Đang mở công khai cho tiện phát triển — phải đóng trước khi triển khai thật.

### Ba lớp bảo vệ đã kiểm chứng

1. **Chặn tại biên** — gọi `/api/v1/residence/**` không kèm token trả `401`; token hỏng cũng `401`.
2. **Chống giả mạo header** — gateway **xóa** `X-User-Id`/`X-Roles` do client tự gửi trước khi đặt lại từ JWT. Đăng nhập bằng tài khoản `RESIDENT` rồi tự thêm `X-Roles: ADMIN` vẫn chỉ nhận về `RESIDENT`. Không có bước này thì bất kỳ ai cũng tự xưng ADMIN.
3. **Thu hồi token** — sau `logout`, `jti` nằm trong `jwt:blacklist:{jti}` trên Redis; access token tuy còn hạn nhưng bị gateway chặn `401`. Đây là cách xử lý điểm yếu cố hữu của JWT.

### Rate limit

`RequestRateLimiter` của Spring Cloud Gateway chạy token bucket trên Redis, áp cho **mọi route** qua `default-filters`. Vượt hạn mức trả `429`.

| Biến | Mặc định | Ý nghĩa |
|---|---|---|
| `RATE_LIMIT_RPS` | 10 | số request bù mỗi giây |
| `RATE_LIMIT_BURST` | 20 | sức chứa tối đa của bình token |

Khóa rate-limit tính theo **user id** nếu đã đăng nhập, theo **địa chỉ IP** nếu chưa — nhánh IP giới hạn tốc độ gọi `/auth/login`. Sai mật khẩu luôn trả `401` và không khóa riêng tài khoản; vượt giới hạn request chỉ bị `429` tạm thời theo IP, tự hồi token theo thời gian. Vì trạng thái nằm trên Redis nên nhiều instance gateway dùng chung một hạn mức.

IP lấy từ phần tử **cuối** của `X-Forwarded-For` (do nginx tự nối vào nên client không giả được), không phải IP của nginx — nếu không mọi khách chưa đăng nhập sẽ dùng chung một bình.

Ngoài hạn mức theo từng client, mỗi dịch vụ còn có **trần tổng** (cộng mọi người dùng) để không bị sập vì quá tải. Vượt trần → `503` kèm `Retry-After: 1`, request không tới dịch vụ.

| Biến | Mặc định | Ý nghĩa |
|---|---|---|
| `SERVICE_RATE_LIMIT_RPS` | 100 | số request/giây tối đa vào mỗi dịch vụ, đếm trong bộ nhớ của từng instance gateway |

---

## Cơ sở dữ liệu

Một instance PostgreSQL, **5 schema và 5 user riêng biệt** ([mục 6.2](docs/kien-truc-he-thong.md#62-phân-chia-schema-postgresql)). Mỗi user chỉ có quyền trên schema của mình, nên việc vi phạm ranh giới dữ liệu thất bại ngay ở tầng database:

```
$ psql -U residence_user -d srp -c "create table billing.hack(i int)"
ERROR:  permission denied for schema billing
```

Schema do **Flyway** quản lý (`backend/<service>/src/main/resources/db/migration/`), Hibernate chạy `ddl-auto: validate` — chỉ đối chiếu, không tự sửa cấu trúc bảng.

Mật khẩu trong `infra/postgres/init.sql` và `.env.example` là **DEV ONLY**. Môi trường demo/prod dùng IAM Role và secret manager ([mục 6.6.7](docs/kien-truc-he-thong.md#667-quản-lý-credential)).

---

## Build và kiểm thử

```bash
cd backend
./mvnw clean verify           # build cả 7 module + chạy test
./mvnw -pl access-service -am package -DskipTests
```

CI (`.github/workflows/ci.yml`) dùng `dorny/paths-filter` để chỉ build lại phần thay đổi ([mục 10.4](docs/kien-truc-he-thong.md#104-cicd)).

### Dockerfile

Mỗi dịch vụ có `Dockerfile` riêng trong thư mục của mình. **Build context vẫn là `backend/`**, không phải thư mục dịch vụ — vì đây là Maven multi-module, bước build cần POM cha và `common-lib` nằm ngoài thư mục đó:

```bash
docker build -f backend/identity-service/Dockerfile -t srp/identity-service ./backend
```

Sai lầm dễ mắc: chạy `docker build ./backend/identity-service` — sẽ hỏng vì trong context đó không có `pom.xml` cha lẫn `common-lib`.

---

## Việc tiếp theo

| Tuần | Việc | Tham chiếu |
|---|---|---|
| 3–5 | Nghiệp vụ `residence-service` + publish Kafka; `access-service` consume dựng local read model | mục 5.2 |
| 6–9 | `ai-service` (Python) và pipeline CV end-to-end | mục 7 |
| 10–11 | `billing-service` | mục 4.3 |

Các điểm cần xử lý đã ghi sẵn dưới dạng `TODO tuần N` trong `application.yml` và file migration của từng dịch vụ.
