# Camera IP + cửa tự động (ghép cặp camera ↔ cửa)

**Ngày:** 2026-10-18
**Phạm vi:** `ai-service` tự đọc RTSP từ camera IP (Tapo C200), `access-service` ra quyết định như cũ
rồi mở cửa thật qua MQTT tới ESP32 + relay + khóa chốt điện. Mỗi camera ghép với một cửa; thêm cổng
mới chỉ là cắm thiết bị và ghép cặp trên giao diện — không sửa code, không khởi động lại dịch vụ.
**Repo:** backend + `ai-service` + `frontend/` + thư mục mới `firmware/door-esp32/`.
**Hiện thực:** ADR-0008 (mục 11, 12 Bảng chốt kiến trúc) và mục 7.1, 7.4 của
`docs/kien-truc-he-thong.md`. Thêm hạ tầng MQTT → [ADR-0013](../../adr/0013-mqtt-dieu-khien-cua.md).

---

## 1. Vấn đề

- Mô tả đề tài yêu cầu "**tự động mở cổng**". Hiện chưa có gì mở cửa: quyết định ALLOWED chỉ thành
  một dòng `access_event`. Interface điều khiển cổng ở mục 7.4 kiến trúc chưa được viết.
- Khuôn mặt hiện chỉ đi qua kiosk trình duyệt (`getUserMedia` → `POST /security/face/identify`).
  Mục 11 kiến trúc chốt "`ai-service` tự đọc RTSP", spec khuôn mặt 2026-09-17 mục 11 để lại phần này
  cho vòng sau. Bảng `security_camera` có `ip_address` nhưng chưa ai dùng.
- Muốn mở rộng: thêm cổng = thêm phần cứng + cấu hình, không phải thêm code.

## 2. Quyết định

| Câu hỏi | Chọn | Lý do |
|---|---|---|
| Ai đọc RTSP | **`ai-service`**, mỗi camera một luồng | Đúng ADR-0008. Camera chạy không cần mở trình duyệt — điều kiện để "chỉ cắm thêm camera". |
| Kết quả nhận dạng sang access | **Kafka `ai.recognition`** (topic đã có trong `Topics`) | Đúng sơ đồ 7.1. Bất đồng bộ: ai-service không chờ ai, access xử lý theo thứ tự từng camera (key = `cameraId`). |
| Ai ra quyết định | **Vẫn `FaceScanService`**, tách lõi dùng chung cho kiosk và RTSP | "Nơi duy nhất ra quyết định" (spec khuôn mặt mục 2.2). Hai đường vào, một bộ ngưỡng, một cơ chế chống lặp. |
| Giao thức tới cửa | **MQTT (Mosquitto)** | Thiết bị chỉ cần kết nối ra ngoài, server không cần biết IP từng cửa; LWT cho biết cửa mất điện. Mục 7.4 đã ghi "relay qua HTTP/MQTT". |
| Tên interface | **`DoorActuator`**, không phải `GateController` như mục 7.4 | Tên `GateController` đã bị REST controller cổng khách dùng (`GateController.java`). Vai trò giữ nguyên: tầng nghiệp vụ không biết có ESP32. |
| Hiện thực mặc định | **`SimulatedDoorActuator`**, `door.driver=mqtt` mới dùng phần cứng | Dev/test/CI không cần broker; đúng câu chốt 7.4 "thay bằng driver relay thật không sửa nghiệp vụ". |
| Thời điểm mở cửa | **Sau khi `access_event` COMMIT** (`AFTER_COMMIT`) | Cùng lý lẽ với `AlertBroadcaster`: không bao giờ mở cửa cho một lượt mà nhật ký rollback. |
| Ghép cặp | **`security_camera.door_id` → `door_device`** (nhiều camera : một cửa) | Một cửa thường có camera chiều VÀO và camera chiều RA. Camera chưa ghép thì vẫn ghi nhật ký, không mở gì. |
| Thiết bị mới | **Tự khai báo** qua MQTT, vào trạng thái `CHO_DUYET` | Không phải nhập tay mã thiết bị; nhưng chưa duyệt thì không bao giờ nhận lệnh. |
| Thêm camera không khởi động lại | **ai-service hỏi danh sách camera mỗi 15 giây** | Đơn giản hơn một topic cấu hình; 15 giây trễ là chấp nhận được với thao tác lắp đặt. |
| Ảnh cho bảo vệ chốt vùng giữa | **Xem trực tiếp qua go2rtc**, không đẩy ảnh qua Kafka | Không để ảnh mặt nằm trong log Kafka suốt thời gian lưu giữ (cùng lý lẽ spec khuôn mặt mục 2.1). |

## 3. Luồng

```
Tapo C200 ──RTSP──► ai-service CameraWorker (1–2 fps, lọc chuyển động)
                       │ identify() sẵn có — trả residentId/similarity/liveness, KHÔNG quyết định
                       ▼ Kafka ai.recognition  (key = cameraId)
                    access-service RecognitionListener
                       │ bỏ tin cũ hơn 3 giây
                       │ tra camera → gate, direction, door
                       ▼ FaceScanService.xuLy(...)  (lõi chung với kiosk)
                       │ ALLOWED + dòng nhật ký MỚI được ghi
                       ▼ AFTER_COMMIT → DoorOpenListener → DoorActuator.open(door, 3s)
                    MqttDoorActuator ──MQTT srp/door/{deviceId}/cmd──► ESP32 → relay → khóa
                    ESP32 ──srp/door/{deviceId}/state (retained)──► DoorStateListener → WS door.state
```

**Cửa tra theo lối đi (gate, direction)**, không theo `cameraId`: camera ghép với cửa chính là khai
báo "lối đi này mở cửa kia", và một lối đi chỉ được ghép với **một** cửa (API camera chặn ghép trùng).
Kiosk không phải gửi thêm gì: kiosk ở `CONG_CHINH`/`IN` mở đúng cửa đã ghép với camera cùng cổng/chiều.
Nhờ vậy không phải luồn `cameraId` qua luồng chờ bảo vệ chốt.

**Chỉ mở khi có dòng nhật ký mới.** `ghiNeuChuaTrung` đã quyết định khung nào được ghi (cửa sổ chống
lặp 30 giây). Lệnh mở bám theo đúng quyết định đó: người đứng 10 giây trước camera (~20 khung) → một
dòng nhật ký → một lệnh mở. Bảo vệ bấm "Cho vào" ở `/face/confirm` cũng đi qua `ghiNeuChuaTrung`, nên
cũng mở cửa.

## 4. Dữ liệu — `V9__camera_cua_tu_dong.sql` (access)

### 4.1 Bảng mới `door_device`

| Cột | Kiểu | Ghi chú |
|---|---|---|
| `id` | uuid PK | |
| `device_id` | varchar(40) not null unique | `ESP32-` + 6 ký tự cuối MAC, thiết bị tự báo |
| `ten` | varchar(120) | Người duyệt đặt, vd "Cửa sảnh A" |
| `trang_thai` | varchar(20) not null | CHECK `CHO_DUYET`, `HOAT_DONG`, `VO_HIEU` |
| `truc_tuyen` | boolean not null default false | Từ `state.online` / LWT |
| `dang_khoa` | boolean | Từ `state.locked` |
| `cua_dang_mo` | boolean | Từ cảm biến MC-38, null nếu không lắp |
| `firmware` | varchar(40) | |
| `ip` | varchar(60) | Chỉ để hiển thị |
| `lan_cuoi_thay` | timestamptz | |
| `tao_luc`, `cap_nhat_luc` | timestamptz not null | |

Chỉ cửa `HOAT_DONG` mới được gửi lệnh tự động. Ngoại lệ duy nhất: "Mở thử" từ màn duyệt được gửi tới
cửa `CHO_DUYET` (do người bấm, có ghi nhật ký). `VO_HIEU` = gỡ thiết bị khỏi hệ thống nhưng giữ lịch sử.

### 4.2 Thêm cột vào `security_camera`

| Cột | Kiểu | Ghi chú |
|---|---|---|
| `type` | varchar(10) not null default `'KIOSK'` | CHECK `RTSP`, `KIOSK`. Dòng cũ thành KIOSK |
| `rtsp_url` | varchar(300) | Bắt buộc khi `type = RTSP` (CHECK) |
| `gate` | varchar(50) not null default `'CONG_CHINH'` | Ghi vào `access_event.gate` |
| `direction` | varchar(3) not null default `'IN'` | CHECK `IN`, `OUT` — chiều không suy ra được từ hình (spec khuôn mặt 8.2) |
| `door_id` | uuid null → `door_device(id)` | null = chưa ghép |
| `truc_tuyen` | boolean not null default false | ai-service báo |
| `khung_cuoi_luc` | timestamptz | ai-service báo |

`ip_address` giữ nguyên NOT NULL (form camera hiện có vẫn bắt buộc).

**Mật khẩu trong `rtsp_url`:** API công khai trả URL đã che (`rtsp://user:***@host/...`). Chỉ endpoint
nội bộ trả URL đầy đủ. Khi sửa camera, gửi URL có `***` nghĩa là giữ mật khẩu cũ.

### 4.3 Cảnh báo mới

Thêm `CUA_MAT_KET_NOI` (mức `CAO`) vào CHECK `security_alert.loai`. Sinh khi lượt ALLOWED cần mở một
cửa đang `truc_tuyen = false`, hoặc khi nhận LWT offline của cửa `HOAT_DONG`. `dinh_danh = device_id`,
gộp 60 giây như các cảnh báo khác.

## 5. Hợp đồng giữa các phần

### 5.1 Kafka `ai.recognition` (ai-service → access)

```json
{
  "cameraId": "6f1c…",
  "frameTs": "2026-10-18T09:12:03.120Z",
  "faces": [
    { "bbox": [x1, y1, x2, y2], "residentId": "…|null", "similarity": 0.82, "liveness": 0.91 }
  ]
}
```

- Key = `cameraId` (giữ thứ tự từng camera). Chỉ publish khi `faces` khác rỗng.
- **Không có vector, không có ảnh.**
- access bỏ tin có `now − frameTs > 3s` (cấu hình `face.rtsp.max-age-ms`), ghi log DEBUG: mở cửa khi
  người đã đi qua còn tệ hơn không mở.

### 5.2 MQTT

| Topic | Chiều | Payload | QoS / retain |
|---|---|---|---|
| `srp/door/{deviceId}/cmd` | access → ESP32 | `{"cmdId":"uuid","holdMs":3000,"expiresAt":1792375970}` (epoch giây) | 1 / không |
| `srp/door/{deviceId}/state` | ESP32 → access | `{"online":true,"locked":true,"doorOpen":false,"fw":"1.0.0","ip":"…"}` | 1 / **có** |
| (LWT trên `…/state`) | broker → access | `{"online":false}` | 1 / có |

- `expiresAt` = lúc gửi + 5 giây. ESP32 đồng bộ giờ qua NTP; bỏ lệnh hết hạn hoặc trùng `cmdId` cuối.
- `holdMs` bị ESP32 kẹp trong `[500, 10000]`.
- **Relay tự tắt bằng timer trên ESP32**, không chờ lệnh đóng: rớt mạng giữa chừng thì cửa vẫn khóa lại.
- ACL Mosquitto (`infra/mosquitto/acl`):
  ```
  user srp-access
  topic readwrite srp/door/#
  user srp-door
  pattern read  srp/door/%c/cmd
  pattern write srp/door/%c/state
  ```
  Thiết bị dùng chung tài khoản `srp-door`, `clientId = deviceId` → mỗi thiết bị chỉ đọc lệnh của
  chính nó. Giới hạn đã biết: ai có mật khẩu `srp-door` giả được `clientId` thiết bị khác (xem mục 10).

### 5.3 Endpoint

| Endpoint | Ai gọi | Ghi chú |
|---|---|---|
| `GET /internal/cameras?type=RTSP` | ai-service | `[{id, rtspUrl, truc_tuyen}]` có URL đầy đủ |
| `PATCH /internal/cameras/{id}/ket-noi` | ai-service | `{online, lastFrameAt}` — chỉ gửi khi đổi trạng thái hoặc 60 giây một lần |
| `GET /security/doors` | SECURITY | Danh sách cửa + trạng thái |
| `PATCH /security/doors/{id}` | SECURITY | `{ten, trangThai}` — duyệt / vô hiệu |
| `POST /security/doors/{id}/open` | SECURITY | Mở từ xa; body `{lyDo}` (tùy chọn, ≤ 200 ký tự). Ghi `access_event` `access_method = MANUAL_OPEN`, `operator_id` = người bấm, `note` = lý do. Cửa offline → 409 kèm lý do, không ghi nhật ký mở |
| `POST/PATCH /security/cameras` | SECURITY | Thêm `type, rtspUrl, gate, direction, doorId` vào `CameraRequest` |

Gateway: thêm `/api/v1/access/internal/**` → `denyAll()`, cùng cách đang chặn
`/api/v1/residence/resident/internal/**`. ai-service gọi thẳng `access-service:8083`, không qua gateway.

### 5.4 WebSocket (`/ws/realtime`, khung `{type, data}` có sẵn)

| `type` | Khi nào | `data` |
|---|---|---|
| `door.state` | Cửa đổi online/khóa/mở | `door_device` dạng DTO |
| `face.pending` | Lượt RTSP rơi vào vùng giữa | `{pendingId, cameraId, gate, direction, ten, canHo, similarity, liveness}` |
| `face.decided` | Lượt chờ đã được chốt / hết hạn | `{pendingId, decision}` — các màn bảo vệ khác gỡ thẻ |

Kiosk vẫn nhận `PENDING` trong response HTTP như cũ; `face.pending` chỉ cho đường RTSP.

## 6. ai-service

- `camera_worker.py`:
  - `CameraWorker(threading.Thread)` — một camera một luồng. Gọi `grab()` liên tục để xả bộ đệm, chỉ
    `retrieve()` mỗi 500ms → luôn xử lý **khung mới nhất** (OpenCV đọc RTSP mặc định dồn bộ đệm, trễ
    2–5 giây).
  - Lọc chuyển động rẻ (khác biệt khung xám thu nhỏ) trước khi gọi `identify`.
  - Mất kết nối → thử lại với backoff 1, 2, 5, 10 giây (tối đa 10).
  - `identify` đi qua **cùng khóa tuần tự** với route HTTP (`_detect_tuan_tu` trong `face_routes.py`):
    engine InsightFace không an toàn đa luồng.
- `CameraManager`: hỏi `/internal/cameras` mỗi 15 giây, bật worker cho camera mới, dừng worker cho camera
  bị xóa hoặc đổi URL. Chạy trong `lifespan`, bật bằng `CAMERA_WORKERS=1` (mặc định tắt — test không
  được mở RTSP thật, cùng lý do `FACE_PRELOAD`).
- Producer Kafka: thêm `confluent-kafka` vào `requirements.txt` (chốt phiên bản trong plan).
- Biến môi trường: `ACCESS_INTERNAL_URL`, `KAFKA_BOOTSTRAP_SERVERS`, `CAMERA_FPS` (mặc định 2).

## 7. access-service

| Lớp | Việc |
|---|---|
| `DoorActuator` | `void open(DoorDevice door, Duration hold)` |
| `SimulatedDoorActuator` | Mặc định. Log + phát `door.state` giả (mở 3 giây rồi khóa) để UI demo được không cần phần cứng |
| `MqttDoorActuator` | `door.driver=mqtt`. Eclipse Paho, tự kết nối lại, publish QoS 1 |
| `DoorStateListener` | Subscribe `srp/door/+/state`. `deviceId` lạ → tạo `door_device` `CHO_DUYET`. Đổi trạng thái → WS `door.state`; offline của cửa `HOAT_DONG` → cảnh báo |
| `RecognitionListener` | `@KafkaListener(ai.recognition)`, bỏ tin cũ, tra camera, gọi lõi `FaceScanService` |
| `FaceScanService` | Tách lõi `nhanDang` thành `xuLy(List<MatNhanDuoc>, NguCanh)`; `NguCanh = {gate, direction, cameraId}`. `ghiNeuChuaTrung` phát `AccessAllowed(eventId, cameraId)` khi ghi một dòng ALLOWED |
| `DoorOpenListener` | `@TransactionalEventListener(AFTER_COMMIT)` trên `AccessAllowed`: camera → cửa `HOAT_DONG` → `open(3s)`; cửa offline → cảnh báo `CUA_MAT_KET_NOI` |
| `DoorController` | Các endpoint `/security/doors/**` |
| `InternalCameraController` | Các endpoint `/internal/cameras/**` |

Lỗi MQTT khi publish **không** được làm hỏng luồng quét: nhật ký đã commit, chỉ log ERROR + cảnh báo.

Cấu hình mới: `door.driver` (`simulated`|`mqtt`), `door.hold-ms` (3000), `mqtt.uri`, `mqtt.username`,
`mqtt.password`, `face.rtsp.max-age-ms` (3000).

## 8. Firmware — `firmware/door-esp32/door-esp32.ino`

Arduino IDE, thư viện WiFiManager (tzapu), PubSubClient, ArduinoJson. **Một bản cho mọi cửa.**

- `deviceId = "ESP32-" + 6 ký tự cuối MAC`.
- Lần đầu (hoặc giữ nút BOOT 5 giây): phát WiFi `SRP-Door-Setup`, trang cấu hình nhập WiFi + địa chỉ
  broker + mật khẩu `srp-door`. Lưu vào flash.
- Khởi động: relay **LOW (khóa)** trước mọi thứ khác → WiFi → NTP → MQTT (LWT) → publish `state`
  retained → subscribe `cmd`.
- Nhận lệnh: kiểm tra `expiresAt`, `cmdId`, kẹp `holdMs` → relay HIGH, hẹn giờ tắt. Publish `state`.
- `loop()`: tới giờ thì tắt relay; MC-38 đổi trạng thái (chống dội 50ms) → publish `state`; mất MQTT →
  kết nối lại mỗi 5 giây, relay vẫn theo timer.
- Chân: relay GPIO26, MC-38 GPIO27 (`INPUT_PULLUP`).

Kèm `firmware/door-esp32/README.md`: sơ đồ đấu dây, cách nạp, cách vặn LM2596 về 5V trước khi cắm ESP32.

## 9. Frontend

- **Quản lý camera:** thêm loại (RTSP/KIOSK), cổng, chiều vào/ra, chọn cửa ghép cặp (chỉ liệt kê cửa
  `HOAT_DONG`), đèn trực tuyến. Người dùng **không phải tự gõ URL RTSP**: form hỏi IP, tài khoản camera,
  mật khẩu, luồng (mặc định `stream2`) rồi FE ghép thành `rtsp://user:pass@ip:554/stream2`. Ô "Nhập URL
  đầy đủ" cho camera hãng khác. Backend vẫn chỉ nhận `rtspUrl`.
- **Trang mới "Cửa tự động"** (SECURITY): bảng cửa với trực tuyến / khóa / cửa mở, camera đang ghép;
  khu "Cửa chờ duyệt" (đặt tên + duyệt + nút **"Mở thử"** để chắc đúng cửa vừa lắp trước khi duyệt);
  nút "Mở thủ công" có hộp xác nhận. Cập nhật qua `door.state`.
- **Mở cửa từ xa:** mỗi cửa có thẻ gồm video trực tiếp của camera ghép cặp (go2rtc), trạng thái và nút
  "Mở cửa". Bấm → hộp xác nhận (tên cửa + ô lý do) → gọi `/security/doors/{id}/open` → thẻ chuyển
  "Đang mở" khi nhận `door.state`, không đổi theo response HTTP (response chỉ nghĩa là lệnh đã gửi). Bố
  cục dùng được trên điện thoại. "Từ xa" = bất cứ đâu vào được web: cùng LAN khi demo, qua internet khi
  triển khai lên máy chủ công khai. MQTT vẫn chỉ chạy trong LAN — lệnh đi web → gateway → access-service
  → Mosquitto.
- **Màn bảo vệ:** thẻ chờ xác nhận từ `face.pending` kèm video trực tiếp của camera đó (go2rtc, phát
  bằng `<video>`, không chụp khung nên không vướng CORS canvas); bấm Cho vào / Chặn gọi `/face/confirm`.

go2rtc chạy trong compose, đọc cùng danh sách camera qua file cấu hình sinh từ `/internal/cameras`
— hoặc nếu tốn công, khai báo tay trong `infra/go2rtc/go2rtc.yaml` cho bản demo (quyết trong plan).

## 10. An toàn và giới hạn đã biết

- **Thiết bị không tự quyết.** Chiếm được ESP32 cũng không tự cho mình vào: nó chỉ mở khi có lệnh hợp lệ,
  còn hạn, đúng topic của nó.
- **Chống phát lại:** `expiresAt` 5 giây + `cmdId` trùng. Không chống được kẻ có mật khẩu broker tự tạo
  lệnh mới — vì vậy broker chỉ mở trong LAN, không publish cổng 1883 ra internet.
- **Chưa có TLS cho MQTT** và **dùng chung một tài khoản thiết bị.** Chấp nhận cho demo trong LAN; bản
  triển khai thật cần mật khẩu riêng từng thiết bị + TLS 8883. Ghi vào báo cáo như hướng phát triển.
- **Fail-secure vs fail-safe:** khóa chốt LY-03 mất điện vẫn khóa (an ninh) — chỉ dùng demo. Cửa thật
  dùng khóa hít, mất điện tự nhả (PCCC), kèm nút Exit đấu cứng không qua ESP32.
- **ai-service sập** → không có `ai.recognition`, cửa không mở, kiosk + bảo vệ mở thủ công vẫn chạy.
  Đúng nguyên tắc spec khuôn mặt: hỏng thì chặn, không cho qua.
- **Ngưỡng nhận diện đo trên webcam.** Tapo góc rộng, hồng ngoại ban đêm → phải chạy lại
  `ai-service/eval` với ảnh Tapo trước khi tin các ngưỡng 0.55 / 0.40 / 0.60.

## 11. Kiểm thử

**Unit (access):**
- ALLOWED ghi dòng mới → đúng một lệnh `open`; khung tiếp theo trong cửa sổ chống lặp → không lệnh.
- DENIED, PENDING → không lệnh. Bảo vệ chốt Cho vào → một lệnh; chốt Chặn → không lệnh.
- Camera chưa ghép cửa / cửa `CHO_DUYET` / `VO_HIEU` → không lệnh, vẫn ghi nhật ký.
- Cửa offline → không lệnh, có cảnh báo `CUA_MAT_KET_NOI`.
- Transaction rollback → không lệnh.
- Tin `ai.recognition` cũ hơn 3 giây → bỏ, không ghi nhật ký.
- `MqttDoorActuator` ném lỗi → luồng quét không lỗi.
- `DoorStateListener`: deviceId lạ → `CHO_DUYET`; LWT → `truc_tuyen = false`.
- API camera không bao giờ trả mật khẩu RTSP.

**Unit (ai-service):** `CameraManager` thêm/dừng/khởi động lại worker theo danh sách; worker luôn lấy khung
mới nhất (VideoCapture giả); không publish khi không có mặt; payload không có vector.

**Đầu cuối không cần phần cứng** (DB nháp + cổng riêng, vì DB dev dùng chung đang lệch migration):
MediaMTX + ffmpeg phát video khuôn mặt thành `rtsp://localhost:8554/cam1`; một script Python đóng vai
ESP32 qua MQTT (đăng ký `state`, nhận `cmd`, ghi lại lệnh).

| Kịch bản | Mong đợi |
|---|---|
| Video cư dân đã đăng ký | Đúng một `cmd` trong 1,5 giây; nhật ký ALLOWED |
| Video người lạ | Không `cmd`; cảnh báo `NGUOI_LA` |
| Điểm vùng giữa | WS `face.pending`; bảo vệ chốt Cho vào → một `cmd` |
| Camera chưa ghép cửa | Nhật ký có, không `cmd` |
| Tắt ESP32 giả | WS `door.state` offline; lượt ALLOWED sau đó sinh cảnh báo |
| Thêm camera 2 + cửa giả 2, ghép trên UI | Chạy trong 15 giây, **không khởi động lại dịch vụ nào** |

**Phần cứng thật:** nạp firmware, ghép cặp, đo độ trễ từ lúc đứng vào khung hình tới khi khóa nhả
(mục tiêu < 1,5 giây), thử ngày và đêm.

## 12. Ngoài phạm vi

Mở cửa cho khách bằng QR (`ScanService`) — cùng `AccessAllowed`, nối ở vòng sau; nhận diện biển số và
barrier xe; TLS MQTT và mật khẩu riêng từng thiết bị; cập nhật firmware từ xa (OTA); go2rtc tự đồng bộ
camera nếu plan chọn khai báo tay; phát hiện bám đuôi.
