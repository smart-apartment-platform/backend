# Cửa tự động — Lát 1 (BE + MQTT + cửa giả + firmware) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** access-service mở cửa thật qua MQTT khi một lượt quét mặt được cho vào (tự động hoặc bảo vệ chốt), bảo vệ mở từ xa được, thiết bị cửa tự khai báo và ghép với camera — chạy và kiểm thử được hoàn toàn bằng cửa giả, chưa cần phần cứng.

**Architecture:** `FaceScanService` phát Spring event `LuotDuocVao` khi ghi một dòng ALLOWED. `DoorService` nghe sau commit, tra cửa theo **(gate, direction)** qua camera đã ghép, gọi `DoorActuator` (`SimulatedDoorActuator` mặc định, `MqttDoorActuator` khi `door.driver=mqtt`). Trạng thái cửa đi ngược qua MQTT → Spring event `TrangThaiCuaNhan` → `DoorService` → WS `door.state`. Mosquitto chạy trong compose; một script Python đóng vai ESP32.

**Tech Stack:** Spring Boot 3.5.16 / Java 21, Eclipse Paho MQTT v3 1.2.5, Flyway, Mosquitto 2.0.18, Python 3 + paho-mqtt 2.1.0, Arduino (ESP32 core, WiFiManager, PubSubClient, ArduinoJson 7).

**Spec:** `docs/superpowers/specs/2026-10-18-camera-cua-tu-dong-design.md`. Lát 2 = camera RTSP (ai-service worker, consumer `ai.recognition`, `/internal/cameras`). Lát 3 = giao diện.

## Global Constraints

- Topic lệnh `srp/door/{deviceId}/cmd`, trạng thái `srp/door/{deviceId}/state` (retained), LWT `{"online":false}` retained.
- Payload lệnh: `{"cmdId":"<uuid>","holdMs":3000,"expiresAt":<epoch giây>}`. `expiresAt` = lúc gửi + 5 giây. Thiết bị kẹp `holdMs` vào `[500, 10000]`, bỏ lệnh hết hạn hoặc trùng `cmdId` cuối.
- Payload trạng thái: `{"online":true,"locked":true,"doorOpen":false,"fw":"1.0.0","ip":"192.168.1.60"}` — mọi trường trừ `online` là tùy chọn.
- `deviceId` hợp lệ: `^[A-Za-z0-9-]{3,40}$`. Firmware sinh `ESP32-` + 6 ký tự hex cuối MAC.
- Tài khoản MQTT: `srp-access` (access-service), `srp-door` (mọi thiết bị, `clientId = deviceId`).
- Cấu hình: `door.driver` (`simulated`|`mqtt`, mặc định `simulated`), `door.hold-ms` (3000), `mqtt.uri`, `mqtt.username`, `mqtt.password`, `mqtt.client-id`.
- Cửa chỉ mở tự động khi `trang_thai = HOAT_DONG` và `truc_tuyen = true`. Mở tay được cho `CHO_DUYET` (mở thử) và `HOAT_DONG`, không cho `VO_HIEU`.
- Một lối đi (gate, direction) chỉ được ghép với **một** cửa.
- Lỗi MQTT không bao giờ làm hỏng luồng quét mặt.
- Test DB: Postgres nháp cổng **55432** (`TEST_DB_URL`), không chạm DB dev dùng chung.
- Commit message theo mẫu repo `feat:[BE][Access] ...`, không ghi Claude/Co-Authored-By.

## Thay đổi so với spec (đã cập nhật spec cùng commit)

1. **Cửa tra theo (gate, direction)**, không theo `cameraId`. Kiosk không cần gửi `cameraId`: kiosk ở cổng `CONG_CHINH` chiều `IN` mở đúng cửa đã ghép với camera có cùng cổng/chiều. Đỡ phải luồn `cameraId` qua `ChoXacNhan` và hai đường vào.
2. `expiresAt` là **epoch giây** (số), không phải chuỗi ISO — ESP32 so sánh trực tiếp với `time()`.
3. `security_camera.ip_address` **giữ NOT NULL**; `type` mặc định `KIOSK` cho các dòng cũ.

## File Structure

| File | Trách nhiệm |
|---|---|
| `backend/access-service/src/main/resources/db/migration/V9__cua_tu_dong.sql` | Bảng `door_device`, cột ghép cặp của camera, loại cảnh báo mới |
| `.../access/DoorDevice.java`, `DoorDeviceRepository.java` | Thiết bị cửa |
| `.../access/SecurityCamera.java`, `SecurityCameraRepository.java` (sửa) | Thêm lối đi + cửa ghép |
| `.../access/RtspUrls.java` | Che/giữ mật khẩu trong URL RTSP |
| `.../access/AccessSecurityService.java`, `AccessDto.java` (sửa) | API camera nhận/trả trường mới, kiểm tra ghép cặp |
| `.../access/SecurityAlert.java`, `AlertService.java` (sửa) | Cảnh báo `CUA_MAT_KET_NOI` không gắn access_event |
| `.../access/AccessEvent.java` (sửa) | Factory `moTay` (MANUAL_OPEN) |
| `.../access/LuotDuocVao.java`, `FaceScanService.java` (sửa) | Phát event khi ghi ALLOWED |
| `.../access/DoorActuator.java`, `SimulatedDoorActuator.java`, `MqttDoorActuator.java`, `TrangThaiCuaNhan.java` | Gửi lệnh, nhận trạng thái |
| `.../access/DoorService.java`, `DoorChanged.java`, `DoorController.java` | Nghiệp vụ cửa + API |
| `.../access/realtime/DoorBroadcaster.java` | WS `door.state` |
| `docker-compose.infra.yml`, `docker-compose.yml`, `infra/mosquitto/*`, `.env.example` | Broker |
| `tools/cua-gia/cua_gia.py`, `tools/cua-gia/requirements.txt` | ESP32 giả |
| `firmware/door-esp32/door-esp32.ino`, `firmware/door-esp32/README.md` | Firmware thật |

---

### Task 0: Nhánh + Postgres nháp

- [ ] **Step 1:** `git checkout -b feat/cua-tu-dong` (từ `feat/canh-bao-tu-dong`, vì cần `AlertService`/WebSocket chưa merge).
- [ ] **Step 2:** Dựng DB nháp:
```bash
docker run -d --name srp-pg-test -p 55432:5432 \
  -e POSTGRES_DB=srp -e POSTGRES_USER=srp_admin -e POSTGRES_PASSWORD=srp_admin_dev \
  -v "$PWD/infra/postgres/init.sql:/docker-entrypoint-initdb.d/init.sql:ro" pgvector/pgvector:pg17
```
- [ ] **Step 3:** Chạy bộ test hiện có để có mốc: `cd backend && ./mvnw -q -pl access-service -am test` → PASS.
- [ ] **Step 4:** Commit spec đã cập nhật: `git add docs && git commit -m "docs:[Plan][Access] Ke hoach cua tu dong lat 1"`.

### Task 1: Migration V9 + DoorDevice + camera ghép cặp (persistence)

**Files:** Create `V9__cua_tu_dong.sql`, `DoorDevice.java`, `DoorDeviceRepository.java`, test `DoorPersistenceTest.java`; Modify `SecurityCamera.java`, `SecurityCameraRepository.java`, `SecurityAlert.java`.

**Interfaces — Produces:**
- `DoorDevice(String deviceId, Instant now)`; hằng `CHO_DUYET`, `HOAT_DONG`, `VO_HIEU`; `boolean ghiTrangThai(boolean online, Boolean locked, Boolean doorOpen, String fw, String ip, Instant now)` (trả true khi vừa online→offline); `void doiTenVaTrangThai(String ten, String trangThai, Instant now)`; getters `getId, getDeviceId, getTen, getTrangThai, isTrucTuyen, getDangKhoa, getCuaDangMo, getFirmware, getIp, getLanCuoiThay`.
- `DoorDeviceRepository`: `Optional<DoorDevice> findByDeviceId(String)`, `List<DoorDevice> findAllByOrderByTaoLucAsc()`.
- `SecurityCamera`: hằng `TYPE_RTSP`, `TYPE_KIOSK`; `void datLoiDi(String type, String rtspUrl, String gate, String direction, UUID doorId)`; getters `getType, getRtspUrl, getGate, getDirection, getDoorId, isTrucTuyen`.
- `SecurityCameraRepository`: `List<SecurityCamera> findByGateAndDirectionAndDoorIdIsNotNull(String gate, String direction)`, `List<SecurityCamera> findByDoorId(UUID doorId)`.
- `SecurityAlert.cuaMatKetNoi(String deviceId, String tenCua, String moTa, Instant now)` (static factory, `accessEventId = null`).

- [ ] **Step 1: Viết test persistence (fail vì chưa có bảng)** — `DoorPersistenceTest` dùng đúng khung `@DataJpaTest` + `@DynamicPropertySource` của `SecurityAlertPersistenceTest`:
```java
@Autowired DoorDeviceRepository doors;
@Autowired SecurityCameraRepository cameras;
@Autowired SecurityAlertRepository alerts;
@Autowired JdbcTemplate jdbc;

@BeforeEach void sach() { cameras.deleteAllInBatch(); doors.deleteAllInBatch(); alerts.deleteAllInBatch(); }

@Test void thietBiMoiLaChoDuyetVaDeviceIdLaDuyNhat() {
    doors.saveAndFlush(new DoorDevice("ESP32-AAAAAA", Instant.now()));
    assertThat(doors.findByDeviceId("ESP32-AAAAAA")).get()
            .extracting(DoorDevice::getTrangThai).isEqualTo(DoorDevice.CHO_DUYET);
    assertThatThrownBy(() -> doors.saveAndFlush(new DoorDevice("ESP32-AAAAAA", Instant.now())))
            .isInstanceOf(DataIntegrityViolationException.class);
}

@Test void hoatDongPhaiCoTen() {
    DoorDevice d = doors.saveAndFlush(new DoorDevice("ESP32-BBBBBB", Instant.now()));
    assertThatThrownBy(() -> jdbc.update("UPDATE door_device SET trang_thai='HOAT_DONG' WHERE id=?", d.getId()))
            .isInstanceOf(DataIntegrityViolationException.class);
}

@Test void traCuaTheoLoiDi() {
    DoorDevice d = doors.saveAndFlush(new DoorDevice("ESP32-CCCCCC", Instant.now()));
    SecurityCamera c = new SecurityCamera("Cam A", "Sảnh A", "ONLINE", "10.0.0.5", "1080P", "Tapo");
    c.datLoiDi(SecurityCamera.TYPE_RTSP, "rtsp://u:p@10.0.0.5:554/stream2", "SANH_A", "IN", d.getId());
    cameras.saveAndFlush(c);
    SecurityCamera khongGhep = new SecurityCamera("Cam B", "Sảnh A", "ONLINE", "10.0.0.6", "1080P", "Tapo");
    khongGhep.datLoiDi(SecurityCamera.TYPE_KIOSK, null, "SANH_A", "IN", null);
    cameras.saveAndFlush(khongGhep);

    assertThat(cameras.findByGateAndDirectionAndDoorIdIsNotNull("SANH_A", "IN"))
            .extracting(SecurityCamera::getDoorId).containsExactly(d.getId());
    assertThat(cameras.findByGateAndDirectionAndDoorIdIsNotNull("SANH_A", "OUT")).isEmpty();
    assertThat(cameras.findByDoorId(d.getId())).hasSize(1);
}

@Test void rtspPhaiCoUrl() {
    SecurityCamera c = new SecurityCamera("Cam C", "Sảnh", "ONLINE", "10.0.0.7", "1080P", "Tapo");
    c.datLoiDi(SecurityCamera.TYPE_RTSP, null, "SANH_A", "IN", null);
    assertThatThrownBy(() -> cameras.saveAndFlush(c)).isInstanceOf(DataIntegrityViolationException.class);
}

@Test void canhBaoCuaKhongCanAccessEvent() {
    SecurityAlert a = alerts.saveAndFlush(SecurityAlert.cuaMatKetNoi("ESP32-DDDDDD", "Cửa sảnh A",
            "Cửa mất kết nối", Instant.now()));
    assertThat(a.getAccessEventId()).isNull();
    assertThat(a.getLoai()).isEqualTo("CUA_MAT_KET_NOI");
}
```
- [ ] **Step 2:** `./mvnw -q -pl access-service test -Dtest=DoorPersistenceTest` → FAIL (biên dịch).
- [ ] **Step 3: Migration** `V9__cua_tu_dong.sql`:
```sql
-- Cua tu dong (spec 2026-10-18): thiet bi cua tu khai bao qua MQTT, camera ghep voi cua theo
-- loi di (gate, direction), canh bao cua mat ket noi khong gan voi access_event nao.
CREATE TABLE door_device (
    id             UUID PRIMARY KEY,
    device_id      VARCHAR(40)  NOT NULL,
    ten            VARCHAR(120),
    trang_thai     VARCHAR(20)  NOT NULL,
    truc_tuyen     BOOLEAN      NOT NULL DEFAULT FALSE,
    dang_khoa      BOOLEAN,
    cua_dang_mo    BOOLEAN,
    firmware       VARCHAR(40),
    ip             VARCHAR(60),
    lan_cuoi_thay  TIMESTAMPTZ,
    tao_luc        TIMESTAMPTZ  NOT NULL,
    cap_nhat_luc   TIMESTAMPTZ  NOT NULL,
    CONSTRAINT door_device_trang_thai CHECK (trang_thai IN ('CHO_DUYET', 'HOAT_DONG', 'VO_HIEU')),
    CONSTRAINT door_device_hoat_dong_co_ten CHECK (trang_thai <> 'HOAT_DONG' OR ten IS NOT NULL)
);
CREATE UNIQUE INDEX ux_door_device_device_id ON door_device (device_id);

-- Dong cu la du lieu nhap tay chua dung toi: KIOSK + CONG_CHINH/IN, khong ghep cua.
ALTER TABLE security_camera
    ADD COLUMN type           VARCHAR(10) NOT NULL DEFAULT 'KIOSK',
    ADD COLUMN rtsp_url       VARCHAR(300),
    ADD COLUMN gate           VARCHAR(50) NOT NULL DEFAULT 'CONG_CHINH',
    ADD COLUMN direction      VARCHAR(3)  NOT NULL DEFAULT 'IN',
    ADD COLUMN door_id        UUID REFERENCES door_device (id),
    ADD COLUMN truc_tuyen     BOOLEAN     NOT NULL DEFAULT FALSE,
    ADD COLUMN khung_cuoi_luc TIMESTAMPTZ,
    ADD CONSTRAINT security_camera_type CHECK (type IN ('RTSP', 'KIOSK')),
    ADD CONSTRAINT security_camera_rtsp_co_url CHECK (type <> 'RTSP' OR rtsp_url IS NOT NULL),
    ADD CONSTRAINT security_camera_direction CHECK (direction IN ('IN', 'OUT'));
CREATE INDEX idx_security_camera_loi_di ON security_camera (gate, direction) WHERE door_id IS NOT NULL;

ALTER TABLE security_alert ALTER COLUMN access_event_id DROP NOT NULL;
ALTER TABLE security_alert DROP CONSTRAINT security_alert_loai;
ALTER TABLE security_alert ADD CONSTRAINT security_alert_loai
    CHECK (loai IN ('NGUOI_LA', 'XE_CHUA_DANG_KY', 'KHONG_DU_QUYEN', 'CUA_MAT_KET_NOI'));
```
- [ ] **Step 4: `DoorDevice.java`** — entity theo đúng các cột trên, constructor `(deviceId, now)` đặt `trangThai = CHO_DUYET`, `trucTuyen = false`, `taoLuc = capNhatLuc = now`. `ghiTrangThai`: `boolean matKetNoi = trucTuyen && !online;` gán `trucTuyen = online`; các tham số khác chỉ ghi khi khác null; `if (online) lanCuoiThay = now;` `capNhatLuc = now;` trả `matKetNoi`. `doiTenVaTrangThai` gán cả hai + `capNhatLuc`.
- [ ] **Step 5: `SecurityCamera.java`** — thêm cột `type, rtspUrl, gate, direction, doorId, trucTuyen, khungCuoiLuc`; constructor cũ giữ nguyên chữ ký và đặt `type = TYPE_KIOSK, gate = "CONG_CHINH", direction = "IN"`; thêm `datLoiDi(...)` (gán 5 trường + `updatedAt = Instant.now()`).
- [ ] **Step 6: `SecurityAlert.cuaMatKetNoi`** — constructor private mới, `loai = "CUA_MAT_KET_NOI"`, `mucDo = "CAO"`, `dinhDanh = deviceId`, `tenDoiTuong = tenCua`, `cong = null`, `moTa = moTa`, `accessEventId = null`, `soLan = 1`, `lanDau = lanCuoi = now`, `trangThai = MOI`; cột `access_event_id` bỏ `nullable = false`.
- [ ] **Step 7:** Repository methods như mục Interfaces.
- [ ] **Step 8:** `./mvnw -q -pl access-service test -Dtest=DoorPersistenceTest` → PASS; chạy cả `AccessSchemaPersistenceTest,SecurityAlertPersistenceTest` → PASS.
- [ ] **Step 9:** Commit `feat:[BE][Access] Bang door_device, ghep camera voi cua theo loi di (V9)`.

### Task 2: API camera — loại, RTSP che mật khẩu, ghép cửa

**Files:** Create `RtspUrls.java`, `RtspUrlsTest.java`; Modify `AccessDto.java`, `AccessSecurityService.java`, `AccessSecurityServiceTest.java`.

**Interfaces — Consumes:** Task 1. **Produces:** `RtspUrls.che(String)`, `RtspUrls.giuMatKhau(String moi, String cu)`; `CameraRequest` thêm `type, rtspUrl, gate, direction, doorId` (constructor 6 tham số cũ vẫn dùng được); `CameraResponse` thêm `type, rtspUrl (đã che), gate, direction, doorId, trucTuyen`.

- [ ] **Step 1: Test `RtspUrlsTest`**
```java
@Test void cheMatKhau() {
    assertThat(RtspUrls.che("rtsp://admin1:abc123@192.168.1.50:554/stream2"))
            .isEqualTo("rtsp://admin1:***@192.168.1.50:554/stream2");
}
@Test void matKhauCoACongVanChe() {
    assertThat(RtspUrls.che("rtsp://u:p@ss@10.0.0.5/stream1")).isEqualTo("rtsp://u:***@10.0.0.5/stream1");
}
@Test void khongCoMatKhauGiuNguyen() {
    assertThat(RtspUrls.che("rtsp://10.0.0.5/live")).isEqualTo("rtsp://10.0.0.5/live");
    assertThat(RtspUrls.che(null)).isNull();
}
@Test void guiLaiDauSaoThiGiuMatKhauCu() {
    assertThat(RtspUrls.giuMatKhau("rtsp://admin1:***@192.168.1.51:554/stream2",
            "rtsp://admin1:abc123@192.168.1.50:554/stream2"))
            .isEqualTo("rtsp://admin1:abc123@192.168.1.51:554/stream2");
    assertThat(RtspUrls.giuMatKhau("rtsp://admin1:moi@h/s", "rtsp://admin1:cu@h/s")).isEqualTo("rtsp://admin1:moi@h/s");
}
```
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3: `RtspUrls.java`**
```java
/** Mat khau camera nam trong URL RTSP — API cong khai khong bao gio tra no ra. */
final class RtspUrls {
    static final String CHE = "***";
    // Mat khau = moi thu tu dau ':' sau ten dang nhap toi dau '@' CUOI CUNG: mat khau co '@' van che du.
    private static final Pattern URL = Pattern.compile("^(rtsp://[^:/@]+):(.*)@([^@]*)$");

    private RtspUrls() { }

    static String che(String url) {
        if (url == null) return null;
        Matcher m = URL.matcher(url);
        return m.matches() ? m.group(1) + ":" + CHE + "@" + m.group(3) : url;
    }

    /** Form sua camera gui lai URL da che -> giu mat khau cu, doi phan con lai. */
    static String giuMatKhau(String moi, String cu) {
        if (moi == null || cu == null) return moi;
        Matcher mm = URL.matcher(moi);
        Matcher mc = URL.matcher(cu);
        if (mm.matches() && CHE.equals(mm.group(2)) && mc.matches()) {
            return mm.group(1) + ":" + mc.group(2) + "@" + mm.group(3);
        }
        return moi;
    }
}
```
- [ ] **Step 4:** Run → PASS.
- [ ] **Step 5: Test service** (thêm vào `AccessSecurityServiceTest`, mock thêm `DoorDeviceRepository doors` vào constructor service):
```java
@Test void rtspThieuUrlBiTuChoi() {
    assertThatThrownBy(() -> service.createCamera(new AccessDto.CameraRequest("Cam R", "Sảnh", "ONLINE",
            "10.0.0.9", "1080P", "Tapo", "RTSP", null, "SANH_A", "IN", null)))
            .isInstanceOf(AccessApiException.class).hasMessageContaining("URL RTSP");
}
@Test void traVeUrlDaChe() {
    when(cameras.save(any(SecurityCamera.class))).thenAnswer(i -> i.getArgument(0));
    AccessDto.CameraResponse r = service.createCamera(new AccessDto.CameraRequest("Cam R", "Sảnh", "ONLINE",
            "10.0.0.9", "1080P", "Tapo", "RTSP", "rtsp://a:b@10.0.0.9:554/stream2", "sanh_a", "in", null));
    assertThat(r.rtspUrl()).isEqualTo("rtsp://a:***@10.0.0.9:554/stream2");
    assertThat(r.gate()).isEqualTo("SANH_A");
    assertThat(r.direction()).isEqualTo("IN");
}
@Test void cuaChuaDuyetKhongGhepDuoc() {
    DoorDevice d = new DoorDevice("ESP32-AAAAAA", Instant.now());
    when(doors.findById(d.getId())).thenReturn(Optional.of(d));
    assertThatThrownBy(() -> service.createCamera(new AccessDto.CameraRequest("Cam R", "Sảnh", "ONLINE",
            "10.0.0.9", "1080P", "Tapo", "KIOSK", null, "SANH_A", "IN", d.getId())))
            .isInstanceOf(AccessApiException.class).hasMessageContaining("chưa được duyệt");
}
@Test void moiLoiDiChiMotCua() {
    DoorDevice d1 = new DoorDevice("ESP32-AAAAAA", Instant.now());
    d1.doiTenVaTrangThai("Cửa 1", DoorDevice.HOAT_DONG, Instant.now());
    SecurityCamera khac = new SecurityCamera("Cam X", "Sảnh", "ONLINE", "10.0.0.1", "1080P", "Tapo");
    khac.datLoiDi("KIOSK", null, "SANH_A", "IN", UUID.randomUUID());
    when(doors.findById(d1.getId())).thenReturn(Optional.of(d1));
    when(cameras.findByGateAndDirectionAndDoorIdIsNotNull("SANH_A", "IN")).thenReturn(List.of(khac));
    assertThatThrownBy(() -> service.createCamera(new AccessDto.CameraRequest("Cam R", "Sảnh", "ONLINE",
            "10.0.0.9", "1080P", "Tapo", "KIOSK", null, "SANH_A", "IN", d1.getId())))
            .isInstanceOf(AccessApiException.class).hasMessageContaining("đã ghép với cửa khác");
}
@Test void suaGuiUrlCheThiGiuMatKhau() {
    SecurityCamera c = new SecurityCamera("Cam R", "Sảnh", "ONLINE", "10.0.0.9", "1080P", "Tapo");
    c.datLoiDi("RTSP", "rtsp://a:b@10.0.0.9:554/stream2", "SANH_A", "IN", null);
    when(cameras.findById(c.getId())).thenReturn(Optional.of(c));
    when(cameras.save(any(SecurityCamera.class))).thenAnswer(i -> i.getArgument(0));
    service.updateCamera(c.getId(), new AccessDto.CameraRequest("Cam R", "Sảnh", "ONLINE",
            "10.0.0.9", "1080P", "Tapo", "RTSP", "rtsp://a:***@10.0.0.9:554/stream1", "SANH_A", "IN", null));
    assertThat(c.getRtspUrl()).isEqualTo("rtsp://a:b@10.0.0.9:554/stream1");
}
```
- [ ] **Step 6:** Run → FAIL.
- [ ] **Step 7: `AccessDto`**
```java
public record CameraResponse(UUID id, String name, String location, String status,
                             String ipAddress, String resolution, String brand,
                             String type, String rtspUrl, String gate, String direction, UUID doorId,
                             boolean trucTuyen, Instant createdAt, Instant updatedAt) { }

public record CameraRequest(
        @NotBlank @Size(max = 160) String name,
        @NotBlank @Size(max = 180) String location,
        @NotBlank @Size(max = 20) String status,
        @NotBlank @Size(max = 120) String ipAddress,
        @NotBlank @Size(max = 20) String resolution,
        @NotBlank @Size(max = 80) String brand,
        @Size(max = 10) String type,
        @Size(max = 300) String rtspUrl,
        @Size(max = 50) String gate,
        @Size(max = 3) String direction,
        UUID doorId) {
    /** Form camera cu (truoc V9) chua gui cac truong ghep cua. */
    public CameraRequest(String name, String location, String status, String ipAddress,
                         String resolution, String brand) {
        this(name, location, status, ipAddress, resolution, brand, null, null, null, null, null);
    }
}
```
- [ ] **Step 8: `AccessSecurityService`** — thêm `DoorDeviceRepository doors` vào constructor. Trong `normalizeCamera` thêm sau phần cũ:
```java
String type = request.type() == null || request.type().isBlank() ? SecurityCamera.TYPE_KIOSK : upper(request.type());
if (!Set.of(SecurityCamera.TYPE_RTSP, SecurityCamera.TYPE_KIOSK).contains(type)) {
    throw new AccessApiException(HttpStatus.BAD_REQUEST, "loại camera không hợp lệ");
}
String rtspUrl = clean(request.rtspUrl());
if (SecurityCamera.TYPE_RTSP.equals(type) && (rtspUrl == null || !rtspUrl.startsWith("rtsp://"))) {
    throw new AccessApiException(HttpStatus.BAD_REQUEST, "camera RTSP cần URL RTSP bắt đầu bằng rtsp://");
}
String gate = request.gate() == null || request.gate().isBlank() ? "CONG_CHINH" : upper(request.gate());
String direction = request.direction() == null || request.direction().isBlank() ? "IN" : upper(request.direction());
if (!Set.of("IN", "OUT").contains(direction)) {
    throw new AccessApiException(HttpStatus.BAD_REQUEST, "chiều ra/vào không hợp lệ");
}
```
`CameraValues` thêm `type, rtspUrl, gate, direction, doorId`. Thêm:
```java
/** Cua phai da duyet, va mot loi di (gate, direction) chi mo dung MOT cua. */
private void kiemTraGhepCua(CameraValues v, UUID currentId) {
    if (v.doorId() == null) return;
    DoorDevice d = doors.findById(v.doorId())
            .orElseThrow(() -> new AccessApiException(HttpStatus.BAD_REQUEST, "không tìm thấy cửa"));
    if (!DoorDevice.HOAT_DONG.equals(d.getTrangThai())) {
        throw new AccessApiException(HttpStatus.BAD_REQUEST, "cửa chưa được duyệt hoặc đã vô hiệu");
    }
    boolean xungDot = cameras.findByGateAndDirectionAndDoorIdIsNotNull(v.gate(), v.direction()).stream()
            .anyMatch(c -> !c.getId().equals(currentId) && !c.getDoorId().equals(v.doorId()));
    if (xungDot) {
        throw new AccessApiException(HttpStatus.CONFLICT, "lối đi " + v.gate() + "/" + v.direction() + " đã ghép với cửa khác");
    }
}
```
`createCamera`: sau `ensureCameraAvailable` gọi `kiemTraGhepCua(values, null)`; tạo camera rồi `camera.datLoiDi(values.type(), values.rtspUrl(), values.gate(), values.direction(), values.doorId())`. `updateCamera`: `kiemTraGhepCua(values, id)`; `String url = RtspUrls.giuMatKhau(values.rtspUrl(), camera.getRtspUrl());` rồi `camera.update(...)` + `camera.datLoiDi(values.type(), url, ...)`. `cameraDto` trả thêm `camera.getType(), RtspUrls.che(camera.getRtspUrl()), camera.getGate(), camera.getDirection(), camera.getDoorId(), camera.isTrucTuyen()`.
- [ ] **Step 9:** `./mvnw -q -pl access-service test -Dtest='RtspUrlsTest,AccessSecurityServiceTest'` → PASS.
- [ ] **Step 10:** Commit `feat:[BE][Access] Camera RTSP/KIOSK, che mat khau RTSP, ghep cua theo loi di`.

### Task 3: Cảnh báo cửa mất kết nối

**Files:** Modify `AlertService.java`, `AlertServiceTest.java`.

**Interfaces — Produces:** `Optional<AlertResponse> AlertService.cuaMatKetNoi(String deviceId, String tenCua, String moTa)` (`@Transactional`), `void AlertService.cuaMatKetNoiAnToan(String deviceId, String tenCua, String moTa)` (tự mở transaction, nuốt lỗi).

- [ ] **Step 1: Test** (cùng khung mock của `AlertServiceTest`):
```java
@Test void cuaMatKetNoiTaoCanhBaoCao() {
    when(alerts.timDeGop(eq("CUA_MAT_KET_NOI"), eq("ESP32-AAAAAA"), isNull(), any())).thenReturn(List.of());
    when(alerts.saveAndFlush(any(SecurityAlert.class))).thenAnswer(i -> i.getArgument(0));
    AlertResponse r = service.cuaMatKetNoi("ESP32-AAAAAA", "Cửa sảnh A", "Cửa mất kết nối").orElseThrow();
    assertThat(r.loai()).isEqualTo("CUA_MAT_KET_NOI");
    assertThat(r.mucDo()).isEqualTo("CAO");
    assertThat(r.accessEventId()).isNull();
    verify(outbox).record(any(SecurityAlertEvent.class));
}
@Test void cuaMatKetNoiLapLaiThiGop() {
    SecurityAlert cu = SecurityAlert.cuaMatKetNoi("ESP32-AAAAAA", "Cửa sảnh A", "x", Instant.now());
    when(alerts.timDeGop(eq("CUA_MAT_KET_NOI"), eq("ESP32-AAAAAA"), isNull(), any())).thenReturn(List.of(cu));
    when(alerts.tangLapLai(eq(cu.getId()), any())).thenReturn(1);
    when(alerts.findById(cu.getId())).thenReturn(Optional.of(cu));
    service.cuaMatKetNoi("ESP32-AAAAAA", "Cửa sảnh A", "x");
    verify(alerts, never()).saveAndFlush(any());
}
```
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3:** Tách phần gộp-hoặc-tạo của `tuEvent` thành:
```java
private AlertResponse gopHoacTao(String loai, String dinhDanh, String cong, Supplier<SecurityAlert> taoMoi) {
    Instant now = Instant.now();
    Optional<SecurityAlert> cu = alerts.timDeGop(loai, dinhDanh, cong, now.minusSeconds(CUA_SO_GOP_GIAY))
            .stream().findFirst();
    SecurityAlert a;
    String eventType;
    // UPDATE nguyen tu co dieu kien MOI: neu bao ve vua chot thi 0 dong -> tao canh bao moi.
    if (cu.isPresent() && alerts.tangLapLai(cu.get().getId(), now) == 1) {
        a = alerts.findById(cu.get().getId()).orElseThrow();
        eventType = SecurityAlertEvent.REPEATED;
    } else {
        a = alerts.saveAndFlush(taoMoi.get());
        eventType = SecurityAlertEvent.RAISED;
    }
    outbox.record(SecurityAlertEvent.of(a, eventType));
    AlertResponse dto = AlertResponse.from(a);
    publisher.publishEvent(new AlertChanged(AlertChanged.MOI, dto));
    return dto;
}
```
`tuEvent` gọi `gopHoacTao(pl.loai(), e.getIdentifier(), e.getGate(), () -> new SecurityAlert(pl.loai(), pl.mucDo(), e, Instant.now()))`. Thêm:
```java
@Transactional
public Optional<AlertResponse> cuaMatKetNoi(String deviceId, String tenCua, String moTa) {
    return Optional.of(gopHoacTao("CUA_MAT_KET_NOI", deviceId, null,
            () -> SecurityAlert.cuaMatKetNoi(deviceId, tenCua, moTa, Instant.now())));
}

/** Goi tu luong MQTT / sau commit: canh bao hong chi log, khong lam hong luong goi. */
public void cuaMatKetNoiAnToan(String deviceId, String tenCua, String moTa) {
    try {
        tx.executeWithoutResult(s -> cuaMatKetNoi(deviceId, tenCua, moTa));
    } catch (RuntimeException ex) {
        log.error("Khong ghi duoc canh bao cua {}: {}", deviceId, ex.toString());
    }
}
```
`TIEU_DE` thêm `"CUA_MAT_KET_NOI", "Cửa tự động mất kết nối"`.
- [ ] **Step 4:** Run `AlertServiceTest` → PASS.
- [ ] **Step 5:** Commit `feat:[BE][Access] Canh bao CUA_MAT_KET_NOI, gop chung co che 60 giay`.

### Task 4: FaceScanService phát `LuotDuocVao`

**Files:** Create `LuotDuocVao.java`; Modify `FaceScanService.java`, `FaceScanServiceTest.java`.

**Interfaces — Produces:** `public record LuotDuocVao(UUID accessEventId, String gate, String direction) { }`. `FaceScanService(AccessEventRepository, int, AlertService, ApplicationEventPublisher)`.

- [ ] **Step 1: Test** — trong `datNguong()` đổi thành `service = spy(new FaceScanService(events, 2000, alerts, publisher));` với `@Mock ApplicationEventPublisher publisher;`. Thêm (dùng helper `aiTraVe`, `residenceTraVe` và cách gọi `nhanDang` sẵn có trong file; `events.saveAndFlush` trả lại đối số):
```java
@Test @DisplayName("ALLOWED ghi dong moi -> phat dung mot LuotDuocVao, khung sau cung luot thi khong")
void allowedPhatMotLan() {
    when(events.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
    residenceTraVe("Nguyen Van A", "A1-0101", "ACTIVE");
    aiTraVe(new FaceScanService.MatNhanDuoc(new int[]{0, 0, 10, 10}, MA_CU_DAN, 0.82, 0.95));
    service.nhanDang(ANH, "f.jpg", "SANH_A", "IN");
    service.nhanDang(ANH, "f.jpg", "SANH_A", "IN");
    verify(publisher, times(1)).publishEvent(argThat((Object o) -> o instanceof LuotDuocVao l
            && l.gate().equals("SANH_A") && l.direction().equals("IN")));
}

@Test void deniedVaPendingKhongPhat() {
    when(events.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
    aiTraVe(new FaceScanService.MatNhanDuoc(new int[]{0, 0, 10, 10}, null, 0.10, 0.95),
            new FaceScanService.MatNhanDuoc(new int[]{0, 0, 10, 10}, MA_CU_DAN, 0.45, 0.95));
    service.nhanDang(ANH, "f.jpg", "SANH_A", "IN");
    verify(publisher, never()).publishEvent(any(LuotDuocVao.class));
}

@Test void baoVeChoVaoThiPhat() {
    when(events.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
    aiTraVe(new FaceScanService.MatNhanDuoc(new int[]{0, 0, 10, 10}, MA_CU_DAN, 0.45, 0.95));
    String pending = service.nhanDang(ANH, "f.jpg", "SANH_A", "IN").get(0).pendingId();
    service.xacNhan(UUID.fromString(pending), true, UUID.randomUUID());
    verify(publisher).publishEvent(any(LuotDuocVao.class));
}
```
(Nếu `events.ketQuaDaDinhDoat` cần stub cho nhánh hỏi bảo vệ, stub `Optional.empty()` như các test cùng nhánh trong file.)
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3:** `LuotDuocVao.java`:
```java
/**
 * Mot dong access_event ALLOWED vua duoc ghi tu quet mat. DoorService nghe sau commit va mo
 * cua ghep voi loi di (gate, direction). Chi phat khi DA GHI dong moi — 20 khung hinh cua
 * cung mot luot di qua la mot lenh mo, khong phai 20.
 */
public record LuotDuocVao(UUID accessEventId, String gate, String direction) { }
```
`FaceScanService`: thêm field `private final ApplicationEventPublisher publisher;` và tham số cuối constructor. Trong `ghiNeuChuaTrung`, sau dòng `alerts.tuEventAnToan(saved);`:
```java
        if (AccessEvent.DECISION_ALLOWED.equals(decision)) {
            publisher.publishEvent(new LuotDuocVao(saved.getId(), gate, direction));
        }
```
- [ ] **Step 4:** Run cả `FaceScanServiceTest` → PASS (test cũ không đổi hành vi).
- [ ] **Step 5:** Commit `feat:[BE][Access] Phat LuotDuocVao khi quet mat ghi mot dong ALLOWED`.

### Task 5: DoorActuator + DoorService + API cửa

**Files:** Create `DoorActuator.java`, `SimulatedDoorActuator.java`, `TrangThaiCuaNhan.java`, `DoorChanged.java`, `DoorService.java`, `DoorController.java`, `realtime/DoorBroadcaster.java`, test `DoorServiceTest.java`; Modify `AccessEvent.java`, `AccessDto.java`, `application.yml`.

**Interfaces — Consumes:** Task 1, 3, 4. **Produces:**
- `interface DoorActuator { void open(DoorDevice door, Duration hold); }` — ném `AccessApiException(503)` khi không gửi được.
- `record TrangThaiCuaNhan(String deviceId, String payload)`; `record DoorChanged(AccessDto.DoorResponse data)` với `TYPE = "door.state"`.
- `AccessDto.DoorResponse(UUID id, String deviceId, String ten, String trangThai, boolean trucTuyen, Boolean dangKhoa, Boolean cuaDangMo, String firmware, String ip, Instant lanCuoiThay, List<String> cameras)`, `DoorUpdateRequest(@Size(max=120) String ten, @NotBlank String trangThai)`, `DoorOpenRequest(@Size(max=200) String lyDo)`.
- `AccessEvent.moTay(String deviceId, String tenCua, String gate, String lyDo, UUID operatorId)`; hằng `ACCESS_METHOD_MANUAL_OPEN = "MANUAL_OPEN"`, `SUBJECT_TYPE_DOOR = "DOOR"`.
- `DoorService`: `moTuDong(String gate, String direction)`, `DoorResponse moTay(UUID id, String lyDo, UUID operatorId)`, `nhanTrangThai(String deviceId, String payload)`, `List<DoorResponse> danhSach()`, `DoorResponse capNhat(UUID id, DoorUpdateRequest req)`.

- [ ] **Step 1: Test `DoorServiceTest`** (Mockito thuần):
```java
@ExtendWith(MockitoExtension.class)
class DoorServiceTest {
    @Mock DoorDeviceRepository doors;
    @Mock SecurityCameraRepository cameras;
    @Mock AccessEventRepository events;
    @Mock DoorActuator actuator;
    @Mock AlertService alerts;
    @Mock ApplicationEventPublisher publisher;
    DoorService service;

    @BeforeEach void tao() {
        service = new DoorService(doors, cameras, events, actuator, alerts, publisher, new ObjectMapper(), 3000);
    }

    private DoorDevice cua(String trangThai, boolean online) {
        DoorDevice d = new DoorDevice("ESP32-AAAAAA", Instant.now());
        if (!DoorDevice.CHO_DUYET.equals(trangThai)) d.doiTenVaTrangThai("Cửa sảnh A", trangThai, Instant.now());
        d.ghiTrangThai(online, true, false, "1.0.0", "10.0.0.60", Instant.now());
        return d;
    }

    private void ghep(DoorDevice d) {
        SecurityCamera c = new SecurityCamera("Cam A", "Sảnh A", "ONLINE", "10.0.0.5", "1080P", "Tapo");
        c.datLoiDi("RTSP", "rtsp://u:p@10.0.0.5/s", "SANH_A", "IN", d.getId());
        when(cameras.findByGateAndDirectionAndDoorIdIsNotNull("SANH_A", "IN")).thenReturn(List.of(c));
        when(doors.findById(d.getId())).thenReturn(Optional.of(d));
    }

    @Test void cuaHoatDongOnlineThiMo() {
        DoorDevice d = cua(DoorDevice.HOAT_DONG, true); ghep(d);
        service.moTuDong("SANH_A", "IN");
        verify(actuator).open(d, Duration.ofMillis(3000));
    }
    @Test void cuaChuaDuyetKhongMo() {
        DoorDevice d = cua(DoorDevice.CHO_DUYET, true); ghep(d);
        service.moTuDong("SANH_A", "IN");
        verify(actuator, never()).open(any(), any());
    }
    @Test void cuaOfflineThiCanhBaoKhongMo() {
        DoorDevice d = cua(DoorDevice.HOAT_DONG, false); ghep(d);
        service.moTuDong("SANH_A", "IN");
        verify(actuator, never()).open(any(), any());
        verify(alerts).cuaMatKetNoiAnToan(eq("ESP32-AAAAAA"), eq("Cửa sảnh A"), anyString());
    }
    @Test void loiDiChuaGhepThiKhongLamGi() {
        when(cameras.findByGateAndDirectionAndDoorIdIsNotNull("SANH_B", "IN")).thenReturn(List.of());
        service.moTuDong("SANH_B", "IN");
        verifyNoInteractions(actuator);
    }
    @Test void guiLenhLoiKhongNemRaNgoai() {
        DoorDevice d = cua(DoorDevice.HOAT_DONG, true); ghep(d);
        doThrow(new AccessApiException(HttpStatus.SERVICE_UNAVAILABLE, "mqtt")).when(actuator).open(any(), any());
        assertThatCode(() -> service.moTuDong("SANH_A", "IN")).doesNotThrowAnyException();
        verify(alerts).cuaMatKetNoiAnToan(eq("ESP32-AAAAAA"), any(), anyString());
    }
    @Test void moTayGhiNhatKyRoiMo() {
        DoorDevice d = cua(DoorDevice.HOAT_DONG, true);
        when(doors.findById(d.getId())).thenReturn(Optional.of(d));
        UUID baoVe = UUID.randomUUID();
        service.moTay(d.getId(), "khách quên mã QR", baoVe);
        InOrder thuTu = inOrder(events, actuator);
        thuTu.verify(events).saveAndFlush(argThat(e -> "MANUAL_OPEN".equals(e.getAccessMethod())
                && baoVe.equals(e.getOperatorId()) && "khách quên mã QR".equals(e.getNote())
                && "ALLOWED".equals(e.getDecision())));
        thuTu.verify(actuator).open(d, Duration.ofMillis(3000));
    }
    @Test void moThuCuaChoDuyetDuoc() {
        DoorDevice d = cua(DoorDevice.CHO_DUYET, true);
        when(doors.findById(d.getId())).thenReturn(Optional.of(d));
        service.moTay(d.getId(), null, UUID.randomUUID());
        verify(actuator).open(d, Duration.ofMillis(3000));
    }
    @Test void moTayCuaOfflineBao409() {
        DoorDevice d = cua(DoorDevice.HOAT_DONG, false);
        when(doors.findById(d.getId())).thenReturn(Optional.of(d));
        assertThatThrownBy(() -> service.moTay(d.getId(), null, UUID.randomUUID()))
                .isInstanceOf(AccessApiException.class).hasMessageContaining("mất kết nối");
        verifyNoInteractions(events, actuator);
    }
    @Test void thietBiLaTuKhaiBaoChoDuyet() {
        when(doors.findByDeviceId("ESP32-BBBBBB")).thenReturn(Optional.empty());
        when(doors.save(any(DoorDevice.class))).thenAnswer(i -> i.getArgument(0));
        service.nhanTrangThai("ESP32-BBBBBB", "{\"online\":true,\"locked\":true,\"fw\":\"1.0.0\"}");
        verify(doors, atLeastOnce()).save(argThat(d -> d.getDeviceId().equals("ESP32-BBBBBB")
                && d.getTrangThai().equals(DoorDevice.CHO_DUYET) && d.isTrucTuyen()));
        verify(publisher).publishEvent(any(DoorChanged.class));
    }
    @Test void lwtCuaHoatDongThiCanhBao() {
        DoorDevice d = cua(DoorDevice.HOAT_DONG, true);
        when(doors.findByDeviceId("ESP32-AAAAAA")).thenReturn(Optional.of(d));
        when(doors.save(any(DoorDevice.class))).thenAnswer(i -> i.getArgument(0));
        service.nhanTrangThai("ESP32-AAAAAA", "{\"online\":false}");
        assertThat(d.isTrucTuyen()).isFalse();
        assertThat(d.getDangKhoa()).isTrue();   // LWT khong mang locked -> giu gia tri cu
        verify(alerts).cuaMatKetNoiAnToan(eq("ESP32-AAAAAA"), eq("Cửa sảnh A"), anyString());
    }
    @Test void deviceIdBayHoacJsonHongThiBoQua() {
        service.nhanTrangThai("../../etc", "{\"online\":true}");
        service.nhanTrangThai("ESP32-CCCCCC", "khong-phai-json");
        verifyNoInteractions(doors, publisher);
    }
    @Test void hoatDongPhaiCoTen() {
        DoorDevice d = cua(DoorDevice.CHO_DUYET, true);
        when(doors.findById(d.getId())).thenReturn(Optional.of(d));
        assertThatThrownBy(() -> service.capNhat(d.getId(), new AccessDto.DoorUpdateRequest(" ", "HOAT_DONG")))
                .isInstanceOf(AccessApiException.class).hasMessageContaining("tên");
    }
}
```
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3: `AccessEvent.moTay`**
```java
    /** Danh dau hang do bao ve mo cua tu xa — xem DoorService.moTay. */
    static final String ACCESS_METHOD_MANUAL_OPEN = "MANUAL_OPEN";
    static final String SUBJECT_TYPE_DOOR = "DOOR";

    /**
     * Bao ve mo cua tu xa. identifier = deviceId (biet chinh xac cua nao), chieu luon IN vi
     * mo tay khong biet nguoi di vao hay di ra, note = ly do bao ve nhap.
     */
    public static AccessEvent moTay(String deviceId, String tenCua, String gate, String lyDo, UUID operatorId) {
        AccessEvent e = new AccessEvent(SUBJECT_TYPE_DOOR, tenCua == null ? deviceId : tenCua, deviceId, null,
                ACCESS_METHOD_MANUAL_OPEN, "IN", DECISION_ALLOWED, lyDo, operatorId);
        e.gate = gate;
        return e;
    }
```
- [ ] **Step 4: Các file nhỏ**
```java
/** Truu tuong hoa cua (ADR-0008, spec 2026-10-18 muc 7). Tang nghiep vu khong biet co ESP32. */
public interface DoorActuator {
    /** Mo trong {@code hold} roi thiet bi TU khoa lai. Khong gui duoc -> AccessApiException 503. */
    void open(DoorDevice door, Duration hold);
}

@Component
@ConditionalOnProperty(name = "door.driver", havingValue = "simulated", matchIfMissing = true)
class SimulatedDoorActuator implements DoorActuator {
    private static final Logger log = LoggerFactory.getLogger(SimulatedDoorActuator.class);
    @Override public void open(DoorDevice door, Duration hold) {
        log.info("[MO PHONG] Mo cua {} ({}) trong {} ms", door.getTen(), door.getDeviceId(), hold.toMillis());
    }
}

/** Mot ban tin trang thai tu MQTT — tach khoi MqttDoorActuator de DoorService khong vong phu thuoc. */
public record TrangThaiCuaNhan(String deviceId, String payload) { }

/** Cua doi trang thai — DoorBroadcaster day len WS sau commit. */
public record DoorChanged(AccessDto.DoorResponse data) {
    public static final String TYPE = "door.state";
}
```
`realtime/DoorBroadcaster.java` chép đúng khung `AlertBroadcaster`, nghe `DoorChanged`, gửi `Map.of("type", DoorChanged.TYPE, "data", e.data())`.
- [ ] **Step 5: `DoorService.java`**
```java
@Service
public class DoorService {

    private static final Logger log = LoggerFactory.getLogger(DoorService.class);
    private static final Pattern MA_THIET_BI = Pattern.compile("^[A-Za-z0-9-]{3,40}$");
    private static final Set<String> TRANG_THAI = Set.of(DoorDevice.CHO_DUYET, DoorDevice.HOAT_DONG, DoorDevice.VO_HIEU);

    private final DoorDeviceRepository doors;
    private final SecurityCameraRepository cameras;
    private final AccessEventRepository events;
    private final DoorActuator actuator;
    private final AlertService alerts;
    private final ApplicationEventPublisher publisher;
    private final ObjectMapper json;
    private final Duration giuMo;

    DoorService(DoorDeviceRepository doors, SecurityCameraRepository cameras, AccessEventRepository events,
                DoorActuator actuator, AlertService alerts, ApplicationEventPublisher publisher, ObjectMapper json,
                @Value("${door.hold-ms:3000}") long giuMoMs) {
        this.doors = doors; this.cameras = cameras; this.events = events; this.actuator = actuator;
        this.alerts = alerts; this.publisher = publisher; this.json = json;
        this.giuMo = Duration.ofMillis(giuMoMs);
    }

    /**
     * Sau khi nhat ky ALLOWED da COMMIT. Quet mat ghi event ngoai transaction nen
     * fallbackExecution = true: chay ngay, luc do dong da nam trong DB.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void khiDuocVao(LuotDuocVao e) {
        moTuDong(e.gate(), e.direction());
    }

    @EventListener
    void khiNhanTrangThai(TrangThaiCuaNhan e) {
        nhanTrangThai(e.deviceId(), e.payload());
    }

    /** KHONG BAO GIO nem: chay tren luong quet mat, nguoi da duoc cho vao trong nhat ky roi. */
    void moTuDong(String gate, String direction) {
        try {
            cameras.findByGateAndDirectionAndDoorIdIsNotNull(gate, direction).stream()
                    .map(SecurityCamera::getDoorId).distinct()
                    .forEach(id -> doors.findById(id).ifPresent(this::moNeuDuoc));
        } catch (RuntimeException ex) {
            log.error("Mo cua tu dong cho {}/{} that bai: {}", gate, direction, ex.toString());
        }
    }

    private void moNeuDuoc(DoorDevice d) {
        if (!DoorDevice.HOAT_DONG.equals(d.getTrangThai())) return;
        if (!d.isTrucTuyen()) {
            alerts.cuaMatKetNoiAnToan(d.getDeviceId(), d.getTen(), "Cửa mất kết nối nên không mở được cho lượt vừa được phép");
            return;
        }
        try {
            actuator.open(d, giuMo);
        } catch (RuntimeException ex) {
            log.error("Gui lenh mo cua {} that bai: {}", d.getDeviceId(), ex.toString());
            alerts.cuaMatKetNoiAnToan(d.getDeviceId(), d.getTen(), "Không gửi được lệnh mở cửa");
        }
    }

    /**
     * Bao ve mo tu xa. Ghi nhat ky TRUOC, gui lenh SAU, cung transaction: gui hong thi
     * nhat ky rollback — khong de lai dong "da mo" cho mot cua khong he mo.
     */
    @Transactional
    public AccessDto.DoorResponse moTay(UUID id, String lyDo, UUID operatorId) {
        DoorDevice d = tim(id);
        if (DoorDevice.VO_HIEU.equals(d.getTrangThai())) {
            throw new AccessApiException(HttpStatus.CONFLICT, "cửa đã bị vô hiệu");
        }
        if (!d.isTrucTuyen()) {
            throw new AccessApiException(HttpStatus.CONFLICT, "cửa đang mất kết nối, không mở được");
        }
        List<SecurityCamera> ghep = cameras.findByDoorId(id);
        String gate = ghep.isEmpty() ? null : ghep.get(0).getGate();
        events.saveAndFlush(AccessEvent.moTay(d.getDeviceId(), d.getTen(), gate, sach(lyDo, 200), operatorId));
        actuator.open(d, giuMo);
        return dto(d, ghep);
    }

    /**
     * Ban tin tu srp/door/{deviceId}/state. KHONG @Transactional: canh bao ben duoi tu mo
     * transaction rieng, loi o do khong duoc cuon lai trang thai cua.
     */
    public void nhanTrangThai(String deviceId, String payload) {
        if (deviceId == null || !MA_THIET_BI.matcher(deviceId).matches()) {
            log.warn("Bo ban tin trang thai: deviceId khong hop le {}", deviceId);
            return;
        }
        JsonNode n;
        try {
            n = json.readTree(payload);
        } catch (Exception ex) {
            log.warn("Bo ban tin trang thai cua {}: khong phai JSON", deviceId);
            return;
        }
        Instant now = Instant.now();
        DoorDevice d = doors.findByDeviceId(deviceId).orElseGet(() -> doors.save(new DoorDevice(deviceId, now)));
        boolean matKetNoi = d.ghiTrangThai(n.path("online").asBoolean(false), bool(n, "locked"),
                bool(n, "doorOpen"), text(n, "fw"), text(n, "ip"), now);
        doors.save(d);
        publisher.publishEvent(new DoorChanged(dto(d, cameras.findByDoorId(d.getId()))));
        if (matKetNoi && DoorDevice.HOAT_DONG.equals(d.getTrangThai())) {
            alerts.cuaMatKetNoiAnToan(d.getDeviceId(), d.getTen(), "Cửa mất kết nối với máy chủ");
        }
    }

    @Transactional(readOnly = true)
    public List<AccessDto.DoorResponse> danhSach() {
        return doors.findAllByOrderByTaoLucAsc().stream().map(d -> dto(d, cameras.findByDoorId(d.getId()))).toList();
    }

    @Transactional
    public AccessDto.DoorResponse capNhat(UUID id, AccessDto.DoorUpdateRequest req) {
        DoorDevice d = tim(id);
        String tt = req.trangThai().trim().toUpperCase(Locale.ROOT);
        if (!TRANG_THAI.contains(tt)) throw new AccessApiException(HttpStatus.BAD_REQUEST, "trạng thái cửa không hợp lệ");
        String ten = sach(req.ten(), 120);
        if (DoorDevice.HOAT_DONG.equals(tt) && ten == null) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "cần đặt tên cửa trước khi duyệt");
        }
        d.doiTenVaTrangThai(ten, tt, Instant.now());
        AccessDto.DoorResponse r = dto(doors.save(d), cameras.findByDoorId(id));
        publisher.publishEvent(new DoorChanged(r));
        return r;
    }

    private DoorDevice tim(UUID id) {
        return doors.findById(id).orElseThrow(() -> new AccessApiException(HttpStatus.NOT_FOUND, "không tìm thấy cửa"));
    }

    private static AccessDto.DoorResponse dto(DoorDevice d, List<SecurityCamera> ghep) {
        return new AccessDto.DoorResponse(d.getId(), d.getDeviceId(), d.getTen(), d.getTrangThai(), d.isTrucTuyen(),
                d.getDangKhoa(), d.getCuaDangMo(), d.getFirmware(), d.getIp(), d.getLanCuoiThay(),
                ghep.stream().map(SecurityCamera::getName).toList());
    }

    private static Boolean bool(JsonNode n, String k) { return n.hasNonNull(k) ? n.get(k).asBoolean() : null; }
    private static String text(JsonNode n, String k) { return n.hasNonNull(k) ? sach(n.get(k).asText(), 60) : null; }

    private static String sach(String s, int max) {
        if (s == null || s.isBlank()) return null;
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }
}
```
- [ ] **Step 6: `DoorController.java`**
```java
/** Cua tu dong (spec 2026-10-18 muc 5.3). Qua gateway: /api/v1/access/security/doors/**, chi SECURITY. */
@RestController
@RequestMapping("/security/doors")
class DoorController {
    private final DoorService service;
    DoorController(DoorService service) { this.service = service; }

    @GetMapping
    List<AccessDto.DoorResponse> danhSach() { return service.danhSach(); }

    @PatchMapping("/{id}")
    AccessDto.DoorResponse capNhat(@PathVariable UUID id, @Valid @RequestBody AccessDto.DoorUpdateRequest req) {
        return service.capNhat(id, req);
    }

    @PostMapping("/{id}/open")
    AccessDto.DoorResponse mo(@PathVariable UUID id, @RequestHeader("X-User-Id") UUID operatorId,
                              @Valid @RequestBody(required = false) AccessDto.DoorOpenRequest req) {
        return service.moTay(id, req == null ? null : req.lyDo(), operatorId);
    }
}
```
- [ ] **Step 7: `application.yml`** (sau khối `access:`):
```yaml
# Cua tu dong (spec 2026-10-18). simulated = chi ghi log, khong can broker; mqtt = ESP32 that/gia.
door:
  driver: ${DOOR_DRIVER:simulated}
  hold-ms: 3000

mqtt:
  uri: ${MQTT_URI:tcp://localhost:1883}
  username: ${MQTT_USERNAME:srp-access}
  password: ${MQTT_PASSWORD:srp_access_dev}
  client-id: ${MQTT_CLIENT_ID:access-service}
```
- [ ] **Step 8:** `./mvnw -q -pl access-service test` → toàn bộ PASS.
- [ ] **Step 9:** Commit `feat:[BE][Access] DoorService: mo cua tu dong sau commit, mo tu xa, thiet bi tu khai bao`.

### Task 6: MqttDoorActuator

**Files:** Create `MqttDoorActuator.java`, test `MqttDoorActuatorTest.java`; Modify `backend/access-service/pom.xml`.

**Interfaces — Consumes:** `DoorActuator`, `TrangThaiCuaNhan`. **Produces:** bean khi `door.driver=mqtt`.

- [ ] **Step 1:** `pom.xml` thêm:
```xml
        <!-- MQTT toi thiet bi cua (ADR-0013) -->
        <dependency>
            <groupId>org.eclipse.paho</groupId>
            <artifactId>org.eclipse.paho.client.mqttv3</artifactId>
            <version>1.2.5</version>
        </dependency>
```
- [ ] **Step 2: Test** (client Paho giả qua constructor package-private):
```java
@Test void lenhMoDungTopicVaPayload() throws Exception {
    MqttClient client = mock(MqttClient.class);
    when(client.isConnected()).thenReturn(true);
    MqttDoorActuator a = new MqttDoorActuator(client, "u", "p", new ObjectMapper(), mock(ApplicationEventPublisher.class));
    DoorDevice d = new DoorDevice("ESP32-AAAAAA", Instant.now());
    long truoc = Instant.now().getEpochSecond();
    a.open(d, Duration.ofMillis(3000));
    ArgumentCaptor<byte[]> body = ArgumentCaptor.forClass(byte[].class);
    verify(client).publish(eq("srp/door/ESP32-AAAAAA/cmd"), body.capture(), eq(1), eq(false));
    JsonNode n = new ObjectMapper().readTree(body.getValue());
    assertThat(n.get("holdMs").asLong()).isEqualTo(3000);
    assertThat(n.get("expiresAt").asLong()).isBetween(truoc + 4, truoc + 6);
    assertThat(UUID.fromString(n.get("cmdId").asText())).isNotNull();
}
@Test void mqttLoiThi503() throws Exception {
    MqttClient client = mock(MqttClient.class);
    when(client.isConnected()).thenReturn(true);
    doThrow(new MqttException(MqttException.REASON_CODE_CLIENT_NOT_CONNECTED)).when(client)
            .publish(anyString(), any(byte[].class), anyInt(), anyBoolean());
    MqttDoorActuator a = new MqttDoorActuator(client, "u", "p", new ObjectMapper(), mock(ApplicationEventPublisher.class));
    assertThatThrownBy(() -> a.open(new DoorDevice("ESP32-AAAAAA", Instant.now()), Duration.ofSeconds(3)))
            .isInstanceOf(AccessApiException.class)
            .extracting(e -> ((AccessApiException) e).getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
}
@Test void banTinTrangThaiThanhSpringEvent() throws Exception {
    ApplicationEventPublisher pub = mock(ApplicationEventPublisher.class);
    MqttDoorActuator a = new MqttDoorActuator(mock(MqttClient.class), "u", "p", new ObjectMapper(), pub);
    a.messageArrived("srp/door/ESP32-AAAAAA/state", new MqttMessage("{\"online\":true}".getBytes()));
    verify(pub).publishEvent(new TrangThaiCuaNhan("ESP32-AAAAAA", "{\"online\":true}"));
}
```
(Kiểm tra tên getter trạng thái của `AccessApiException`; dùng đúng tên có trong lớp.)
- [ ] **Step 3:** Run → FAIL.
- [ ] **Step 4: `MqttDoorActuator.java`**
```java
/**
 * Gui lenh mo toi ESP32 qua Mosquitto va nhan trang thai ve (ADR-0013). Chi bat khi
 * door.driver=mqtt. Broker chet luc khoi dong KHONG lam chet access-service: giuKetNoi()
 * thu lai moi 5 giay, trong luc do moi lenh mo tra 503.
 */
@Component
@ConditionalOnProperty(name = "door.driver", havingValue = "mqtt")
class MqttDoorActuator implements DoorActuator, MqttCallback {

    private static final Logger log = LoggerFactory.getLogger(MqttDoorActuator.class);
    static final String TOPIC_TRANG_THAI = "srp/door/+/state";
    private static final long HAN_LENH_GIAY = 5;

    private final MqttClient client;
    private final String username;
    private final String password;
    private final ObjectMapper json;
    private final ApplicationEventPublisher publisher;

    @Autowired
    MqttDoorActuator(@Value("${mqtt.uri}") String uri, @Value("${mqtt.client-id}") String clientId,
                     @Value("${mqtt.username}") String username, @Value("${mqtt.password}") String password,
                     ObjectMapper json, ApplicationEventPublisher publisher) throws MqttException {
        this(new MqttClient(uri, clientId, new MemoryPersistence()), username, password, json, publisher);
    }

    MqttDoorActuator(MqttClient client, String username, String password, ObjectMapper json,
                     ApplicationEventPublisher publisher) {
        this.client = client;
        this.username = username;
        this.password = password;
        this.json = json;
        this.publisher = publisher;
        client.setCallback(this);
        // publish QoS 1 cho broker xac nhan; khong de mot broker treo giu luong quet mat mai mai.
        client.setTimeToWait(2000);
    }

    /** Ket noi + subscribe NGOAI luong callback cua Paho (goi blocking trong callback de deadlock). */
    @Scheduled(initialDelay = 0, fixedDelay = 5000)
    void giuKetNoi() {
        if (client.isConnected()) return;
        MqttConnectOptions o = new MqttConnectOptions();
        o.setUserName(username);
        o.setPassword(password.toCharArray());
        o.setCleanSession(true);
        o.setConnectionTimeout(3);
        o.setKeepAliveInterval(20);
        try {
            client.connect(o);
            client.subscribe(TOPIC_TRANG_THAI, 1);
            log.info("Da ket noi MQTT {} va theo doi {}", client.getServerURI(), TOPIC_TRANG_THAI);
        } catch (MqttException e) {
            log.warn("Chua ket noi duoc MQTT {}: {} — thu lai sau 5 giay", client.getServerURI(), e.getMessage());
        }
    }

    @Override
    public void open(DoorDevice door, Duration hold) {
        try {
            byte[] body = json.writeValueAsBytes(Map.of(
                    "cmdId", UUID.randomUUID().toString(),
                    "holdMs", hold.toMillis(),
                    "expiresAt", Instant.now().getEpochSecond() + HAN_LENH_GIAY));
            client.publish("srp/door/" + door.getDeviceId() + "/cmd", body, 1, false);
        } catch (MqttException | JsonProcessingException e) {
            throw new AccessApiException(HttpStatus.SERVICE_UNAVAILABLE, "Không gửi được lệnh tới cửa: " + e.getMessage());
        }
    }

    @Override
    public void messageArrived(String topic, MqttMessage message) {
        // Nem trong callback la Paho cat ket noi — moi loi deu phai nuot o day.
        try {
            String[] p = topic.split("/");
            if (p.length == 4) {
                publisher.publishEvent(new TrangThaiCuaNhan(p[2], new String(message.getPayload(), StandardCharsets.UTF_8)));
            }
        } catch (RuntimeException e) {
            log.error("Xu ly ban tin {} that bai: {}", topic, e.toString());
        }
    }

    @Override
    public void connectionLost(Throwable cause) {
        log.warn("Mat ket noi MQTT: {}", cause.toString());
    }

    @Override
    public void deliveryComplete(IMqttDeliveryToken token) { }

    @PreDestroy
    void dong() {
        try {
            if (client.isConnected()) client.disconnect();
            client.close();
        } catch (MqttException e) {
            log.debug("Dong MQTT: {}", e.getMessage());
        }
    }
}
```
- [ ] **Step 5:** Run `MqttDoorActuatorTest` + toàn bộ access-service → PASS.
- [ ] **Step 6:** Commit `feat:[BE][Access] MqttDoorActuator: lenh mo qua Mosquitto, nhan trang thai cua`.

### Task 7: Mosquitto trong compose

**Files:** Create `infra/mosquitto/mosquitto.conf`, `infra/mosquitto/acl`, `infra/mosquitto/khoi-dong.sh`; Modify `docker-compose.infra.yml`, `docker-compose.yml`, `.env.example`.

- [ ] **Step 1: `mosquitto.conf`**
```
# Broker cho cua tu dong (ADR-0013). Chi mo trong LAN, chua TLS — xem spec 2026-10-18 muc 10.
listener 1883
allow_anonymous false
password_file /tmp/passwd
acl_file /mosquitto/config/acl
persistence false
log_dest stdout
log_type error
log_type warning
log_type notice
```
- [ ] **Step 2: `acl`**
```
# access-service: gui lenh moi cua, nhan trang thai moi cua.
user srp-access
topic readwrite srp/door/#

# Moi thiet bi (tai khoan chung srp-door, clientId = deviceId) chi doc lenh va ghi trang thai CUA CHINH NO.
pattern read srp/door/%c/cmd
pattern write srp/door/%c/state
```
- [ ] **Step 3: `khoi-dong.sh`** — sinh file mật khẩu từ biến môi trường, không commit hash:
```sh
#!/bin/sh
# Sinh file mat khau tu bien moi truong moi lan khoi dong (DEV ONLY), roi chay broker.
set -e
mosquitto_passwd -b -c /tmp/passwd srp-access "${MQTT_ACCESS_PASSWORD:?thieu MQTT_ACCESS_PASSWORD}"
mosquitto_passwd -b /tmp/passwd srp-door "${MQTT_DOOR_PASSWORD:?thieu MQTT_DOOR_PASSWORD}"
chown mosquitto:mosquitto /tmp/passwd
chmod 0700 /tmp/passwd
exec mosquitto -c /mosquitto/config/mosquitto.conf
```
- [ ] **Step 4: `docker-compose.infra.yml`** — thêm service trước khối `volumes:`:
```yaml
  # --- Mosquitto: lenh mo cua toi ESP32 (ADR-0013) ----------------------------
  mosquitto:
    image: eclipse-mosquitto:2.0.18
    container_name: srp-mosquitto
    entrypoint: ["/bin/sh", "/mosquitto/khoi-dong.sh"]
    environment:
      MQTT_ACCESS_PASSWORD: ${MQTT_ACCESS_PASSWORD:-srp_access_dev}   # DEV ONLY
      MQTT_DOOR_PASSWORD: ${MQTT_DOOR_PASSWORD:-srp_door_dev}         # DEV ONLY
    volumes:
      - ./infra/mosquitto/mosquitto.conf:/mosquitto/config/mosquitto.conf:ro
      - ./infra/mosquitto/acl:/mosquitto/config/acl:ro
      - ./infra/mosquitto/khoi-dong.sh:/mosquitto/khoi-dong.sh:ro
    ports:
      # ESP32 trong LAN ket noi vao day — publish ra host la co chu y.
      - "${MQTT_HOST_PORT:-1883}:1883"
    healthcheck:
      test: ["CMD-SHELL", "mosquitto_sub -h localhost -u srp-access -P \"$$MQTT_ACCESS_PASSWORD\" -t '$$SYS/broker/uptime' -C 1 -W 3"]
      interval: 10s
      timeout: 5s
      retries: 5
    networks: [srp-net]
```
(ACL của `srp-access` thêm `topic read $SYS/#` để healthcheck đọc được.)
- [ ] **Step 5: `docker-compose.yml`** — access-service thêm env `DOOR_DRIVER: ${DOOR_DRIVER:-simulated}`, `MQTT_URI: tcp://mosquitto:1883`, `MQTT_PASSWORD: ${MQTT_ACCESS_PASSWORD:-srp_access_dev}` và `depends_on: mosquitto: condition: service_started`.
- [ ] **Step 6: `.env.example`** thêm khối:
```
# --- Cua tu dong (MQTT) ---
DOOR_DRIVER=simulated        # mqtt khi co ESP32 that hoac cua gia
MQTT_HOST_PORT=1883
MQTT_ACCESS_PASSWORD=srp_access_dev
MQTT_DOOR_PASSWORD=srp_door_dev
```
- [ ] **Step 7: Kiểm tra**
```bash
docker compose -f docker-compose.infra.yml up -d mosquitto
docker exec srp-mosquitto mosquitto_pub -h localhost -u srp-door -P srp_door_dev -i ESP32-TEST01 -t srp/door/ESP32-TEST01/state -m '{"online":true}' -r
docker exec srp-mosquitto mosquitto_sub -h localhost -u srp-access -P srp_access_dev -t 'srp/door/#' -v -C 1 -W 3
```
Expected: `srp/door/ESP32-TEST01/state {"online":true}`. Thiết bị ghi topic của cửa khác (`-i ESP32-TEST01 -t srp/door/ESP32-KHAC/state`) thì bị broker bỏ qua (sub không nhận). Xóa retained: `mosquitto_pub ... -t srp/door/ESP32-TEST01/state -r -n`.
- [ ] **Step 8:** Commit `feat:[Infra] Mosquitto cho cua tu dong, ACL theo tung thiet bi`.

### Task 8: Cửa giả (ESP32 giả bằng Python)

**Files:** Create `tools/cua-gia/cua_gia.py`, `tools/cua-gia/requirements.txt`, `tools/cua-gia/README.md`.

- [ ] **Step 1: `requirements.txt`**: `paho-mqtt==2.1.0`
- [ ] **Step 2: `cua_gia.py`** — làm đúng như firmware: retained state + LWT, kiểm `expiresAt`/`cmdId`, kẹp `holdMs`, tự khóa lại, phím Enter giả lập mở/đóng cánh cửa (cảm biến MC-38):
```python
"""ESP32 gia: dong vai bo cua tu dong qua MQTT, de chay va test he thong khi chua co phan cung.

Chay:  python3 cua_gia.py --device ESP32-FAKE01
Go Enter de gia lap mo/dong canh cua (cam bien MC-38). Ctrl+C de tat -> broker phat LWT offline.
"""
import argparse, json, socket, sys, threading, time
import paho.mqtt.client as mqtt

FW = "gia-1.0.0"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--device", default="ESP32-FAKE01")
    ap.add_argument("--host", default="localhost")
    ap.add_argument("--port", type=int, default=1883)
    ap.add_argument("--password", default="srp_door_dev")
    a = ap.parse_args()

    t_cmd = f"srp/door/{a.device}/cmd"
    t_state = f"srp/door/{a.device}/state"
    st = {"locked": True, "doorOpen": False, "lastCmd": None, "timer": None}
    lock = threading.Lock()

    def bao(c):
        c.publish(t_state, json.dumps({"online": True, "locked": st["locked"], "doorOpen": st["doorOpen"],
                                       "fw": FW, "ip": socket.gethostbyname(socket.gethostname())}), qos=1, retain=True)

    def khoa_lai(c):
        with lock:
            st["locked"] = True
            st["timer"] = None
        print("🔒 Da KHOA lai")
        bao(c)

    def on_connect(c, userdata, flags, reason, props):
        if reason.is_failure:
            print(f"Ket noi that bai: {reason}"); return
        print(f"Da ket noi {a.host}:{a.port} voi ma {a.device}")
        c.subscribe(t_cmd, qos=1)
        bao(c)

    def on_message(c, userdata, msg):
        try:
            cmd = json.loads(msg.payload)
        except ValueError:
            print("Bo lenh: khong phai JSON"); return
        if time.time() > float(cmd.get("expiresAt", 0)):
            print(f"Bo lenh het han: {cmd}"); return
        if cmd.get("cmdId") == st["lastCmd"]:
            print("Bo lenh trung cmdId"); return
        hold = min(max(int(cmd.get("holdMs", 3000)), 500), 10000)
        with lock:
            st["lastCmd"] = cmd.get("cmdId")
            st["locked"] = False
            if st["timer"]:
                st["timer"].cancel()
            st["timer"] = threading.Timer(hold / 1000, khoa_lai, args=(c,))
            st["timer"].start()
        print(f"🔓 MO cua {hold} ms (cmdId {st['lastCmd']})")
        bao(c)

    c = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2, client_id=a.device)
    c.username_pw_set("srp-door", a.password)
    c.will_set(t_state, json.dumps({"online": False}), qos=1, retain=True)
    c.on_connect = on_connect
    c.on_message = on_message
    c.connect(a.host, a.port, keepalive=20)
    c.loop_start()
    try:
        for _ in sys.stdin:
            st["doorOpen"] = not st["doorOpen"]
            print("Canh cua:", "MO" if st["doorOpen"] else "DONG")
            bao(c)
    except KeyboardInterrupt:
        pass
    finally:
        # Tat dot ngot (khong disconnect sach) de broker phat LWT dung nhu ESP32 mat dien.
        c.loop_stop()
        c._sock_close()


if __name__ == "__main__":
    main()
```
- [ ] **Step 3: Kiểm tra** (Mosquitto từ Task 7 đang chạy):
```bash
python3 -m venv tools/cua-gia/.venv && tools/cua-gia/.venv/bin/pip install -q -r tools/cua-gia/requirements.txt
tools/cua-gia/.venv/bin/python tools/cua-gia/cua_gia.py --device ESP32-FAKE01 &
docker exec srp-mosquitto sh -c 'mosquitto_pub -u srp-access -P srp_access_dev -t srp/door/ESP32-FAKE01/cmd -m "{\"cmdId\":\"t1\",\"holdMs\":1500,\"expiresAt\":$(( $(date +%s) + 5 ))}"'
```
Expected: cửa giả in `🔓 MO cua 1500 ms`, sau 1,5 giây `🔒 Da KHOA lai`. Gửi lại đúng lệnh đó → `Bo lenh trung cmdId`. Lệnh `expiresAt` = 0 → `Bo lenh het han`.
- [ ] **Step 4:** `README.md` 15 dòng: cài, chạy, các phím, cách xem lệnh bằng `mosquitto_sub`. `.gitignore` thêm `tools/cua-gia/.venv/`.
- [ ] **Step 5:** Commit `feat:[Tools] Cua gia gia lap ESP32 qua MQTT`.

### Task 9: Firmware ESP32

**Files:** Create `firmware/door-esp32/door-esp32.ino`, `firmware/door-esp32/README.md`.

- [ ] **Step 1: `door-esp32.ino`** — hành vi giống hệt cửa giả (Task 8): khởi động relay KHÓA trước tiên; WiFiManager portal `SRP-Door-Setup` với 2 ô phụ (địa chỉ máy chủ, mật khẩu thiết bị) lưu bằng `Preferences`; giữ nút BOOT (GPIO0) 5 giây khi đang chạy → xóa cấu hình, khởi động lại; NTP; MQTT với LWT; nhận lệnh: từ chối khi đồng hồ chưa đồng bộ (`time(nullptr) < 1700000000`), hết hạn, trùng `cmdId`; kẹp `holdMs`; tắt relay bằng `millis()`; MC-38 chống dội 50ms; publish state retained khi đổi; kết nối lại MQTT mỗi 5 giây, relay vẫn theo timer. Hằng `RELAY = 26`, `CAM_BIEN = 27`, `RELAY_BAT = HIGH`, `FW = "1.0.0"`.
- [ ] **Step 2: `README.md`** — linh kiện, sơ đồ chân (VIN/GND/D26/D27), cài Arduino IDE + board "DOIT ESP32 DEVKIT V1" + 3 thư viện, nạp, cấu hình lần đầu, đổi `RELAY_BAT` nếu relay kích ngược, cách xem lệnh bằng `mosquitto_sub`, bảng lỗi hay gặp. Link sổ tay https://claude.ai/artifact/Cef3MbrEnC7Cjfq1AJzSbC.
- [ ] **Step 3:** Nếu có `arduino-cli`: `arduino-cli compile --fqbn esp32:esp32:esp32doit-devkit-v1 firmware/door-esp32` → biên dịch sạch. Không có thì ghi rõ trong README là chưa biên dịch trên máy CI, kiểm tra bằng Arduino IDE hoặc Wokwi.
- [ ] **Step 4:** Commit `feat:[Firmware] ESP32 cua tu dong: WiFiManager, MQTT, tu khoa theo timer`.

### Task 10: Kiểm thử đầu cuối bằng cửa giả

- [ ] **Step 1:** Hạ tầng: `docker compose -f docker-compose.infra.yml up -d redis kafka mosquitto` (mongo đã chạy); Postgres nháp cổng 55432 từ Task 0.
- [ ] **Step 2:** Chạy access-service trỏ DB nháp, `DOOR_DRIVER=mqtt`:
```bash
cd backend && DB_PORT=55432 DOOR_DRIVER=mqtt ./mvnw -q -pl access-service spring-boot:run
```
Log có `Da ket noi MQTT tcp://localhost:1883`.
- [ ] **Step 3:** Chạy cửa giả `ESP32-FAKE01` → `GET /security/doors` (gọi thẳng `localhost:8083`, header `X-User-Id`) trả 1 cửa `CHO_DUYET`, `trucTuyen: true`.
- [ ] **Step 4:** `POST /security/doors/{id}/open` (mở thử) → cửa giả in MỞ rồi KHÓA; `access_event` có dòng `MANUAL_OPEN`.
- [ ] **Step 5:** `PATCH /security/doors/{id}` `{"ten":"Cửa sảnh A","trangThai":"HOAT_DONG"}`; tạo camera KIOSK `gate=CONG_CHINH, direction=IN, doorId=<id>`.
- [ ] **Step 6:** Luồng tự động không cần ai-service: gọi thẳng `DoorService.moTuDong` qua đường thật bằng cách ghi một lượt ALLOWED — chạy `FaceScanService` với ai-service giả (`python3 -m http.server` không đủ) nên bước này kiểm bằng test tích hợp: `DoorAutoOpenIntegrationTest` (`@SpringBootTest`, `door.driver=simulated`, `@MockitoSpyBean DoorActuator`, publish `LuotDuocVao` ngoài transaction → `verify(actuator).open(...)`).
- [ ] **Step 7:** Tắt cửa giả bằng Ctrl+C → trong 30 giây `GET /security/doors` báo `trucTuyen: false`, bảng `security_alert` có `CUA_MAT_KET_NOI`. Mở tay lúc đó → 409.
- [ ] **Step 8:** Ghi kết quả vào cuối plan (mục Kết quả), commit `docs:[Plan][Access] Ket qua kiem thu cua tu dong lat 1`.

---

## Kết quả (2026-10-19)

**Test:** access-service 215/215 PASS (171 cũ + 44 mới), chạy trên Postgres nháp cổng 55432.

**Đầu cuối** — access-service thật (`DOOR_DRIVER=mqtt`, `REDIS_PORT=56379` theo `.env`) + Mosquitto + cửa giả
`ESP32-E2E001`. Bước 6 không dùng test tích hợp như dự kiến mà chạy **luồng thật**: ai-service giả ở cổng 8000
trả điểm cố định, gọi `POST /security/face/identify` như kiosk.

| Kịch bản | Kết quả |
|---|---|
| Cửa giả kết nối → `GET /security/doors` có cửa `CHO_DUYET`, `trucTuyen: true` | ✅ |
| Mở thử cửa chưa duyệt → cửa giả MỞ 3 s rồi KHÓA; `access_event` có `MANUAL_OPEN` + lý do + người bấm | ✅ |
| Duyệt không tên → 400 | ✅ |
| Camera RTSP: response che `***`, DB giữ mật khẩu | ✅ |
| Quét cư dân 0.91 liên tiếp 8 khung ở `SANH_A/IN` → mở **1 lần** | ✅ |
| Lối đi chưa ghép `SANH_B` → không mở | ✅ |
| Điểm 0.45 → PENDING; bảo vệ `/face/confirm allow` → mở | ✅ |
| `kill -9` cửa giả → ~1 s sau `trucTuyen: false`, `security_alert` `CUA_MAT_KET_NOI` | ✅ |
| Mở tay khi offline → 409, không ghi nhật ký | ✅ |
| Cư dân được vào khi cửa offline → nhật ký vẫn ghi, cảnh báo gộp `so_lan = 2` | ✅ |
| `door.state` xuất hiện trên Redis `ws:broadcast` | ✅ |

**Lệch so với plan:**
- `LuotDuocVao` chỉ còn `(gate, direction)` — `accessEventId` không ai dùng, và mock `saveAndFlush` trả null
  trong test cũ làm `saved.getId()` ném NPE.
- Mosquitto: ACL chép ra `/tmp/acl` quyền 0700 trong `khoi-dong.sh` (mount `:ro` bị cảnh báo "world readable").
- Firmware: `pinMode` trước `digitalWrite` (core 3.x bỏ qua thứ tự ngược); không thử kết nối MQTT khi relay
  đang mở (connect chặn vài giây làm khóa lại trễ); portal tự đóng sau 5 phút. **Chưa biên dịch bằng toolchain
  ESP32** (máy không có `arduino-cli`) — chỉ kiểm cú pháp bằng clang với header giả.
- 3 khung đầu bị 503 là do ai-service **giả** đọc thiếu body chunked; sửa server giả xong thì 200 hết.

**Chưa làm (Lát 2, 3):** ai-service đọc RTSP + consumer `ai.recognition` + `/internal/cameras` + chặn gateway;
giao diện trang Cửa tự động, form camera, thẻ chờ xác nhận, go2rtc.
