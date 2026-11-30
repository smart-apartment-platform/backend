# Firmware cửa tự động — ESP32

ESP32 nhận lệnh mở cửa qua MQTT (`srp/door/{deviceId}/cmd`), bật relay trong `holdMs` rồi **tự khóa lại bằng timer**, báo trạng thái retained lên `srp/door/{deviceId}/state`. Một bản firmware cho mọi cửa: mỗi mạch tự lấy mã `ESP32-` + 6 ký tự hex cuối MAC. Hành vi giống hệt cửa giả `tools/cua-gia/cua_gia.py`.

Sổ tay lắp ráp có hình: https://claude.ai/artifact/Cef3MbrEnC7Cjfq1AJzSbC

> **Chưa biên dịch tự động.** Máy dev/CI chưa có `arduino-cli` + gói ESP32 nên file `.ino` mới chỉ được rà và kiểm cú pháp bằng header giả lập. Trước khi lắp, biên dịch bằng Arduino IDE (hoặc chạy thử trên Wokwi), hoặc:
> `arduino-cli compile --fqbn esp32:esp32:esp32doit-devkit-v1 firmware/door-esp32`

## Linh kiện

| Linh kiện | Ghi chú |
|---|---|
| ESP32 DOIT DevKit V1 (30 chân) | Cấp điện qua cổng micro‑USB (sạc điện thoại 5V/1A) |
| Module relay 1 kênh 5V | Loại có opto, kích mức cao (nếu kích mức thấp: đổi `RELAY_BAT`) |
| Khóa chốt điện LY-03 12V | Mất điện vẫn khóa — chỉ dùng cho demo (spec mục 10) |
| Adapter 12V/2A | Nuôi khóa, đi qua tiếp điểm relay |
| Cảm biến cửa từ MC-38 | Biết cánh cửa đang mở hay đóng |
| (Tùy chọn) LM2596 | Chỉ cần khi muốn nuôi ESP32 từ chính nguồn 12V — vặn biến trở về **5,0V đo bằng đồng hồ trước khi cắm** vào VIN |

## Sơ đồ chân

Mạch DOIT 30 chân không có chân ghi "5V": dùng chân **VIN**. Khi cắm USB, VIN chính là 5V từ USB nên nuôi luôn được relay — không cần LM2596.

| Từ | Tới ESP32 |
|---|---|
| Relay `VCC` | `VIN` |
| Relay `GND` | `GND` |
| Relay `IN` | `D4` (GPIO4) |
| Còi (+) | `D5` (GPIO5) — bíp ngắn khi mở cửa |
| LCD 16x2 I2C `SDA` / `SCL` | `D21` / `D22`, `VCC` → `VIN`, địa chỉ `0x27` (không lên chữ thì đổi `0x3F`) |
| MC-38 dây 1 | `D27` (GPIO27) — tùy chọn, lắp rồi thì đặt `CO_CAM_BIEN = true` |
| MC-38 dây 2 | `GND` |

Mạch khóa: `+12V` adapter → relay `COM`; relay `NO` → dây đỏ khóa; dây đen khóa → `GND` adapter. MC-38 dùng điện trở kéo lên trong chip: nam châm sát (cửa đóng) = `LOW`.

## Cài đặt Arduino IDE

1. Cài Arduino IDE 2.x. Nếu máy không nhận cổng COM: cài driver CP2102 hoặc CH340 (tùy chip USB trên mạch).
2. *File → Preferences → Additional boards manager URLs*: `https://espressif.github.io/arduino-esp32/package_esp32_index.json`
3. *Boards Manager*: cài **esp32 by Espressif Systems** bản 3.x. Chọn board **DOIT ESP32 DEVKIT V1**.
4. *Library Manager*: cài **WiFiManager** (tzapu), **PubSubClient** (Nick O'Leary), **ArduinoJson** (Benoit Blanchon, bản 7.x), **LiquidCrystal I2C** (Frank de Brabander).

## Nạp firmware

Mở `firmware/door-esp32/door-esp32.ino`, chọn cổng, bấm **Upload**. Nếu kẹt ở `Connecting.....` thì giữ nút **BOOT** tới khi bắt đầu ghi. Mở *Serial Monitor* tốc độ **115200** để xem log (tiếng Việt không dấu), dòng đầu in mã thiết bị, ví dụ `ma thiet bi ESP32-A1B2C3`.

## Cấu hình lần đầu

1. ESP32 chưa có cấu hình sẽ phát WiFi **`SRP-Door-Setup`**. Dùng điện thoại kết nối vào, trang cấu hình tự bật (hoặc mở `http://192.168.4.1`).
2. Chọn WiFi của tòa nhà, nhập mật khẩu WiFi, rồi 2 ô:
   - **Địa chỉ máy chủ**: IP trong LAN của máy chạy Mosquitto (ví dụ `192.168.1.10`).
   - **Mật khẩu thiết bị**: giá trị `MQTT_DOOR_PASSWORD` trong `.env` (mặc định dev `srp_door_dev`).
3. Bấm Save. ESP32 vào WiFi, đồng bộ giờ NTP, kết nối MQTT và báo `online`. Cửa hiện trong trang **Cửa tự động** ở mục chờ duyệt — bấm **Mở thử** để chắc đúng cửa rồi mới duyệt.
4. Không ai cấu hình trong 5 phút → ESP32 tự khởi động lại và thử lại WiFi cũ.

**Làm lại từ đầu:** khi mạch đang chạy, giữ nút **BOOT 5 giây** → xóa WiFi + cấu hình, khởi động lại vào chế độ `SRP-Door-Setup`.

## Đổi WiFi / nạp lại bằng dòng lệnh

Dùng khi đổi mạng WiFi (IP máy chủ thường đổi theo) và muốn nạp sẵn cấu hình thay vì vào portal `SRP-Door-Setup`.

1. Sửa `firmware/door-esp32/cau_hinh_rieng.h` (gitignore, không commit):
   - `SRP_WIFI_SSID` / `SRP_WIFI_PASS`: WiFi mới. ESP32 chỉ bắt **2,4 GHz**.
   - `SRP_MAY_CHU`: IP máy chạy Mosquitto, xem bằng `ipconfig getifaddr en0`.
   - `SRP_MAT_KHAU`: phải khớp `MQTT_DOOR_PASSWORD` của **broker đang chạy**. Dev (`dev.sh`) là `srp_door_dev`; bản demo deploy ở `/Users/mac/srp` lấy từ `.env.prod`. Chép mà không in ra màn hình:
     ```bash
     P=$(grep '^MQTT_DOOR_PASSWORD=' /Users/mac/srp/.env.prod | cut -d= -f2-); sed -i '' "s|#define SRP_MAT_KHAU \".*\"|#define SRP_MAT_KHAU \"$P\"|" firmware/door-esp32/cau_hinh_rieng.h
     ```
     Xem broker đang chạy từ thư mục nào: `docker inspect srp-mosquitto --format '{{index .Config.Labels "com.docker.compose.project.config_files"}}'`.
2. Cắm USB, tìm cổng: `ls /dev/cu.usbserial-*`.
3. Biên dịch + **xóa sạch flash** + nạp:
   ```bash
   arduino-cli compile --upload -p /dev/cu.usbserial-10 --fqbn esp32:esp32:esp32doit-devkit-v1:UploadSpeed=115200,EraseFlash=all firmware/door-esp32
   ```
   - Phải `EraseFlash=all`: firmware chỉ dùng `cau_hinh_rieng.h` khi mạch **chưa lưu cấu hình**. Nạp đè thì mạch vẫn đi tìm WiFi/máy chủ cũ.
   - Phải `compile --upload`, không chỉ `upload`: `upload` dùng lại bản build cũ, không ăn thay đổi trong header.
   - `UploadSpeed=115200`: tốc độ mặc định 921600 hay lỗi `Unable to verify flash chip connection`.
4. Kiểm tra: xem log Serial (`arduino-cli monitor -p /dev/cu.usbserial-10 -c baudrate=115200`) tới dòng `Da ket noi MQTT`, rồi:
   ```bash
   docker exec srp-mosquitto sh -c 'mosquitto_sub -u srp-access -P "$MQTT_ACCESS_PASSWORD" -t "srp/door/+/state" -v -W 4'
   ```
   Thấy `"online":true` là xong.

## Relay kích ngược

Mới cấp điện mà relay đã đóng (đèn relay sáng, khóa nhả) và nhận lệnh mở lại tắt: module kích mức thấp. Sửa hằng ở đầu file rồi nạp lại:

```cpp
const int RELAY_BAT = LOW;
```

## Xem lệnh và trạng thái

```bash
# Theo dõi mọi lệnh + trạng thái cửa
docker exec srp-mosquitto mosquitto_sub -u srp-access -P srp_access_dev -t 'srp/door/#' -v
# Gửi tay một lệnh mở 3 giây (thay mã thiết bị)
docker exec srp-mosquitto sh -c 'mosquitto_pub -u srp-access -P srp_access_dev -t srp/door/ESP32-A1B2C3/cmd -m "{\"cmdId\":\"thu-1\",\"holdMs\":3000,\"expiresAt\":$(( $(date +%s) + 5 ))}"'
```

Lệnh hợp lệ khi: đồng hồ ESP32 đã đồng bộ, chưa quá `expiresAt` (epoch giây), `cmdId` khác lệnh trước. `holdMs` bị kẹp vào `[500, 10000]`.

## Lỗi hay gặp

| Hiện tượng (Serial) | Nguyên nhân / cách xử lý |
|---|---|
| `Ket noi MQTT that bai, ma loi -2` | Không tới được broker: sai IP máy chủ, máy chủ chặn cổng 1883 (tường lửa), hoặc Mosquitto chưa chạy. |
| `... ma loi 5` | Sai mật khẩu thiết bị (hay gặp: broker đang chạy là bản demo dùng `.env.prod`, không phải `srp_door_dev`) → giữ BOOT 5 giây cấu hình lại, hoặc nạp lại theo mục *Đổi WiFi / nạp lại*. |
| `... ma loi -4` | Hết thời gian chờ: WiFi yếu hoặc máy chủ quá tải. |
| `Bo lenh: dong ho chua dong bo NTP` | Mạng chặn NTP (UDP 123) hoặc vừa khởi động; chờ dòng `Da dong bo gio NTP`. |
| `Bo lenh het han` | Giờ máy chủ lệch giờ thật quá 5 giây — bật đồng bộ giờ trên máy chủ. |
| Relay kêu nhưng khóa không nhả | Thiếu nguồn 12V hoặc đấu nhầm `NC` thay vì `NO`. |
| `doorOpen` luôn `true` | MC-38 chưa đấu xuống `GND` hoặc nam châm đặt quá xa (> 1,5 cm). |
| ESP32 tự khởi động lại khi relay đóng | Nguồn USB yếu (brownout) — dùng sạc 5V/1A trở lên, cáp ngắn. |
| Không thấy WiFi `SRP-Door-Setup` | Mạch đã có cấu hình → giữ BOOT 5 giây để xóa. |
