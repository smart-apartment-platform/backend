# Triển khai tại chỗ — camera Tapo C210, ESP32 và truy cập từ xa

> Viết 2026-11-10, đối chiếu với mã trên `main` (`c6eea07`). Thông số camera lấy từ datasheet và cộng đồng
> người dùng, **phải đo lại trên máy thật** (mục 3.2). Con số hiệu năng là ước lượng, không phải số đo.

## 1. Hình dạng triển khai

Camera và ESP32 nằm trong LAN, máy chủ trên cloud không với tới được. Vì vậy **cả stack chạy trên một máy
đặt tại tòa nhà**, và người dùng ở xa vào qua tunnel HTTPS:

```
Người dùng ở xa ──HTTPS──> Tailscale Funnel / Cloudflare Tunnel ──(máy chủ tự kết nối ra)──┐
                                                                                         ▼
┌──────────────────────────── LAN tòa nhà (router riêng) ──────────────────────────────────┐
│  Máy chủ (Docker)                                                                        │
│   nginx :80 ─> gateway ─> các service        go2rtc ──RTSP stream1──> Tapo C210 (Wi-Fi)  │
│   ai-service ──rtsp://go2rtc:8554/<id>──┘    mosquitto :1883 <──MQTT── ESP32 ──> relay → khóa │
│  Kiosk (máy tính bảng, webcam trình duyệt) ──HTTPS──> domain tunnel                       │
└──────────────────────────────────────────────────────────────────────────────────────────┘
```

Nguyên tắc: **chỉ go2rtc được nối thẳng vào camera.** ai-service, web và app đều lấy hình qua go2rtc
(`GO2RTC_RTSP`, commit `b0825ad`).

## 2. Mạng

| Việc | Lý do |
|---|---|
| Dùng **router riêng** của nhóm, không dùng Wi-Fi trường/chung cư | Wi-Fi công cộng hay bật *AP/client isolation*: các thiết bị không thấy nhau, máy chủ không mở được RTSP và ESP32 không tới được 1883 |
| Không dùng hotspot iPhone (`172.20.10.x`) cho bản chạy thật | Giới hạn số thiết bị, IP đổi mỗi lần bật, mất mạng khi điện thoại rời đi |
| Router phải phát **2.4 GHz** (tách SSID nếu được) | C210 và ESP32 **chỉ có 2.4 GHz**. C210 không có cổng LAN, nên mọi đứt gãy Wi-Fi đều thành khung hình xám hoặc mất luồng |
| Đặt **DHCP reservation** cho camera, ESP32, máy chủ, kiosk | URL RTSP lưu IP camera; ESP32 lưu IP máy chủ (cấu hình qua `SRP-Door-Setup`). Đổi IP là hỏng im lặng |
| Router cách camera và ESP32 tối đa 1 tường | Luồng 1080p cần khoảng 1–2 Mbps ổn định; Wi-Fi yếu làm vỡ khung hình và nhận diện sai |
| Máy chủ bật đồng bộ giờ (NTP) | ESP32 bỏ lệnh nếu giờ máy chủ lệch quá 5 giây (`expiresAt`); access-service bỏ kết quả nhận diện cũ hơn 3 giây |
| Mở UDP 123 ra Internet cho ESP32 | ESP32 cần NTP mới chấp nhận lệnh mở cửa |

## 3. Camera Tapo C210

### 3.1. Cài đặt trong app Tapo (làm một lần)

1. *Cài đặt nâng cao → Tài khoản camera*: tạo tài khoản RTSP. Tài khoản này **khác** tài khoản TP-Link ID.
   Nên đặt mật khẩu không có `? # @ /`. Code đã mã hóa các ký tự này (`f72abd0`), nhưng tránh được vẫn đỡ rủi ro.
2. **Tắt** *Theo dõi chuyển động*, *Tuần tra* và *Chế độ riêng tư*. Camera xoay hướng khác hoặc che ống kính là cổng mất nhận diện mà không báo lỗi.
3. Gắn camera ngược trên trần thì bật **Lật ảnh**. Ảnh lộn ngược thì SCRFD gần như không phát hiện được mặt.
4. **Tắt tự cập nhật firmware.** Đã có bản firmware Tapo làm hỏng RTSP. Chỉ cập nhật khi có thời gian thử lại.
5. Nếu thẻ SD, Tapo Care và RTSP không chạy được cùng nhau thì chỉ giữ hai trong ba. Theo FAQ của Tapo, không bật được đồng thời cả ba; nên tắt Tapo Care.
6. Chất lượng video trong app để mức cao nhất.

### 3.2. Luồng và độ phân giải: đo trước khi tin

Theo nguồn cộng đồng, RTSP **không** phát 2K: `stream1` khoảng 1920×1080, `stream2` khoảng 640×360. Riêng phần
cứng v3 có thể cho `stream2` cao hơn. Cần đo trên máy thật:

```bash
docker run --rm --network srp-net linuxserver/ffmpeg -rtsp_transport tcp -i rtsp://go2rtc:8554/<cameraId> -t 1 -f null - 2>&1 | grep Video
```

Giới hạn số kết nối RTSP không có tài liệu chính thức. Một người dùng đo được tối đa 1 `stream1` + 2 `stream2`.
go2rtc mở **một** kết nối tới camera cho mỗi tên luồng, nên với thiết kế hiện tại mỗi camera chỉ tốn 1 kết nối.
Không được để app Tapo xem trực tiếp liên tục trong lúc demo, vì app cũng chiếm một kết nối.

### 3.3. Camera cổng phải dùng `stream1`

Nhận diện cần mặt có cạnh ngắn **≥ 60 px** (`CANH_MAT_TOI_THIEU`). Điểm chất lượng chỉ đạt tối đa khi mặt
≥ 160 px (`quality = det_score × min(1, cạnh/160)`). Ước lượng kích thước mặt (rộng khoảng 15 cm), giả sử góc
ngang khoảng 85°:

| Luồng | Mặt ≈ 60 px khi đứng cách | Mặt ≈ 160 px khi đứng cách |
|---|---|---|
| `stream1` 1920×1080 | ~2,5 m | ~1,0 m |
| `stream2` 640×360 | ~0,9 m | không đạt |

→ Camera cổng (`CongForm`) chọn `stream1`, và vị trí đứng nhận diện cách camera **0,8–1,5 m**.
Camera an ninh chỉ để xem thì chọn `stream2`, đỡ băng thông upload khi người ở xa xem (mục 7).

Đo thật: mở `/go2rtc/api/frame.jpeg?src=<id>` khi có người đứng ở vạch, rồi đo bề rộng mặt bằng pixel.

### 3.4. Lắp đặt và ánh sáng (ảnh hưởng nhiều nhất tới tỉ lệ nhận đúng)

- **Chiều cao 1,6–1,9 m, chúc xuống tối đa khoảng 15°.** ArcFace kém đi rõ khi mặt bị nhìn từ trên xuống. Gắn trần 2,5 m nhìn thẳng xuống là sai.
- **Kẻ vạch "đứng đây"** ở 1 m. Người đi ngang không dừng lại sẽ bị nhòe chuyển động: camera rẻ, ít sáng thì phơi sáng dài.
- **Không để nguồn sáng sau lưng người** (cửa kính, cửa sổ). C210 không xử lý ngược sáng tốt: mặt thành bóng đen, `FACE_DO_SANG_MIN` không đạt. Nguồn sáng phải ở phía sau camera.
- **Ban đêm**: camera tự chuyển hồng ngoại và ảnh thành đen trắng. Khuôn mặt được đăng ký bằng ảnh màu, nên so với ảnh hồng ngoại thì similarity tụt, nhiều lượt rơi xuống "hỏi bảo vệ" (0,40–0,55). Mô hình chống giả mạo MiniFASNet học trên ảnh màu, nên điểm liveness cũng có thể dưới 0,60. Khắc phục: **gắn đèn trắng ở cổng** và chỉnh chế độ ban đêm của camera sang *Tắt* (luôn chế độ ngày).
- Không đặt camera sau kính: đèn hồng ngoại phản chiếu làm lóa cả khung hình.
- Lần chuyển ngày↔đêm, hoặc nhiễu hạt khi tối, có thể vượt ngưỡng chuyển động `CAMERA_NGUONG_CHUYEN_DONG=2.0`. Khi đó mọi khung đều bị đem nhận diện và CPU tăng. Đo vào buổi tối rồi chỉnh.

### 3.5. Chất lượng ảnh và ngưỡng

Ngưỡng hiện tại (`access-service/application.yml`: tự mở ≥ 0,55, hỏi bảo vệ ≥ 0,40, liveness ≥ 0,60) được
chỉnh trên ảnh webcam. Khung RTSP của C210 bị nén H.264 nên mềm hơn và có khối vỡ khi chuyển động. Similarity
và liveness đều sẽ thấp hơn. **Phải chụp bộ dữ liệu bằng chính camera tại vị trí lắp** (sáng, tối, đeo kính,
đội mũ) và chạy `ai-service/eval/danh_gia_nguong.py` theo `eval/HUONG_DAN_CHUP_DU_LIEU.md` trước khi chốt ngưỡng.
Đây cũng là số liệu cho chương thực nghiệm.

Âm thanh của C210 là G.711, trình duyệt không phát được qua MP4. Thẻ `<video>` đã `muted`, nên không cần xử lý thêm.

## 4. Nhận diện: tải CPU và độ trễ

- Mỗi camera cổng: go2rtc giải mã liên tục, ai-service nhận diện `CAMERA_FPS=2` khung/giây khi có chuyển động.
- Một lượt nhận diện trên CPU (SCRFD 640 + ArcFace r50 + MiniFASNet) mất khoảng vài trăm ms tùy máy.
  Mọi lượt bị **tuần tự hóa qua một khóa**, dùng chung cho cả kiosk và các camera.
- Kết quả nào tới access-service trễ quá 3 giây (`face.rtsp.max-age-ms`) sẽ bị bỏ. Máy yếu mà nhiều camera
  thì hàng đợi dồn lên, kết quả bị bỏ, và **cửa không mở dù nhận đúng người**. Nhìn từ ngoài, lỗi này trông như nhận diện kém.
- Ước lượng: máy i5 thế hệ 8 trở lên chạy ổn 1–2 camera cổng ở 2 fps. Đo bằng log thời gian xử lý trước buổi demo. Nếu không kịp, giảm `CAMERA_FPS` hoặc số camera.

## 5. ESP32 và khóa

- Máy chủ cần IP cố định (mục 2). Nhập IP đó trong `SRP-Door-Setup`. Tường lửa máy chủ phải mở 1883 **cho LAN**.
- Khóa LY-03 thuộc loại **mất điện vẫn khóa**, như firmware README đã ghi: chỉ dùng cho demo. Cửa thật cần khóa
  mất-điện-thì-mở, hoặc nút mở từ bên trong, để đảm bảo đường thoát hiểm.
- ESP32 dùng sạc 5V/1A trở lên và cáp ngắn: nguồn yếu thì ESP32 tự khởi động lại mỗi lần relay đóng.
  Khóa dùng adapter 12V riêng.
- Mất mạng hoặc ESP32 mất kết nối thì không mở cửa từ xa được. Bảo vệ phải luôn có chìa cơ.
- Đặt `DOOR_DRIVER=mqtt` và `MQTT_URI=tcp://mosquitto:1883` cho access-service. Hiện compose **chưa có** hai biến này (mục 8).

## 6. Máy chủ

| Mục | Khuyến nghị |
|---|---|
| Cấu hình | ≥ 16 GB RAM (stack ~6 GB), CPU 4 nhân trở lên, SSD. Mini PC hoặc laptop cũ cắm điện là đủ |
| Hệ điều hành | Ưu tiên Ubuntu Server. Nếu dùng macOS (Docker Desktop): tắt ngủ máy và mở Docker khi đăng nhập |
| Nguồn | UPS nhỏ cho máy chủ + router + ESP32. Mất điện chốc lát là cả hệ thống khởi động lại |
| Tự chạy lại | `restart: unless-stopped` cho mọi container |
| Dữ liệu | Sao lưu volume `postgres-data` (khuôn mặt, cư dân) và `residence_uploads` |

## 7. Truy cập từ xa

- **Tailscale Funnel** (miễn phí, địa chỉ `*.ts.net` cố định) hoặc **Cloudflare Tunnel** (miễn phí, cần tên miền).
  Không cần đăng ký doanh nghiệp, không mở cổng router, chạy được cả khi nhà mạng dùng CGNAT.
- **HTTPS bắt buộc** cho kiosk, đăng ký khuôn mặt và quét QR, vì các trang này dùng `getUserMedia`.
  Kiosk trong LAN cũng mở bằng domain tunnel.
- **Băng thông upload** tại tòa nhà: mỗi người xem video tốn một luồng đi lên, khoảng 1–2 Mbps với `stream1`
  và ít hơn nhiều với `stream2`. go2rtc dùng chung một kết nối camera cho mọi người xem, nên camera không quá tải,
  chỉ đường upload chịu tải.
- **Safari iPhone**: `<video src=stream.mp4>` dạng luồng vô hạn có thể không chạy. Cần thử trên iPhone thật.
  Nếu hỏng, chuyển sang `stream.m3u8` (HLS, go2rtc có sẵn) hoặc chế độ ảnh tĩnh `frame.jpeg` như app mobile.
- Gói miễn phí của Cloudflare có hạn chế với nội dung video. Demo ít người xem thường không sao; nếu lo thì dùng Tailscale.
- `PUBLIC_BASE_URL` đặt bằng domain tunnel để link ảnh trong file Excel tuần tra mở được từ xa.

## 8. Cổng

| Cổng | Dịch vụ | Mở cho |
|---|---|---|
| 80 | nginx | Chỉ tunnel (cloudflared/tailscale trên cùng máy) |
| 1883 | Mosquitto | **Chỉ LAN** (ESP32) |
| 1984 | go2rtc API | **Không mở.** API trả URL RTSP kèm mật khẩu camera và cho thêm/xóa luồng |
| 8554 | go2rtc RTSP | Chỉ trong `srp-net` |
| 5432, 27017, 6379, 29092, 1025, 8025 | Postgres, Mongo, Redis, Kafka, Mailpit | **Đóng.** Hiện `docker-compose.infra.yml` publish ra `0.0.0.0` |
| 8000 | ai-service | Đang chỉ mở trên `127.0.0.1` |
| 554 | camera | Chỉ go2rtc nối vào |

## 9. Phải sửa trong repo trước khi chạy thật

1. **nginx chặn video web**: frontend gọi `/go2rtc/api/stream.mp4` nhưng `infra/nginx/nginx.conf` chỉ cho qua `frame.jpeg`.
   Thêm `location = /go2rtc/api/stream.mp4` (chỉ GET, `proxy_buffering off`, `proxy_read_timeout` dài).
2. **ai-service trong compose không đọc camera**: thiếu `CAMERA_WORKERS=1`,
   `ACCESS_INTERNAL_URL=http://access-service:8083`, `GO2RTC_URL=http://go2rtc:1984`,
   `GO2RTC_RTSP=rtsp://go2rtc:8554` và `KAFKA_BOOTSTRAP_SERVERS=kafka:9092`.
3. **access-service không tới Mosquitto**: thiếu `DOOR_DRIVER=mqtt` và `MQTT_URI=tcp://mosquitto:1883`, kèm mật khẩu MQTT thật.
4. **App mobile gọi thẳng `:1984`**: đổi `EXPO_PUBLIC_GO2RTC_URL` thành `https://<domain>/go2rtc`, rồi đóng 1984.
5. Gỡ `ports:` của hạ tầng, gắn 1883 vào IP LAN, thêm `restart: unless-stopped`, đổi mọi mật khẩu `*_dev`.

Gom hết vào một file `docker-compose.prod.yml` dùng để ghi đè, không đụng tới luồng dev.

## 10. Kiểm tra tại chỗ trước buổi demo

- [ ] `ffprobe` ra đúng độ phân giải `stream1`; frame.jpeg hiện hình trên web và trên app khi mở từ 4G
- [ ] Đứng ở vạch 1 m: mặt ≥ 160 px; cửa mở trong vòng 2 giây
- [ ] Thử lúc tối (đèn cổng bật), thử ngược sáng, thử đeo khẩu trang và kính
- [ ] Rút điện camera 1 phút rồi cắm lại: trạng thái "mất tín hiệu" → "có tín hiệu", nhận diện tự chạy lại
- [ ] Khởi động lại router: ESP32 tự kết nối lại MQTT, cửa vẫn hiện `online`
- [ ] Khởi động lại máy chủ: mọi container tự lên, tunnel tự kết nối
- [ ] Ảnh in và video trên điện thoại **không** mở được cửa (liveness)
- [ ] Từ máy ngoài LAN: `nmap` chỉ thấy cổng tunnel; 1984/5432/6379 đóng
