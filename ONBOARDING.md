# Onboarding — ngày đầu tiên

Tài liệu này dành cho người mới vào dự án. Mục tiêu: **sau khoảng 1 tiếng, bạn gọi được API xuyên gateway trên máy mình.**

`README.md` là tài liệu tra cứu; file này là đường đi có thứ tự, kèm kết quả mong đợi ở từng bước để bạn biết mình đang đúng hay sai.

Mọi lệnh bên dưới đã được chạy thật trên macOS (Apple Silicon). Nếu bạn dùng Windows/Linux, phần Docker và Maven giống nhau, chỉ khác cách đặt biến môi trường.

---

## 0. Trước khi bắt đầu — đọc 20 phút

Đọc **[`docs/kien-truc-he-thong.md`](docs/kien-truc-he-thong.md)** phần "Bảng chốt kiến trúc" và mục 4 (phân rã dịch vụ). Không cần đọc hết 1000 dòng ngay, nhưng phải nắm:

- Hệ thống có **5 dịch vụ + 1 gateway**, mỗi dịch vụ một schema PostgreSQL riêng.
- **13 quyết định kiến trúc đã đóng băng.** Muốn đổi thì viết ADR mới, không sửa ngầm khi code.
- PostgreSQL là nguồn chân lý; MongoDB **chỉ** ghi nhật ký.

Nếu thấy chỗ nào trong code trái với tài liệu đó, tài liệu đúng — báo lại chứ đừng tự sửa theo code.

---

## 1. Cài đặt

| Thứ | Bản | Kiểm tra |
|---|---|---|
| JDK | **21** | `java -version` → phải thấy `21.x` |
| Docker Desktop | mới | `docker info` → không báo lỗi |
| Git | bất kỳ | `git --version` |

Maven **không cần cài** — repo có sẵn wrapper `./mvnw`.

**Nếu máy có nhiều JDK**, đặt `JAVA_HOME` trỏ đúng Java 21 trước khi build:

```bash
# macOS
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
```

Spring Boot 3.5 không chạy đúng trên JDK quá mới — dùng đúng 21.

---

## 2. Lấy mã nguồn và tạo cấu hình

```bash
git clone https://github.com/smart-apartment-platform/backend.git smart-apartment-platform
cd smart-apartment-platform
cp .env.example .env
```

`.env` **không bao giờ được commit** (đã nằm trong `.gitignore`) vì sau này nó chứa credential AWS.

### Nếu máy bạn đã chạy dự án khác

Kiểm tra xem 3 cổng mặc định có bị chiếm không:

```bash
docker ps --format '{{.Names}}\t{{.Ports}}'
```

Thấy container khác đang giữ `5432`, `6379` hay `27017` thì sửa `.env`:

```dotenv
POSTGRES_HOST_PORT=55432
MONGO_HOST_PORT=57017
REDIS_HOST_PORT=56379
```

Nhớ số bạn chọn — mục 4 sẽ cần.

---

## 3. Bật hạ tầng

```bash
docker compose -f docker-compose.infra.yml up -d
docker compose -f docker-compose.infra.yml ps
```

**Kết quả mong đợi:** 4 container `srp-postgres`, `srp-mongo`, `srp-redis`, `srp-kafka` đều `healthy`. Container `srp-kafka-init` chạy xong rồi thoát — đó là bình thường, nó chỉ tạo 8 topic.

Kiểm chứng nhanh:

```bash
docker exec srp-postgres psql -U srp_admin -d srp -c '\dn'
```

Phải thấy đủ 5 schema: `identity`, `residence`, `access`, `billing`, `ai`.

```bash
docker exec srp-kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 --list
```

Phải thấy 8 topic.

> `init.sql` **chỉ chạy lần đầu** khi volume còn rỗng. Sửa file đó rồi mà không thấy tác dụng thì phải xoá volume: `docker compose -f docker-compose.infra.yml down -v`.

---

## 4. Build và chạy 5 dịch vụ

```bash
cd backend
./mvnw -B install -DskipTests     # CHẠY MỘT LẦN
```

Bước này đưa `common-lib` vào `~/.m2`; thiếu nó thì `residence`, `access`, `billing` không build được.

Sau đó mỗi dịch vụ một cửa sổ terminal:

```bash
./mvnw -pl identity-service  spring-boot:run
./mvnw -pl residence-service spring-boot:run
./mvnw -pl access-service    spring-boot:run
./mvnw -pl billing-service   spring-boot:run
./mvnw -pl api-gateway       spring-boot:run
```

**Nếu bạn đã đổi cổng ở mục 2**, phải truyền biến môi trường — Spring **không** tự đọc file `.env`:

```bash
DB_PORT=55432 REDIS_PORT=56379 MONGO_URI=mongodb://localhost:57017/srp_logs \
KAFKA_BOOTSTRAP_SERVERS=localhost:29092 \
./mvnw -pl access-service spring-boot:run
```

Trong IntelliJ: đặt các biến này ở mục *Environment variables* của Run Configuration.

---

## 5. Kiểm chứng — bạn đã xong chưa?

```bash
curl -s localhost:8080/api/v1/identity/actuator/health
```

Trả `{"status":"UP",...}` là hạ tầng + gateway + định tuyến đều chạy.

Thử đăng nhập:

```bash
curl -X POST localhost:8080/api/v1/identity/auth/login \
     -H 'Content-Type: application/json' \
     -d '{"username":"admin","password":"admin123"}'
```

Nhận được `accessToken` là xong phần setup. Dùng token đó:

```bash
curl -H "Authorization: Bearer <accessToken>" localhost:8080/api/v1/identity/auth/me
```

Xem toàn bộ API ở **http://localhost:8080/api/v1/identity/swagger-ui/index.html**

---

## 6. Bảy lỗi hay gặp

Đây là các lỗi đã thực sự xảy ra khi dựng dự án, không phải phỏng đoán.

| Triệu chứng | Nguyên nhân | Cách xử lý |
|---|---|---|
| `Unable to find a suitable main class` | Dùng `-am` với `spring-boot:run`; `-am` kéo POM cha vào, POM cha không có main class | Bỏ `-am`. Chỉ dùng `-am` với `package`/`install` |
| `Could not find artifact vn.edu.srp:common-lib` | Chưa chạy `./mvnw install` | Chạy `./mvnw -B install -DskipTests` ở thư mục `backend/` |
| `Bind for 0.0.0.0:5432 failed: port is already allocated` | Dự án khác đang giữ cổng | Đổi `*_HOST_PORT` trong `.env` (mục 2) |
| `Connection to localhost:5432 refused` khi chạy service | Đã đổi cổng trong `.env` nhưng chưa truyền `DB_PORT` cho tiến trình Java | Spring không đọc `.env` — đặt biến trong run config |
| `Cannot connect to the Docker daemon` | Docker Desktop chưa bật | Mở Docker Desktop, chờ đến khi `docker info` chạy được |
| Đăng nhập xong, restart `identity-service` thì token cũ báo 401 | Chưa cấu hình khoá RSA nên mỗi lần khởi động sinh cặp khoá mới | Bình thường khi dev. Trước khi demo phải nạp `JWT_PRIVATE_KEY`/`JWT_PUBLIC_KEY` |
| `docker build ./backend/identity-service` hỏng | Build context phải là `backend/` vì Maven multi-module cần POM cha + `common-lib` | `docker build -f backend/identity-service/Dockerfile ./backend` |

---

## 7. Quy ước khi làm việc

### Commit message

```
<type>:[Service][Feature] mô tả ngắn
```

`type` ∈ `feat` `fix` `ref` `refactor` `perf` `test` `docs` `chore`.
`[Service]` bắt buộc, viết hoa chữ đầu: `[BE]` `[Monorepo]` `[Web]`.

Ví dụ thật trong lịch sử repo:

```
feat:[BE][Auth] phan quyen theo vai tro + chuan hoa REST API
ref:[BE][Docker] tach Dockerfile rieng cho tung dich vu
```

### Ranh giới dữ liệu

Mỗi dịch vụ **chỉ** được đụng schema của mình. Ràng buộc này được ép ở tầng database bằng user PostgreSQL riêng — viết sai sẽ hỏng ngay lúc chạy chứ không lọt qua code review:

```
ERROR: permission denied for schema billing
```

Cần dữ liệu của dịch vụ khác thì đi qua **Kafka event**, không query trực tiếp ([mục 5.2](docs/kien-truc-he-thong.md#52-mẫu-local-read-model-cqrs-lite)).

### Migration

Đặt trong `<service>/src/main/resources/db/migration/`, tên `V<số>__mô_tả.sql`. **Không sửa file migration đã chạy** — Flyway kiểm tra checksum và sẽ báo lỗi; thêm `V<n+1>__...sql` mới.

Hibernate để `ddl-auto: validate`, tức schema do Flyway quản, Hibernate chỉ đối chiếu. Entity lệch bảng thì service không khởi động được.

### Trước khi push

```bash
cd backend && ./mvnw -B clean verify
```

CI dùng path filter nên chỉ build lại dịch vụ bạn đụng vào.

---

## 8. Định hướng trong mã nguồn

| Muốn làm | Vào đâu |
|---|---|
| Thêm endpoint nghiệp vụ | `<service>/src/main/java/vn/edu/srp/<service>/` |
| Thêm bảng | `<service>/src/main/resources/db/migration/V<n>__*.sql` |
| Phát sự kiện Kafka | `common-lib` → `OutboxRecorder` (ghi cùng transaction, mục 5.5) |
| Thêm route qua gateway | `api-gateway/src/main/resources/application.yml` |
| Đổi phân quyền theo đường dẫn | `api-gateway/.../config/SecurityConfig.java` |
| Đổi hạn mức rate limit | Biến `RATE_LIMIT_RPS`, `RATE_LIMIT_BURST` (theo client), `SERVICE_RATE_LIMIT_RPS` (trần mỗi dịch vụ) |

**Đừng gọi HTTP trực tiếp giữa các dịch vụ.** Đường đi của cổng phải đọc dữ liệu cục bộ; lý do và số liệu ở [mục 5.2](docs/kien-truc-he-thong.md#52-mẫu-local-read-model-cqrs-lite). Đây là quyết định kiến trúc quan trọng nhất của hệ thống và là câu hội đồng chắc chắn hỏi.

---

## 9. Trạng thái hiện tại

**Đã có:** khung 5 dịch vụ + gateway, 4 kho dữ liệu, đăng ký/đăng nhập JWT RS256, rate limit, phân quyền theo đường dẫn cho 4 vai trò, lỗi chuẩn RFC 7807.

**Chưa có:** nghiệp vụ cư dân/căn hộ/phương tiện/khách, hóa đơn, `ai-service` (Python), `frontend` (React), lọc dữ liệu theo bản ghi (cư dân chỉ xem dữ liệu của mình).

Lộ trình 16 tuần ở [mục 11](docs/kien-truc-he-thong.md#11-lộ-trình-thực-hiện).
