# Cổng ra vào — tách khỏi Camera an ninh, cấu hình cổng + cửa + camera quét mặt ở một chỗ

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:subagent-driven-development. Hai nhánh việc (BE, FE) chạy song song, nối nhau qua **Contract**.

**Vì sao:** người dùng (2026-10-19): "camera an ninh và cam quét mặt là khác nhau; chỗ thêm cổng là chỗ nhập cả camera và cổng". Lát 1–3 đã dồn camera quét mặt vào bảng `security_camera` (thêm `type/rtsp_url/gate/direction/door_id`) và ghép cửa qua trang Camera An Ninh — sai mô hình.

**Mô hình mới:**
```
Cổng (gate) ── 0..1 Bộ cửa (door_device, ESP32)
            └─ 0..n Camera quét mặt (gate_camera): KIOSK (webcam trình duyệt) | RTSP (Tapo)
Camera an ninh (security_camera) — chỉ giám sát, KHÔNG liên quan cổng/cửa nữa.
```
- Một cổng có **mã** (`ma`, vd `CONG_CHINH`) sinh từ tên lúc tạo, **không đổi** sau đó — đây là giá trị ghi vào `access_event.gate`.
- Mở cửa tự động: lượt ALLOWED ở cổng `ma` (bất kể chiều) → mở **cửa của cổng đó**. Chiều chỉ còn để ghi nhật ký (camera vào/ra).
- Cửa ESP32 vẫn tự khai báo (CHO_DUYET). Gán cửa vào cổng = duyệt cửa (HOAT_DONG) và tên cửa = tên cổng.

## Global Constraints
- Không commit/push — người điều phối commit. BE chỉ sửa `backend/`; FE chỉ sửa `frontend/`.
- Comment tiếng Việt không dấu (Java), chuỗi giao diện tiếng Việt có dấu. TDD. Test DB Postgres: `TEST_DB_URL` mặc định `jdbc:postgresql://localhost:55432/srp` — container `srp-postgres` (DB dev) đang chiếm cổng 55432; **không chạy test ghi vào DB dev**: dựng Postgres nháp riêng ở cổng 55433 (`docker run -d --name srp-pg-test2 -p 55433:5432 -e POSTGRES_DB=srp -e POSTGRES_USER=srp_admin -e POSTGRES_PASSWORD=srp_admin_dev -v "$PWD/infra/postgres/init.sql:/docker-entrypoint-initdb.d/init.sql:ro" pgvector/pgvector:pg17`) và chạy test với `TEST_DB_URL=jdbc:postgresql://localhost:55433/srp`.
- Contract ai-service (`GET /internal/cameras`, `PATCH /internal/cameras/{id}/ket-noi`, Kafka `ai.recognition` với `cameraId`) **giữ nguyên hình dạng** — chỉ đổi nguồn: id là `gate_camera.id`, `gate` là `gate.ma`.

## Contract

### Dữ liệu — `V10__cong_ra_vao.sql` (access)
```sql
gate(id uuid pk, ten varchar(120) not null, ma varchar(50) not null, door_id uuid null references door_device(id),
     tao_luc timestamptz not null, cap_nhat_luc timestamptz not null)
  unique lower(ten); unique ma; unique door_id where door_id is not null
gate_camera(id uuid pk, gate_id uuid not null references gate(id) on delete cascade, ten varchar(120) not null,
            loai varchar(10) not null check in ('KIOSK','RTSP'), rtsp_url varchar(300),
            direction varchar(3) not null check in ('IN','OUT'), truc_tuyen boolean not null default false,
            khung_cuoi_luc timestamptz, tao_luc timestamptz not null,
            check (loai <> 'RTSP' or rtsp_url is not null))
```
Chuyển dữ liệu: mỗi `security_camera` có `door_id` hoặc `type='RTSP'` → một `gate_camera` (GIỮ NGUYÊN id) trong cổng `ma = security_camera.gate` (tạo cổng nếu chưa có; cổng lấy `door_id` đầu tiên tìm thấy — `DISTINCT ON`, tên = tên cửa hoặc `ma`), rồi xóa dòng đó khỏi `security_camera`. Sau đó DROP các cột V9 khỏi `security_camera` (`type, rtsp_url, gate, direction, door_id, truc_tuyen, khung_cuoi_luc` + constraint + index `idx_security_camera_loi_di`).

### REST (`/security/gates`, qua gateway `/api/v1/access/security/gates`, SECURITY)
```
GateResponse       {id, ten, ma, door: DoorResponse|null, cameras: GateCameraResponse[]}
GateCameraResponse {id, ten, loai: 'KIOSK'|'RTSP', rtspUrl /*đã che ***, null với KIOSK*/, direction: 'IN'|'OUT', trucTuyen, khungCuoiLuc}
GateRequest        {ten (bắt buộc ≤120), doorId: uuid|null, cameras: [{id?: uuid, ten, loai, rtspUrl?, direction}]}
```
- `GET` → `GateResponse[]` (sắp theo tên). `POST` → 201. `PUT /{id}` → thay toàn bộ: camera có `id` khớp thì cập nhật (rtspUrl có `***` = giữ mật khẩu cũ của chính camera đó), không có `id` thì tạo, camera cũ không còn trong danh sách thì xóa. `DELETE /{id}` → 204 (camera xóa theo; cửa giữ nguyên trạng thái nhưng hết gắn cổng).
- Lỗi: tên trùng 409 "tên cổng đã tồn tại"; `doorId` không tồn tại 400; cửa `VO_HIEU` 400; cửa đã thuộc cổng khác 409 "cửa đã gắn với cổng khác"; RTSP thiếu/sai `rtsp://` 400; tên camera trống 400.
- Khi lưu cổng có `doorId`: cửa → `HOAT_DONG`, `ten` cửa = tên cổng; phát `DoorChanged`.
- `ma`: bỏ dấu tiếng Việt, chữ hoa, ký tự khác `[A-Z0-9]` thành `_`, gộp `_` liền nhau, cắt 50; trùng thì thêm `_2`, `_3`…
- Doors API giữ nguyên (`GET /security/doors`, `PATCH`, `POST /{id}/open`). `DoorResponse.cameras` = tên các `gate_camera` của cổng gắn cửa đó.

### Hành vi
- `DoorService.moTuDong(gate, direction)`: cửa = `gate(ma = gate).door`; chiều bỏ qua. `moTay`: `access_event.gate` = `ma` của cổng gắn cửa (null nếu chưa gắn).
- `RecognitionListener`: tra `gate_camera` theo `cameraId` → `xuLy(mats, gate.ma, cam.direction, cam.id)`; `face.pending.cameraName` = `gate_camera.ten`. `GET /security/face/pending` cũng tra tên ở `gate_camera`.
- `/internal/cameras?type=RTSP` → `gate_camera` loại RTSP: `{id, rtspUrl đầy đủ, gate: ma, direction}`; `PATCH /internal/cameras/{id}/ket-noi` cập nhật `gate_camera`.
- Camera an ninh: `CameraRequest/CameraResponse` bỏ các trường V9 (giữ constructor 6 tham số), `AccessSecurityService` bỏ phần ghép cửa/RTSP; `RtspUrls` chuyển sang dùng cho `gate_camera`.

---

## Nhánh BE (chỉ `backend/`)
1. Postgres nháp 55433. Mốc: `./mvnw -q -pl access-service,api-gateway -am test` với `TEST_DB_URL=...55433...`.
2. V10 + test persistence (ràng buộc, chuyển dữ liệu: dựng dữ liệu V9 trong test bằng JDBC trước khi Flyway chạy V10 là khó — thay vào đó viết test kiểm tra ràng buộc của bảng mới và các cột V9 đã biến mất khỏi `security_camera`).
3. Entity `Gate`, `GateCamera` + repo; `GateService` + `GateController` + `MaCong` (sinh mã) — test đủ các lỗi trong Contract, thay toàn bộ camera khi PUT, giữ mật khẩu, duyệt cửa khi gán.
4. Sửa `DoorService`, `RecognitionListener`, `InternalCameraController`, `FaceScanController`/pending, `AccessSecurityService`, DTO; chuyển/viết lại test cũ tương ứng (V9 camera-ghép-cửa trong `AccessSecurityServiceTest`, `DoorServiceTest`, `RecognitionListenerTest`, `InternalCameraControllerTest`, `DoorPersistenceTest`…).
5. Toàn bộ test PASS. Báo cáo file, chữ ký public, số test, chỗ lệch.

## Nhánh FE (chỉ `frontend/`, đang ở nhánh `feat/fe-nut-mo-cua`)
1. `src/api/gates.ts` theo Contract. `src/api/cameras.ts` + `CameraManagementPage` **bỏ hết** trường loại/RTSP/cổng/chiều/cửa ghép — trang Camera An Ninh chỉ còn camera giám sát như trước Lát 3.
2. Tab `/security/cua` đổi tên menu thành **"Cổng ra vào"**:
   - **Chờ xác nhận** (giữ nguyên).
   - **Các cổng**: nút **Thêm cổng** (góc phải). Mỗi cổng một thẻ: tên + mã, bộ cửa (trực tuyến, khóa/mở, cánh cửa) hoặc "Chưa có bộ cửa", danh sách camera quét mặt (tên, Webcam/Camera IP, Vào/Ra, chấm trực tuyến cho RTSP), ảnh trực tiếp camera RTSP đầu tiên, nút **Mở cửa** (bấm là mở, như hiện tại) nếu có cửa, nút **Sửa**, **Xóa** (hộp xác nhận trong trang).
   - **Thiết bị cửa chưa gắn cổng**: ESP32 tự báo về (CHO_DUYET và HOAT_DONG chưa thuộc cổng nào) — mã thiết bị, trực tuyến, nút **Mở thử**, nút **Tạo cổng với cửa này** (mở form với cửa chọn sẵn). Giữ phần hướng dẫn kết nối ESP32 (bấm "Cách kết nối bộ cửa").
   - **Form Thêm/Sửa cổng** (hộp thoại trong trang): Tên cổng; Bộ cửa (chọn từ thiết bị chưa gắn cổng + cửa hiện tại của cổng + "Chưa có"); **Camera quét mặt** — danh sách dòng, nút "+ Thêm camera": mỗi dòng Tên, Loại (Webcam tại kiosk / Camera IP), Chiều (Vào/Ra), với Camera IP: IP, tài khoản, mật khẩu (sửa: để trống = giữ cũ → gửi URL có `***`), luồng `stream2`/`stream1`, hoặc "Nhập URL đầy đủ"; nút xóa dòng. Lỗi backend hiện trong hộp thoại.
3. Trang **Quét mặt tại cổng**: ô **Cổng** = danh sách cổng (`gatesApi.list`) + "Cổng khác (nhập tay)"; ô **Camera** = camera **KIOSK** của cổng đó (dùng `ma` làm gate, `direction` của camera); cổng không có camera kiosk → báo "Cổng này chưa có webcam — thêm ở Cổng ra vào"; khung **Mở cửa** chỉ hiện cửa của cổng đang chọn (`BangMoCua doorId`).
4. `npm run build` + `npm run lint` sạch; chụp màn hình nếu chạy được (backend có thể chưa có API mới — xử lý lỗi êm).

## Kết quả (2026-10-19)

- **Test:** access-service 278/278, api-gateway 37/37; frontend build + lint sạch.
- **Migration V10** kiểm trên bản sao DB nháp có dữ liệu V9 (giữ id camera, gắn đúng cửa, tên trùng thêm hậu tố, `security_camera` về 9 cột V3), rồi chạy thật trên DB dev: "Kiosk cổng chính" thành webcam của cổng `CONG_CHINH` (cửa `ESP32-DEMO01`).
- **Chạy thử trên app local** (tài khoản `demo.baove`): tạo cổng có webcam + camera IP → `ma = CONG_PHU`, URL camera IP che `***`, `/internal/cameras` trả URL đầy đủ cho ai-service; tên trùng → 409 "tên cổng đã tồn tại"; Mở cửa cổng chính → cửa giả MỞ rồi KHÓA; chụp tab Cổng ra vào, form Thêm cổng, trang Quét mặt (chọn Cổng → Webcam, nút mở đúng cửa).
- **Lệch:** controller tên `GateConfigController` (tên `GateController` đã dùng cho quét QR khách); thêm lỗi 400 khi camera IP gửi `***` mà không có mật khẩu cũ; `/internal/cameras` không còn lọc MAINTENANCE (gate_camera không có trạng thái).
