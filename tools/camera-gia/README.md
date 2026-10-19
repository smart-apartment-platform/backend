# Camera giả — luồng RTSP từ ảnh hoặc video

Đóng vai camera IP (Tapo…) để chạy cửa tự động khi chưa có camera thật: lặp một ảnh/video thành luồng H.264 trên MediaMTX.
Dùng ffmpeg **trong container** (`jrottenberg/ffmpeg:6.1-alpine`), không cần cài ffmpeg trên máy.

**Bật MediaMTX + go2rtc:**

```bash
docker compose -f docker-compose.infra.yml --profile camera-gia up -d mediamtx go2rtc
```

**Phát:** `tools/camera-gia/phat.sh ai-service/tests/fixtures/nguoi_a_1.jpg cam1` (Ctrl+C để dừng; dừng từ terminal khác: `docker stop camera-gia-cam1`).

Luồng có ở `rtsp://localhost:8554/cam1` (trên máy) và `rtsp://mediamtx:8554/cam1` (trong mạng Docker `srp-net`).

**URL nhập vào camera RTSP trên giao diện** — phải đọc được từ cả ai-service lẫn go2rtc:

| ai-service chạy ở | URL camera |
|---|---|
| Docker (`docker compose up`) | `rtsp://mediamtx:8554/cam1` |
| venv trên máy, go2rtc trong Docker | `rtsp://<IP-LAN-của-máy>:8554/cam1` (`ipconfig getifaddr en0`) — `localhost` không tới được go2rtc, còn `host.docker.internal` không phân giải được trên máy Mac |

**Kiểm tra:**

```bash
curl -X PUT 'http://localhost:1984/api/streams?name=cam1&src=rtsp://mediamtx:8554/cam1'
curl -o khung.jpg 'http://localhost:1984/api/frame.jpeg?src=cam1'
```
