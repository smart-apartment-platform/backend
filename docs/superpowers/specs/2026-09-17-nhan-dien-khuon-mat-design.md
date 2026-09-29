# Nhận diện khuôn mặt tại cổng — giai đoạn 2

**Ngày:** 2026-09-17
**Phạm vi:** đăng ký khuôn mặt cho cư dân, kiosk quét nhiều mặt tại cổng, nhận dạng 1:N, chống giả mạo ảnh phẳng, ghi nhật ký ra vào.
**Không thuộc phạm vi:** đọc luồng RTSP từ camera IP, theo vết qua nhiều khung hình, nhận diện khách/shipper, nhận diện biển số, chạy GPU.

---

## 1. Vấn đề

Spec `2026-09-11-visitor-access-design.md` đã dành sẵn nhận diện khuôn mặt cho giai đoạn 2.
Hiện cổng chỉ nhận dạng được **khách** qua mã đăng ký (`ScanService` + `visitor_read`).
Cư dân — nhóm đi qua cổng nhiều nhất — không có cách nào ra vào tự động: hoặc bảo vệ nhận mặt
bằng mắt, hoặc tra cứu tay qua `/security/residents`.

Đây cũng là trọng tâm của đề tài: "AI + thị giác máy tính trong kiểm soát ra vào". Phần AI
hiện mới dừng ở OCR giấy tờ (`ai-service` + PaddleOCR), chưa chạm tới bài toán nhận dạng.

## 2. Ranh giới dịch vụ

Quyết định then chốt: **`ai-service` sở hữu dữ liệu sinh trắc**, không phải `access-service`.

`infra/postgres/init.sql` đã dự trù từ đầu:

```sql
CREATE SCHEMA ai AUTHORIZATION ai_user;   -- face_embedding (pgvector)
ALTER ROLE ai_user SET search_path = ai, public;
```

`ai_user` là role **duy nhất** có `public` trong `search_path` — đặt vậy chính là để dùng được
kiểu `vector`. `access_user` chỉ có `search_path = access`.

### 2.1 Vì sao không nhân bản vector sang `access` như `visitor_read`

Mẫu `visitor_read` tồn tại để cổng đối chiếu mã khách **mà không gọi mạng sang residence-service**
(spec mục 3.2, 5.2). Với khuôn mặt, lý lẽ đó không còn đứng được: khung hình **bắt buộc** phải đi
qua `ai-service` để phát hiện mặt và trích vector — không có đường tránh. Nếu `ai-service` tra cứu
luôn trong bảng của chính nó thì **không thêm một bước mạng nào**.

Ngược lại, nhân bản sẽ tự tạo ra ba vấn đề mà không mua được gì:

1. Vector sinh trắc nằm trong log Kafka suốt thời gian lưu giữ.
2. Dữ liệu tồn tại ở hai nơi, phải đồng bộ.
3. Cư dân xoá khuôn mặt thì phải xoá dứt điểm ở cả hai — sai một chỗ là giữ lại dữ liệu sinh trắc
   của người đã rút lại đồng ý.

Nguyên tắc "cổng không phụ thuộc residence-service" vẫn giữ nguyên: cổng chỉ phụ thuộc
`ai-service`, thứ nó vốn đã phụ thuộc.

### 2.2 Ai làm gì

| Dịch vụ | Trách nhiệm |
|---|---|
| `ai-service` | Sở hữu `ai.face_embedding`. Phát hiện mặt, trích vector, chấm liveness, tìm 1:N. **Hàm nhận dạng thuần — không ra quyết định.** |
| `access-service` | **Nơi duy nhất ra quyết định.** Áp ngưỡng, chống lặp, ghi `access_event`. Kiosk không được tự quyết. |
| `residence-service` | Sở hữu *quyền* đăng ký (ai được đăng ký khuôn mặt). Giữ cờ `face_enrolled_count`, **không giữ vector**. |

## 3. Mô hình dữ liệu

### 3.1 `ai` — bảng mới

```sql
CREATE TABLE ai.face_embedding (
    id          UUID PRIMARY KEY,
    resident_id UUID        NOT NULL,
    embedding   vector(512) NOT NULL,
    quality     REAL        NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_face_embedding_resident ON ai.face_embedding (resident_id);

CREATE INDEX idx_face_embedding_vec ON ai.face_embedding
    USING hnsw (embedding vector_cosine_ops);
```

Mỗi cư dân **3–5 dòng**, mỗi ảnh đăng ký một vector. Tìm 1:N lấy các hàng gần nhất rồi gộp theo
`resident_id`, giữ điểm cao nhất. Nhiều vector cho một người là cách rẻ nhất để chịu được thay đổi
góc mặt, kính, tóc — rẻ hơn hẳn so với cố ép một vector "trung bình".

`ai-service` chưa có Flyway (Python). Dùng một file `schema.sql` chạy **idempotent lúc khởi động**
(`CREATE TABLE IF NOT EXISTS`). Đây là ngoại lệ có chủ ý so với 4 service Java — ghi lại ở đây để
người sau không tưởng là thiếu sót. `CREATE EXTENSION vector` **không** nằm trong file này:
`ai_user` không phải superuser, extension đã do `srp_admin` tạo sẵn trong `init.sql`.

### 3.2 `residence` — `V22__face_enrollment.sql`

```sql
ALTER TABLE resident
    ADD COLUMN face_enrolled_count SMALLINT   NOT NULL DEFAULT 0,
    ADD COLUMN face_enrolled_at    TIMESTAMPTZ;
```

Chỉ là cờ hiển thị cho giao diện ("Đã đăng ký 4 ảnh"). Không có vector ở đây.

### 3.3 `access` — `V6__face_scan_score.sql`

```sql
ALTER TABLE access_event ADD COLUMN match_score REAL;
```

Chỉ dòng `access_method = 'FACE_SCAN'` mới điền. Đây là **dữ liệu để vẽ FAR/FRR cho chương thực
nghiệm**, lấy thẳng từ nhật ký thật chứ không phải từ một bộ test rời.

### 3.4 `FACE_SCAN` không dính ràng buộc "một mã một lần"

Hai partial unique index ở `V5__khach_vao_mot_lan.sql` đều có mệnh đề
`WHERE access_method = 'GATE_SCAN' AND ...`. Cư dân đi qua cổng nhiều lần mỗi ngày, nên
`FACE_SCAN` **phải** nằm ngoài ràng buộc đó — và nó đã nằm ngoài sẵn, không phải sửa gì.
Giới hạn phạm vi index theo `access_method` lúc gộp bảng `access_event` trả cổ tức ở đây.

## 4. Mô hình học máy

| Việc | Mô hình | Ghi chú |
|---|---|---|
| Phát hiện mặt | SCRFD (trong gói InsightFace `buffalo_l`) | Trả về **nhiều mặt/khung** sẵn |
| Trích đặc trưng | ArcFace `w600k_r50` (cùng gói) | Vector 512 chiều, chuẩn hoá L2 |
| Chống giả | MiniFASNet (Silent-Face-Anti-Spoofing) | Thụ động, một khung hình |

Chạy ONNX Runtime trên **CPU**, cùng khuôn với PaddleOCR đang có: nạp model một lần lúc khởi động
vào biến toàn cục, giống `ocr_service = OcrService()` trong `main.py`.

Vector được chuẩn hoá L2 trước khi lưu, nên **cosine similarity = tích vô hướng**, và toán tử
`<=>` của pgvector (cosine distance) cho `similarity = 1 - distance`.

## 5. Quyết định tại cổng

| Điều kiện | Kết quả | Ghi `access_event` |
|---|---|---|
| `liveness < 0.60` | **TỪ CHỐI** bất kể similarity | có — lý do "nghi ngo anh gia" |
| `similarity ≥ 0.55` | **TỰ ĐỘNG CHO PHÉP** | có |
| `0.40 ≤ similarity < 0.55` | **CHỜ BẢO VỆ** xác nhận | chỉ khi bảo vệ chốt |
| `similarity < 0.40` | **TỪ CHỐI** — người lạ | có |

Liveness kiểm **trước** similarity: một ảnh in của cư dân thật sẽ cho similarity rất cao, nên nếu
xét similarity trước thì bước chống giả thành vô nghĩa.

Ba ngưỡng cấu hình trong `application.yml` của access-service:

```yaml
face:
  threshold:
    auto-allow: 0.55
    ask-guard: 0.40
    liveness:   0.60
  dedupe-window-seconds: 30
  ai-timeout-ms: 2000
```

Giá trị khởi điểm lấy theo khuyến nghị thông dụng của ArcFace; **hiệu chỉnh ở chương thực nghiệm**
bằng chính `match_score` thu được.

### 5.1 Trạng thái chờ xác nhận

Giữ **trong bộ nhớ**, `ConcurrentHashMap` + TTL 2 phút, khoá là UUID sinh khi rơi vào vùng giữa.
Bảo vệ chốt bằng cách gửi lại khoá đó; access-service đọc điểm **đã lưu phía máy chủ** chứ không
tin điểm kiosk gửi lên.

Cố ý không lưu DB: khởi động lại thì bảo vệ chỉ việc quét lại — không đáng đổi lấy một bảng nữa
và một job dọn rác.

## 6. Chống ghi lặp

Kiosk gửi ~2 khung/giây. Một người đứng trước camera 10 giây sẽ khớp **khoảng 20 lần liên tiếp**.
Không xử lý thì mỗi buổi demo sinh hàng nghìn dòng `access_event` vô nghĩa.

**Quy tắc:** cùng `identifier` + cùng `gate` + cùng `direction`, trong vòng
`dedupe-window-seconds` (mặc định 30s) kể từ dòng gần nhất **có cùng `decision`** → **không ghi
thêm**, vẫn trả kết quả về cho kiosk hiển thị.

Kiểm bằng truy vấn trên `access_event` (đã có `idx_access_event_occurred_at` và
`idx_access_event_identifier`), không cần bảng phụ.

### 6.1 Dòng TỪ CHỐI cũng phải chống lặp

`ScanService` cố ý ghi **mọi** lần từ chối, vì ở đó mỗi lần quét là một *hành động của con người* —
mã bị thử nhiều lần là tín hiệu an ninh thật. Lý lẽ đó **không chuyển sang đây được**: kiosk tự bắn
khung hình 2 lần/giây, nên một người lạ chỉ cần đứng trước camera 10 giây là sinh 20 dòng `DENIED`
giống hệt nhau. Đó là nhiễu, không phải tín hiệu.

Nên `DENIED` dùng **cùng một cửa sổ chống lặp** như `ALLOWED`, với khoá gộp cả mặt lạ
(`identifier = 'UNKNOWN'`, xem mục 6.2).

Đánh đổi phải ghi nhận: **hai người lạ khác nhau xuất hiện ở cùng cổng trong cùng 30 giây sẽ gộp
thành một dòng.** Không tránh được nếu không có theo vết đa khung (đã để ở mục 11). Với mục tiêu
"biết có người lạ ở cổng lúc mấy giờ" thì độ phân giải này là đủ.

### 6.2 `FACE_SCAN` điền gì vào `access_event`

`identifier` và `subject_name` đều `NOT NULL`, nên phải chốt rõ — kể cả trường hợp không nhận ra ai:

| Cột | Nhận ra cư dân | Không nhận ra |
|---|---|---|
| `subject_type` | `RESIDENT` | `UNKNOWN` |
| `subject_name` | họ tên cư dân | `KHONG XAC DINH` (hằng số `SUBJECT_NAME_UNKNOWN` đã có) |
| `identifier` | `resident_id` dạng chuỗi | `UNKNOWN` |
| `apartment_code` | mã căn hộ | `NULL` |
| `access_method` | `FACE_SCAN` | `FACE_SCAN` |
| `decision` | `ALLOWED` / `DENIED` | `DENIED` |
| `note` | `NULL` khi cho phép, lý do khi từ chối | lý do |
| `match_score` | similarity | similarity cao nhất tìm được (có thể rất thấp) |
| `operator_id` | `NULL` khi tự động, id bảo vệ khi bảo vệ chốt | như bên trái |
| `gate` | cổng của kiosk | cổng của kiosk |

`SUBJECT_NAME_UNKNOWN` và `ACCESS_METHOD_GATE_SCAN` đã có sẵn trong `AccessEvent` từ lần gộp bảng;
thêm `ACCESS_METHOD_FACE_SCAN` và `SUBJECT_TYPE_UNKNOWN` cạnh chúng.

Ràng buộc `access_tu_choi_phai_co_ly_do` chỉ áp cho `access_method = 'GATE_SCAN'`, nên `FACE_SCAN`
không bị chặn ở tầng DB — nhưng luồng vẫn **luôn** điền `note` khi từ chối, vì nhật ký không có lý
do thì vô dụng.

## 7. API

### 7.1 `ai-service` — nhận dạng thuần

```
POST   /api/v1/ai/face/enroll      form: resident_id, images[] (3–5)
       → { enrolled: 4, rejected: [{index: 2, reason: "khong thay mat"}], quality_avg: 0.82 }

POST   /api/v1/ai/face/identify    form: image (1 khung hình)
       → { faces: [ { bbox: [x,y,w,h], resident_id: "…"|null,
                      similarity: 0.61, liveness: 0.93, quality: 0.78 } ] }

DELETE /api/v1/ai/face/{resident_id}   → { deleted: 4 }
GET    /api/v1/ai/face/{resident_id}   → { count: 4, enrolled_at: "…" }
```

`identify` trả về **mọi** khuôn mặt thấy được trong khung, kể cả không khớp ai
(`resident_id: null`) — đó là cách "quét một lúc nhiều mặt" hoạt động.

### 7.2 `residence-service` — cổng cư dân (RESIDENT)

```
POST   /residents/me/faces     multipart 3–5 ảnh → gọi ai-service, cập nhật cờ
GET    /residents/me/faces     → { count, enrolledAt }
DELETE /residents/me/faces     → gọi ai-service xoá, reset cờ về 0
```

Gọi `ai-service` theo đúng khuôn `OcrService`: `HttpClient` thuần, URL lấy từ
`@Value("${ai.service.url:…}")`.

### 7.3 `access-service` — kiosk (SECURITY)

```
POST /security/face/identify   multipart: image, gate, direction
     → { faces: [ { bbox, residentId, fullName, apartmentCode,
                    similarity, liveness, decision, reason, pendingId? } ] }

POST /security/face/confirm    { pendingId, allow: true|false }
     → { decision, eventId }
```

`decision` ∈ `ALLOWED | DENIED | PENDING`. Chỉ khi `PENDING` mới có `pendingId`.

### 7.4 Gateway

`/api/v1/access/**` đã yêu cầu `hasRole("SECURITY")` — kiosk dùng được ngay, không sửa.

`/api/v1/ai/**` phải **chặn toàn bộ** ở gateway (`denyAll`). `ai-service` chỉ được gọi nội bộ giữa
các service: `residence-service` gọi thẳng `http://ai-service:8000/ocr/cccd`, không đi qua gateway.

Chặn **cả tiền tố**, không chỉ `/api/v1/ai/face/**`. Route `ai-service` có `StripPrefix=3`, nên:

| Đường gọi | Sau khi strip | Kết quả |
|---|---|---|
| `/api/v1/ai/face/enroll` | `/face/enroll` | 404 — không trúng endpoint nào |
| `/api/v1/ai/api/v1/ai/face/enroll` | `/api/v1/ai/face/enroll` | **trúng endpoint thật** |

Một luật chỉ chặn `/api/v1/ai/face/**` sẽ **bỏ lọt đường nhân đôi** ở dòng thứ hai. Đây không phải
suy đoán: bỏ luật `denyAll` ra thì ba test trong `GatewayErrorTest` chuyển từ 403 sang 503 — tức
request đã qua tầng phân quyền và thật sự đi tới `ai-service`.

Mức độ nghiêm trọng: `/api/v1/identity/auth/register` là công khai và luôn cấp vai trò `RESIDENT`,
nên **bất kỳ ai trên mạng** cũng tự đăng ký lấy token rồi gọi `enroll` với `resident_id` tuỳ ý —
đăng ký khuôn mặt mình vào hồ sơ người khác, xoá dữ liệu khuôn mặt của bất kỳ ai, hoặc dùng
`identify` để tra ngược danh tính cư dân từ một tấm ảnh.

Khi làm AI Agent (mục 8.2 của spec tổng) cần mở một đường riêng thì thêm luật hẹp **trước** dòng
`denyAll`, đừng nới lại cả tiền tố.

## 8. Giao diện

### 8.1 Cư dân — thêm mục vào trang quản lý hồ sơ

Cùng chỗ với ảnh đại diện và xác thực CCCD đã có. Mở webcam, chụp 3–5 ảnh ở các góc khác nhau,
hiện điểm chất lượng từng ảnh và lý do nếu bị từ chối. Có nút xoá toàn bộ dữ liệu khuôn mặt —
bắt buộc, vì đây là dữ liệu sinh trắc và cư dân phải rút lại được đồng ý.

### 8.2 Bảo vệ — màn kiosk mới

Toàn màn hình, luồng webcam trực tiếp, vẽ khung quanh từng khuôn mặt phát hiện được, màu theo
quyết định: xanh = cho phép, vàng = chờ xác nhận, đỏ = từ chối. Ô chờ xác nhận hiện ảnh đăng ký
cạnh khung hình hiện tại để bảo vệ so bằng mắt, kèm hai nút Cho phép / Từ chối.

Gửi khung hình 2 lần/giây bằng `canvas.toBlob()` chất lượng JPEG 0.7 — đủ cho nhận dạng, đủ nhẹ
để không nghẽn.

**Chiều ra/vào không suy đoán được từ hình ảnh.** Mỗi máy kiosk cấu hình cố định một chiều
(`IN` cho máy đặt ở cổng vào, `OUT` cho cổng ra) cùng với mã cổng, lưu trong `localStorage` và đặt
một lần khi lắp máy. Kiosk gửi kèm `gate` + `direction` trong mỗi khung hình. Một chung cư có lối
vào và lối ra chung thì đặt hai máy, hoặc bảo vệ gạt công tắc chiều trên màn — không đoán bằng
hướng chuyển động, vì việc đó cần theo vết đa khung (mục 11).

## 9. Kiểm thử

| Tầng | Cách |
|---|---|
| Áp ngưỡng | Hàm **thuần** `decide(similarity, liveness)` → bảng đầu vào/kết quả, không cần Spring |
| Chống lặp | `@DataJpaTest` trên Postgres thật, chèn `access_event` rồi quét lại trong/ngoài cửa sổ |
| Đăng ký | Mock `ai-service`, kiểm cờ `face_enrolled_count` và nhánh xoá |
| ai-service | `pytest` + bộ ảnh tự chụp: cùng người điểm cao, khác người điểm thấp, **ảnh in bị liveness chặn** |

**Chương thực nghiệm:** thu bộ dữ liệu 10–15 người × 10 ảnh, quét ngưỡng để vẽ FAR/FRR, chọn điểm
vận hành và giải thích vì sao chọn điểm đó. Đây là phần trả lời trực tiếp câu hỏi hội đồng chắc
chắn sẽ hỏi: "vì sao lấy 0.55?".

## 10. Điểm yếu đã biết, không che giấu

- **Chống giả chỉ chặn được ảnh phẳng.** Mặt nạ 3D, video phát lại trên màn hình cong, deepfake
  thời gian thực đều vượt qua được MiniFASNet. Ghi rõ trong phần hạn chế.
- **Thiên lệch dữ liệu.** ArcFace `w600k_r50` huấn luyện trên tập chủ yếu là người phương Tây;
  độ chính xác trên khuôn mặt người Việt sẽ thấp hơn con số công bố. Chương thực nghiệm phải đo
  trên dữ liệu người Việt thật chứ không trích dẫn số của tác giả mô hình.
- **Không theo vết.** Mỗi khung hình xử lý độc lập, nên một người đi ngang qua có thể sinh vài
  lượt nhận dạng rời rạc. Cửa sổ chống lặp giấu được triệu chứng chứ không giải quyết gốc.
- **Kiosk phải chạy HTTPS** mới gọi được `getUserMedia` (trừ `localhost`). Khi triển khai ngoài
  máy phát triển phải có chứng chỉ.
- **Fail-closed khi ai-service chết.** Cổng không tự cho qua và cũng không ghi `access_event` —
  không có danh tính thì không có gì để ghi. Bảo vệ chuyển sang quy trình tay. Đây là lựa chọn có
  chủ ý: cho qua khi hệ thống hỏng là lỗ hổng an ninh, còn chặn nhầm chỉ gây bất tiện.
- **Không có hạn lưu trữ cho vector.** Cư dân chuyển đi thì bản ghi `face_embedding` vẫn còn cho
  tới khi ai đó xoá tay. Cần nối vào sự kiện `resident.deactivated` ở vòng sau.

## 11. Ngoài phạm vi — vòng sau

Đọc RTSP từ `SecurityCamera` đã khai báo (bảng đã có sẵn `ip_address`, chưa dùng tới); theo vết
đa khung để gộp các lượt nhận dạng của cùng một người; nhận diện khách và shipper; phát hiện
bám đuôi (nhiều người vào sau một lần cho phép); nhận diện biển số; chạy GPU.
