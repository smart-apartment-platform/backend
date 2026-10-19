# Cửa tự động — Lát 2 (camera RTSP) + Lát 3 (giao diện) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development. Ba nhánh việc A/B/C chạy song song, chỉ nối với nhau qua **Contract** dưới đây. Steps dùng checkbox.

**Goal:** Camera IP (Tapo, hoặc camera giả RTSP) được ai-service tự đọc, kết quả đi qua Kafka tới access-service, cửa ghép cặp tự mở; bảo vệ có giao diện duyệt cửa, ghép camera, mở từ xa có video trực tiếp và chốt lượt quét vùng giữa.

**Architecture:** ai-service có `CameraManager` hỏi `GET /internal/cameras` 15 giây một lần, mỗi camera một `CameraWorker` đọc khung mới nhất 2 fps, gọi lại đúng hàm nhận dạng của `/identify`, publish `ai.recognition`. access-service tiêu thụ, dùng chung lõi quyết định với kiosk (`FaceScanService.xuLy`), PENDING đẩy WS `face.pending`. go2rtc phát lại RTSP thành ảnh cho bảo vệ xem; `CameraManager` đăng ký luồng vào go2rtc nên thêm camera không cần sửa cấu hình. Lát 1 đã có cửa, MQTT, `LuotDuocVao`.

**Tech Stack:** Spring Boot 3.5 / Java 21; Python 3.11, OpenCV, confluent-kafka 2.6.1, httpx; go2rtc 1.9.4; MediaMTX 1.9.3 + ffmpeg (camera giả); React 19 + Vite.

**Spec:** `docs/superpowers/specs/2026-10-18-camera-cua-tu-dong-design.md`. Lát 1: `docs/superpowers/plans/2026-10-19-cua-tu-dong-lat1-be.md`.

## Global Constraints

- Không commit/push trong lúc làm song song — người điều phối commit theo từng nhánh việc.
- Mỗi nhánh chỉ sửa đúng thư mục của mình (xem từng nhánh). Không sửa file của nhánh khác.
- Comment code tiếng Việt không dấu (Java/Python) như repo; chuỗi giao diện tiếng Việt có dấu.
- Test DB nháp cổng 55432; Redis cổng 56379; Kafka `localhost:29092`; Mosquitto 1883 (đang chạy).
- Không ghi ảnh hay vector khuôn mặt vào Kafka.

## Contract

### C1. `GET /internal/cameras` (access-service, gọi thẳng `http://access-service:8083`, KHÔNG qua gateway)

Query `type` tùy chọn (`RTSP`). Response:
```json
[{"id":"<uuid>","rtspUrl":"rtsp://user:pass@10.0.0.5:554/stream2","gate":"SANH_A","direction":"IN"}]
```
URL **đầy đủ** (có mật khẩu). Chỉ camera `type=RTSP` và `status <> 'MAINTENANCE'`.

### C2. `PATCH /internal/cameras/{id}/ket-noi` (ai-service → access-service)

Body `{"online":true,"lastFrameAt":"2026-10-19T09:12:03Z"}` (`lastFrameAt` có thể null). 204. Cập nhật `security_camera.truc_tuyen`, `khung_cuoi_luc`. ai-service gửi khi trạng thái đổi và tối đa 60 giây một lần khi đang online.

### C3. Kafka `ai.recognition` (ai-service → access-service), key = `cameraId`, value JSON:
```json
{"cameraId":"<uuid>","frameTs":"2026-10-19T09:12:03.120Z",
 "faces":[{"bbox":[x,y,rong,cao],"residentId":"<uuid>|null","similarity":0.82,"liveness":0.91}]}
```
Chỉ publish khi `faces` khác rỗng. access-service bỏ tin có `now - frameTs > face.rtsp.max-age-ms` (mặc định 3000).

### C4. Gateway: `/api/v1/access/internal/**` → `denyAll()`.

### C5. WebSocket `/ws/realtime` (khung `{type, data}` có sẵn)

| type | data |
|---|---|
| `door.state` | `DoorResponse` (Lát 1): `{id, deviceId, ten, trangThai, trucTuyen, dangKhoa, cuaDangMo, firmware, ip, lanCuoiThay, cameras[]}` |
| `face.pending` | `{pendingId, cameraId, cameraName, gate, direction, subjectName, apartmentCode, residentStatus, similarity, liveness, taoLuc}` — chỉ phát **một lần** cho mỗi `pendingId` |
| `face.decided` | `{pendingId, decision}` — khi bảo vệ chốt (`/face/confirm`) |

### C6. REST cho giao diện (qua gateway `/api/v1/access/...`, đã có từ Lát 1 trừ chú thích)

- `GET /security/doors` → `DoorResponse[]`; `PATCH /security/doors/{id}` `{ten, trangThai}`; `POST /security/doors/{id}/open` `{lyDo?}` (409 khi offline/vô hiệu).
- `GET/POST/PATCH/DELETE /security/cameras` — `CameraResponse` thêm `type, rtspUrl (đã che ***), gate, direction, doorId, trucTuyen`; `CameraRequest` thêm `type, rtspUrl, gate, direction, doorId`. Sửa camera gửi lại URL có `***` = giữ mật khẩu cũ.
- `GET /security/face/pending` **(mới)** → danh sách lượt đang chờ từ camera RTSP (cùng dạng `face.pending`), để màn hình mở sau vẫn thấy lượt đang chờ.
- `POST /security/face/confirm` `{pendingId, allow}` (đã có).

### C7. Xem video: go2rtc

- Tên luồng trong go2rtc = `cameraId`. `CameraManager` (ai-service) gọi `PUT {GO2RTC_URL}/api/streams?name=<cameraId>&src=<rtspUrl>` khi thêm/đổi camera, `DELETE ...?src=<cameraId>` khi xóa. `GO2RTC_URL` rỗng = bỏ qua.
- Giao diện lấy ảnh qua `/go2rtc/api/frame.jpeg?src=<cameraId>` (proxy cùng origin tới go2rtc:1984), làm mới mỗi 1 giây khi thẻ đang hiển thị.

---

## Nhánh A — access-service + gateway (chỉ sửa `backend/`)

### A1. Endpoint nội bộ camera
- `InternalCameraController` `/internal/cameras` (C1, C2). Repository: `findByTypeAndStatusNot("RTSP","MAINTENANCE")`; `SecurityCamera.ghiKetNoi(boolean online, Instant lastFrameAt)`.
- Test controller/service: chỉ trả RTSP, URL đầy đủ; PATCH cập nhật hai cột; id lạ → 404.
- Gateway `SecurityConfig`: thêm `.pathMatchers("/api/v1/access/internal/**").denyAll()` đặt **trước** luật `/api/v1/access/**`, kèm test gateway nếu module gateway có test cho luật tương tự `/resident/internal/**` (bắt chước đúng test đó).

### A2. Tách lõi quyết định của `FaceScanService`
- `nhanDang(anh, tenFile, gate, direction)` = `xuLy(goiAiNhanDang(anh, tenFile), gate, direction)`; `public List<AccessDto.FaceResult> xuLy(List<MatNhanDuoc> mats, String gate, String direction)` chứa toàn bộ phần còn lại, không đổi hành vi. Toàn bộ `FaceScanServiceTest` cũ phải PASS không sửa.
- `GET /security/face/pending`: `FaceScanService.dangChoTuCamera()` trả các lượt chờ còn hạn **có cameraId** (thêm `cameraId` nullable vào `ChoXacNhan`; kiosk để null). Thêm overload `xuLy(mats, gate, direction, cameraId)`.
- `xacNhan(...)` thành công → publish Spring event `FaceDecided(pendingId, decision)`; broadcaster đẩy WS `face.decided`.

### A3. Consumer `ai.recognition`
- `RecognitionListener` `@KafkaListener(topics = Topics.AI_RECOGNITION, groupId = "access-service")`: parse JSON (C3); JSON hỏng / camera không tồn tại / tin cũ → log + bỏ (không ném, không retry vô hạn). Tra camera → `xuLy(mats, cam.gate, cam.direction, cam.id)`. Với mỗi kết quả `PENDING` có `pendingId` chưa từng phát: publish `FacePending` → WS `face.pending` (C5). Nhớ id đã phát trong `ConcurrentHashMap` dọn theo TTL `face.pending-ttl-seconds`.
- `application.yml`: `face.rtsp.max-age-ms: 3000`.
- Test: tin hợp lệ gọi `xuLy` đúng gate/direction của camera; tin cũ bỏ; camera lạ bỏ; JSON hỏng không ném; PENDING phát đúng một lần qua nhiều khung; ALLOWED qua đường này vẫn mở cửa (đã có `LuotDuocVao`, chỉ cần verify `xuLy` được gọi).
- `realtime/FaceBroadcaster` (giống `DoorBroadcaster`) cho `face.pending` và `face.decided`.

### A4. Hoàn tất
- `./mvnw -q -pl access-service,api-gateway -am test` PASS toàn bộ. Báo cáo danh sách file + số test.

## Nhánh B — ai-service + hạ tầng camera (chỉ sửa `ai-service/`, `docker-compose*.yml` khối ai-service và service mới, `infra/go2rtc/`, `infra/mediamtx/`, `tools/camera-gia/`, `.env.example`)

### B1. Hàm nhận dạng dùng chung
- Trong `face_routes.py` tách `nhan_dang_anh(engine, du_lieu: bytes) -> list[dict]` (đúng logic vòng `faces` của `/identify`, dùng `_khoa_suy_luan` và `kho.identify`); `/identify` gọi lại nó. Test cũ PASS.

### B2. `camera_worker.py`
- `CameraWorker(threading.Thread, daemon)`: `cv2.VideoCapture(url, cv2.CAP_FFMPEG)`, đặt `CAP_PROP_BUFFERSIZE=1`; vòng `grab()` liên tục, `retrieve()` mỗi `1/CAMERA_FPS` giây (mặc định 2); lọc chuyển động rẻ (ảnh xám 160px, `absdiff` trung bình > `CAMERA_NGUONG_CHUYEN_DONG`, mặc định 2.0; khung đầu luôn qua; dù không chuyển động vẫn xử lý ít nhất mỗi 2 giây để người đứng yên vẫn được nhận); `cv2.imencode('.jpg')` → `nhan_dang_anh` → nếu có mặt: publish C3 (key cameraId, camelCase `residentId`). Mất luồng: thả capture, chờ backoff 1/2/5/10 giây, báo C2 offline; có khung lại → C2 online. Không ghi ảnh ra đĩa.
- `CameraManager`: luồng nền hỏi C1 mỗi `CAMERA_SYNC_GIAY` (15); camera mới → tạo worker + đăng ký go2rtc (C7); đổi URL → dừng/tạo lại; mất khỏi danh sách → dừng + xóa go2rtc. Lỗi mạng tới access-service: log, giữ nguyên worker hiện có.
- `main.py` lifespan: bật khi `CAMERA_WORKERS=1` (mặc định tắt — test không mở RTSP), dừng sạch khi tắt app.
- Kafka: `confluent-kafka==2.6.1` thêm vào `requirements.txt`; producer `KAFKA_BOOTSTRAP_SERVERS`; `ACCESS_INTERNAL_URL` (mặc định `http://localhost:8083`); `GO2RTC_URL` (mặc định rỗng).
- Test (pytest, không mạng thật): worker với `VideoCapture` giả lấy khung mới nhất và bỏ qua khi không có mặt; payload không có vector/ảnh, đúng khóa C3; manager thêm/đổi/xóa worker theo danh sách giả; backoff khi capture hỏng; go2rtc được gọi đúng.

### B3. Hạ tầng
- `docker-compose.infra.yml`: `go2rtc` (`alexxit/go2rtc:1.9.4`, cổng `${GO2RTC_HOST_PORT:-1984}:1984`, config `infra/go2rtc/go2rtc.yaml` tối thiểu: api listen :1984, không khai báo stream cứng); `mediamtx` (`bluenviron/mediamtx:1.9.3`, cổng 8554) dưới `profiles: ["camera-gia"]`.
- `docker-compose.yml` ai-service env: `CAMERA_WORKERS: ${CAMERA_WORKERS:-0}`, `ACCESS_INTERNAL_URL: http://access-service:8083`, `KAFKA_BOOTSTRAP_SERVERS: kafka:9092`, `GO2RTC_URL: http://go2rtc:1984`.
- `tools/camera-gia/phat.sh <anh-hoac-video> [ten-luong]`: dùng ffmpeg **trong container** (`docker run --rm --network host jrottenberg/ffmpeg:6.1-alpine ...` hoặc ffmpeg máy nếu có) lặp ảnh/video thành `rtsp://localhost:8554/<ten>` H.264; README ngắn tiếng Việt.
- Kiểm tra: `docker compose -f docker-compose.infra.yml --profile camera-gia up -d mediamtx go2rtc`, phát `ai-service/tests/fixtures/nguoi_a_1.jpg` (hoặc ảnh có mặt sẵn trong repo), `ffprobe`/OpenCV đọc được luồng; đăng ký luồng vào go2rtc bằng curl và lấy được `frame.jpeg`.
- Toàn bộ pytest ai-service PASS (dùng venv `ai-service/venv`).

## Nhánh C — frontend (chỉ sửa `frontend/`, cộng `infra/nginx/*` cho proxy go2rtc)

### C-1. API + kiểu
- `src/api/doors.ts` (C6 cửa), mở rộng `src/api/cameras.ts` (trường mới), `src/api/quetMat.ts` thêm `pending()` nếu cần. Hằng WS `door.state`, `face.pending`, `face.decided` trong `src/realtime/realtime.ts`.

### C-2. Tab "Cửa tự động" trong khu bảo vệ (`/security/cua`, theo cấu trúc `SecurityLayout` + các tab hiện có)
- **Chờ xác nhận** (trên cùng, chỉ hiện khi có): thẻ từ `GET /face/pending` + WS `face.pending`, gỡ khi `face.decided`/hết hạn 120 giây; hiện tên, căn hộ, trạng thái cư dân (MOVED_OUT tô đỏ), điểm, ảnh trực tiếp camera; nút **Cho vào** / **Chặn**.
- **Cửa chờ duyệt**: mã thiết bị, online, nút **Mở thử**, ô tên + **Duyệt**.
- **Các cửa**: thẻ mỗi cửa — tên, online/offline, khóa/mở khóa, cánh cửa đóng/mở (MC-38, ẩn nếu null), camera đang ghép, ảnh trực tiếp camera ghép đầu tiên loại RTSP, nút **Mở cửa** → hộp xác nhận trong trang (không dùng `confirm()`) có ô lý do → gọi open; thẻ chỉ chuyển "Đang mở" khi nhận `door.state` có `dangKhoa=false`. Nút **Vô hiệu**. Lỗi 409 hiện đúng thông báo backend.
- Cập nhật realtime qua `door.state`; tải lại khi WS nối lại (cơ chế reconnect có sẵn).
- Bố cục dùng được ở 400px.

### C-3. Form camera (`CameraManagementPage`)
- Thêm: Loại (Kiosk/RTSP); với RTSP: IP (dùng ô IP có sẵn), Tài khoản camera, Mật khẩu, Luồng (`stream2` mặc định, `stream1`), ô "Nhập URL đầy đủ" (camera hãng khác) — FE ghép `rtsp://user:pass@ip:554/streamX`. Sửa camera: hiện URL đã che, để trống mật khẩu = giữ cũ (gửi URL có `***`). Cổng (chuỗi, mặc định `CONG_CHINH`), Chiều (Vào/Ra), Cửa ghép (danh sách cửa `HOAT_DONG` + "Không ghép"). Bảng hiện loại, lối đi, cửa ghép, chấm trực tuyến.
- Mock (`src/mocks/api.ts`) cập nhật cho khớp kiểu nếu mock đang được dùng cho camera.

### C-4. Proxy go2rtc
- `vite.config.ts`: proxy `/go2rtc` → `process.env.VITE_GO2RTC_TARGET ?? 'http://localhost:1984'`, rewrite bỏ tiền tố. nginx (`infra/nginx/...`): `location /go2rtc/` → `http://go2rtc:1984/`. Component `AnhTrucTiep({cameraId})` tải `frame.jpeg` mỗi 1 giây khi hiển thị (IntersectionObserver), có trạng thái "Không có tín hiệu".

### C-5. Hoàn tất
- `npm run build` và `npm run lint` sạch. Chụp không bắt buộc. Báo cáo file + ảnh chụp nếu chạy được.

## Tích hợp (người điều phối)

1. Commit từng nhánh. 2. E2E: Postgres nháp + Kafka + Redis + Mosquitto + go2rtc + MediaMTX; ai-service venv (`CAMERA_WORKERS=1`, DB nháp có schema ai) — đăng ký khuôn mặt từ ảnh fixture cho một cư dân, phát chính ảnh đó qua RTSP, tạo camera RTSP ghép cửa giả → cửa giả MỞ; ảnh người lạ → không mở + cảnh báo; thêm camera thứ hai không khởi động lại. 3. Build FE, mở trang, chụp màn hình. 4. Ghi kết quả vào cuối file này.

## Kết quả (2026-10-19)

**Test:** access-service 245/245, api-gateway 37/37, ai-service pytest 119 pass / 4 skip, frontend `build` + `lint` sạch.

**Tích hợp thật** — access-service (`DOOR_DRIVER=mqtt`) + ai-service venv (`CAMERA_WORKERS=1`, model buffalo_l thật)
+ Kafka + Mosquitto + go2rtc + MediaMTX + cửa giả `ESP32-INT001`. Đăng ký khuôn mặt từ `nguoi_a_2.jpg`, phát
`nguoi_a_1.jpg` thành `rtsp://<IP-LAN>:8554/cam1` (camera RTSP ghép cửa, `SANH_A/IN`).

| Kịch bản | Kết quả |
|---|---|
| Camera RTSP → ai-service → Kafka → access-service → MQTT → cửa giả MỞ | ✅ 14 s sau khi bật ai-service (gồm nạp model) |
| Nhật ký `FACE_SCAN ALLOWED`, điểm 0.819, đúng cổng/chiều của camera | ✅ |
| Camera phát liên tục gần 1 phút → chiều IN vẫn chỉ 1 lượt, 1 lần mở | ✅ |
| `security_camera.truc_tuyen = true`, `khung_cuoi_luc` cập nhật (C2) | ✅ |
| `frame.jpeg` qua go2rtc theo `cameraId` → 200 image/jpeg | ✅ |
| Thêm camera thứ 2 (`SANH_A/OUT`, cùng cửa) khi đang chạy → 17 s sau cửa mở, không khởi động lại gì | ✅ |
| Xóa khuôn mặt (người lạ) → `DENIED UNKNOWN` cả 2 camera, cảnh báo `NGUOI_LA` gộp, cửa KHÔNG mở | ✅ |
| Giao diện: tab Cửa tự động, form camera RTSP — kiểm bằng Playwright với API giả (400px, 1280px, lỗi 500, 409) | ✅ |

**Lệch so với plan / cần biết:**
- bbox trong `ai.recognition` là `[x, y, rộng, cao]` như `/identify` (access chỉ chuyển tiếp) — đã sửa contract C3.
- Tên DTO: `AccessDto.FacePendingResponse` (event Spring là `FacePending`); tên camera tra ở controller/listener.
- nginx chỉ mở `GET /go2rtc/api/frame.jpeg` — mở cả `/go2rtc/` sẽ lộ URL RTSP kèm mật khẩu qua `/api/streams`.
  Ảnh vẫn xem được không cần đăng nhập nếu biết UUID camera — giới hạn đã biết, cần xác thực ở nginx/gateway sau.
- go2rtc cần thư mục config ghi được (PUT/DELETE trả 400 nếu read-only): compose chép mẫu sang volume lúc khởi động.
- ai-service chạy ngoài Docker còn MediaMTX/go2rtc trong Docker: URL camera phải dùng IP LAN, không dùng `localhost`.
- frontend là repo git riêng: commit ở nhánh `feat/fe-cua-tu-dong` của repo `frontend/`.
- **Chưa kiểm**: giao diện chạy với backend + WebSocket thật qua gateway; firmware biên dịch bằng toolchain ESP32.
