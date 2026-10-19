# Cửa giả — ESP32 giả lập qua MQTT

Đóng vai bộ cửa tự động (`firmware/door-esp32`) để chạy và kiểm thử hệ thống khi chưa có phần cứng.
Hành vi giống firmware: state retained + LWT `{"online":false}`, bỏ lệnh hết hạn / trùng `cmdId`, kẹp `holdMs` vào `[500, 10000]`, tự khóa lại.

**Cài** (cần Mosquitto đang chạy: `docker compose -f docker-compose.infra.yml up -d mosquitto`):

```bash
python3 -m venv tools/cua-gia/.venv && tools/cua-gia/.venv/bin/pip install -r tools/cua-gia/requirements.txt
```

**Chạy:** `tools/cua-gia/.venv/bin/python tools/cua-gia/cua_gia.py --device ESP32-FAKE01`
(tùy chọn `--host`, `--port`, `--password`; mặc định `localhost:1883`, mật khẩu `srp_door_dev`).

**Phím:** `Enter` = giả lập mở/đóng cánh cửa (cảm biến MC-38) · `Ctrl+C` = tắt đột ngột, broker phát LWT offline.

**Xem lệnh và trạng thái:**

```bash
docker exec srp-mosquitto mosquitto_sub -u srp-access -P srp_access_dev -t 'srp/door/#' -v
docker exec srp-mosquitto sh -c 'mosquitto_pub -u srp-access -P srp_access_dev -t srp/door/ESP32-FAKE01/cmd -m "{\"cmdId\":\"t1\",\"holdMs\":1500,\"expiresAt\":$(( $(date +%s) + 5 ))}"'
```
