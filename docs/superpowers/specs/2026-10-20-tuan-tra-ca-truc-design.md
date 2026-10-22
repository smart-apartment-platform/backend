# Tuần tra, ca trực và bàn giao ca — thiết kế

Ngày: 2026-10-20 · Nhánh: `feat/tuan-tra` (backend + frontend) · Trạng thái: chờ duyệt

## 1. Mục tiêu

Chức năng "4. Tuần tra và kiểm tra khu vực" của vai trò Bảo vệ:

- Tuần tra hành lang, tầng hầm, lối thoát hiểm; kiểm tra cửa ra vào và khu vực công cộng.
- Phát hiện hỏng hóc hoặc nguy cơ mất an toàn.
- Ghi nhận kết quả tuần tra theo ca.

Yêu cầu chốt khi brainstorm:

| # | Yêu cầu |
|---|---|
| Y1 | Admin cấu hình **khu vực** và **điểm kiểm tra** theo khu vực. |
| Y2 | Admin định nghĩa **ca trực** cố định (vd Sáng 06–14, Chiều 14–22, Đêm 22–06). |
| Y3 | Admin **phân công**: mỗi ngày × ca × khu vực có thể có một hoặc nhiều bảo vệ; một ca có nhiều bảo vệ ở các khu vực khác nhau. |
| Y4 | Bảo vệ trong ca thấy danh sách điểm của **khu vực mình**, đánh dấu **OK** hoặc **Có vấn đề**. Có vấn đề thì **bắt buộc ghi chú và chụp ảnh**. |
| Y5 | Hệ thống tự tổng hợp **báo cáo** tuần tra, **xuất Excel (.xlsx)**. ADMIN/MANAGER tải mọi ca; SECURITY tải ca của mình. |
| Y6 | **Bàn giao ca**: người nhận ca nhận được biên bản (kết quả tuần tra, sự cố còn mở, ghi chú) và xác nhận đã nhận. |
| Y7 | Bảo vệ **ngoài ca chỉ xem**: mọi thao tác ghi của bảo vệ bị chặn. |

Ngoài phạm vi: QR tại điểm kiểm tra, GPS, lịch phân công tự động, đổi ca giữa bảo vệ, thông báo đẩy, PDF.

## 2. Kiến trúc

Toàn bộ nằm trong **`access-service`**, package mới `vn.edu.srp.access.patrol`, bảng trong schema `access`.

Lý do: access-service đã là nơi chứa mọi nghiệp vụ bảo vệ, nên Y7 kiểm tra "đang trong ca" ngay tại chỗ, không phải gọi chéo dịch vụ. Một dịch vụ riêng (`patrol-service`) hoặc đặt ca ở identity-service đều bắt mọi API bảo vệ hỏi sang dịch vụ khác — quá nặng cho 2 người / 4 tháng.

Tái sử dụng:

- **Ảnh**: upload qua `FileController` sẵn có của residence-service (`POST /api/v1/residence/files/upload`). Gateway vốn loại SECURITY khỏi `residence/**`, nên sprint 2 mở riêng `POST /residence/files/upload` và `GET /residence/files/**` cho SECURITY (tên file là UUID ngẫu nhiên). Bản ghi tuần tra chỉ lưu đường dẫn trả về, và backend chỉ nhận đúng mẫu `/api/v1/residence/files/<uuid>.<ext>`.
- **Danh sách bảo vệ** để phân công: admin gọi API tài khoản của identity-service (lọc vai trò SECURITY). access-service chỉ lưu `user_id` + tên hiển thị chụp lại lúc phân công.
- **Sự cố còn mở** cho biên bản bàn giao: bảng `security_incident` sẵn có.

### Gateway

`/api/v1/access/**` hiện chỉ cho SECURITY. Thêm luật, đặt TRƯỚC luật đó (giống `/security/today`):

| Đường dẫn | Vai trò |
|---|---|
| `/api/v1/access/security/patrol/admin/**` | ADMIN (cấu hình), MANAGER chỉ `GET` |
| `/api/v1/access/security/patrol/reports/**` | ADMIN, MANAGER, SECURITY (SECURITY bị lọc về phân công của mình ở service) |
| `/api/v1/access/security/patrol/**` còn lại | SECURITY (rơi vào luật `/api/v1/access/**` sẵn có) |

## 3. Dữ liệu

Migration mới trong `backend/access-service/src/main/resources/db/migration`, **bắt đầu từ V12** — nối sau `feat/cong-ra-vao` (V10 `cong_ra_vao`, V11 `mot_camera_moi_cong`). Sprint 1 = V12, các sprint sau lấy số kế tiếp. `feat/tuan-tra` phải merge SAU `feat/cong-ra-vao`; nếu `main` có thêm migration khác trước lúc mở PR thì đánh lại số.

```
khu_vuc          id, ten (unique), mo_ta, dang_dung, tao_luc
diem_kiem_tra    id, khu_vuc_id → khu_vuc, ten, huong_dan, thu_tu, dang_dung
                 unique (khu_vuc_id, ten)
ca_truc          id, ten (unique), gio_bat_dau TIME, gio_ket_thuc TIME, dang_dung
                 -- gio_ket_thuc < gio_bat_dau = ca qua đêm (22:00–06:00)
phan_cong        id, ngay DATE, ca_truc_id, khu_vuc_id, bao_ve_id UUID, bao_ve_ten, tao_luc
                 unique (ngay, ca_truc_id, khu_vuc_id, bao_ve_id)
ket_qua_kiem_tra id, phan_cong_id, diem_kiem_tra_id, trang_thai ('OK'|'VAN_DE'),
                 ghi_chu, anh_url, kiem_tra_luc
                 unique (phan_cong_id, diem_kiem_tra_id)          -- ghi lại = cập nhật
                 CHECK (trang_thai = 'OK' OR (ghi_chu <> '' AND anh_url IS NOT NULL))
ban_giao         id, phan_cong_giao_id, phan_cong_nhan_id NULL, ghi_chu,
                 giao_luc, nhan_luc NULL                          -- sprint 3
```

`ngay` của phân công là ngày **bắt đầu** ca. Ca đêm 22:00 ngày 20 → 06:00 ngày 21 thuộc phân công `ngay = 20`.

Điểm kiểm tra/khu vực/ca không xóa cứng khi đã có dữ liệu — chỉ `dang_dung = false`, để báo cáo cũ vẫn đúng.

## 4. Quy tắc nghiệp vụ

**Q1 — Đang trong ca.** Bảo vệ `u` đang trong ca của phân công `p` khi `now` (giờ Việt Nam) nằm trong `[bắt đầu − dư, kết thúc + dư]`, với bắt đầu/kết thúc dựng từ `p.ngay` + giờ ca (ca qua đêm cộng 1 ngày cho kết thúc). `dư` = `patrol.grace-minutes`, mặc định **15**, để bàn giao. Logic đặt trong một lớp thuần `CaTrucClock` (nhận `Clock`) để test không phụ thuộc giờ máy.

**Q2 — Đánh dấu điểm.** Chỉ khi: người gọi là `p.bao_ve_id`, đang trong ca (Q1), điểm thuộc `p.khu_vuc_id` và đang dùng. `VAN_DE` thiếu ghi chú hoặc ảnh → `400`. Ghi lại cùng điểm trong cùng phân công = cập nhật (giữ một dòng).

**Q3 — Báo cáo.** Một dòng mỗi (phân công × điểm kiểm tra đang dùng của khu vực đó): điểm chưa kiểm tra vẫn xuất hiện với trạng thái `CHUA_KIEM_TRA` — "sót điểm nào" là thông tin chính của báo cáo.

**Q4 — Bàn giao (sprint 3).** Người giao (trong ca) tạo biên bản cho phân công của mình; hệ thống chụp lại: tiến độ tuần tra, các điểm `VAN_DE`, sự cố `OPEN`/`INVESTIGATING`. Người nhận = bảo vệ có phân công **ca kế tiếp cùng khu vực**; họ thấy biên bản chưa nhận khi vào ca và bấm "Đã nhận". Không có ai ca sau → biên bản chờ, ADMIN/MANAGER xem được.

**Q5 — Ngoài ca chỉ xem (sprint 4).** Mọi request **ghi** (không phải GET/HEAD/OPTIONS) của người CHỈ có vai trò SECURITY tới `/api/v1/access/**`, `/api/v1/residence/visitors/**`, `/api/v1/residence/parcels/**`, `/api/v1/residence/files/upload` trả `403` `"ban khong trong ca truc, chi xem duoc"` khi người gọi không có phân công đang trong ca (Q1, bất kỳ khu vực). Chặn ở **gateway** (một bộ lọc cho cả access-service lẫn residence-service — khách/giao hàng nằm ở residence), hỏi access-service qua `GET /internal/patrol/trong-ca/{userId}` (cache 30 giây). **Khẩn cấp (`/residence/emergencies/**`) được miễn** — tiếp nhận/đóng ca khẩn cấp là việc cứu người. Không hỏi được access-service → `503` (an toàn hơn cho qua). API đọc giữ nguyên. ADMIN/MANAGER không bị ảnh hưởng. Bật/tắt bằng `patrol.enforce-shift` của access-service (`PATROL_ENFORCE_SHIFT`, mặc định `true`, đặt `false` khi dev/demo). Cờ chỉ điều khiển khóa chung này; các kiểm tra gắn với một ca cụ thể (đánh dấu điểm, bàn giao, nhận bàn giao — Q2, Q4) luôn áp dụng. Trạng thái có thể trễ tới 30 giây (cache ở gateway): ví dụ bảo vệ vừa vào khung ân hạn 15 phút vẫn có thể nhận 403 tới 30 giây, và thao tác ghi vẫn có thể lọt qua tới 30 giây sau khi hết ca. Người có cả SECURITY và RESIDENT (bảo vệ ở ngay trong tòa nhà) cũng bị khóa khi ngoài ca (chỉ ADMIN/MANAGER được miễn) — chấp nhận.

## 5. API (access-service, prefix `/security/patrol`)

```
# Admin — sprint 1
GET|POST        /admin/zones                     khu vực
PUT|DELETE      /admin/zones/{id}
GET|POST        /admin/zones/{id}/checkpoints    điểm kiểm tra
PUT|DELETE      /admin/checkpoints/{id}
GET|POST        /admin/shifts                    ca trực
PUT|DELETE      /admin/shifts/{id}
GET             /admin/assignments?from&to       lịch phân công
POST            /admin/assignments               { ngay, caTrucId, khuVucId, baoVeId, baoVeTen }
DELETE          /admin/assignments/{id}

# Bảo vệ — sprint 2
GET             /me/current                      phân công đang trong ca (hoặc gần nhất) + checklist + tiến độ
GET             /me/assignments?from&to          lịch trực của tôi
PUT             /me/assignments/{id}/checkpoints/{cpId}   { trangThai, ghiChu, anhUrl }

# Báo cáo — sprint 2
GET             /reports?from&to&caTrucId&khuVucId        JSON
GET             /reports/export.xlsx?...                  Excel

# Bàn giao — sprint 3
POST            /me/assignments/{id}/handover    { ghiChu }
GET             /me/handovers/pending
POST            /handovers/{id}/receive
```

Lỗi theo `ProblemDetail` như các API access hiện có.

## 6. Giao diện (frontend)

- **Admin** — trang mới `/patrol-admin` (ADMIN; MANAGER xem), 3 tab:
  - *Khu vực & điểm kiểm tra*: danh sách khu vực, mở ra là danh sách điểm (thêm/sửa/kéo thứ tự/tắt).
  - *Ca trực*: bảng ca, giờ bắt đầu/kết thúc.
  - *Phân công*: lưới tuần — hàng = khu vực, cột = ngày, mỗi ô liệt kê ca và bảo vệ; bấm ô để thêm/bớt bảo vệ.
- **Bảo vệ** — tab mới `/security/tuan-tra` trong nhóm Kiểm soát ra vào:
  - Đầu trang: ca, khu vực, giờ, thanh tiến độ "8/12 điểm".
  - Mỗi điểm: tên, hướng dẫn, nút **OK** / **Có vấn đề** (mở ô ghi chú + chụp/chọn ảnh, bắt buộc).
  - Ngoài ca: hiện lịch trực sắp tới, checklist chỉ đọc.
- **Báo cáo** — trang `/patrol-reports` (ADMIN/MANAGER) và mục "Báo cáo của tôi" trong tab bảo vệ: lọc ngày/ca/khu vực, bảng tóm tắt, nút **Xuất Excel**.
- Sprint 3: banner "Có biên bản bàn giao chưa nhận" trên tab tuần tra; nút "Bàn giao ca" cuối ca.
- Sprint 4: khi ngoài ca, các nút ghi trong mọi tab bảo vệ bị vô hiệu kèm chú thích "Ngoài ca trực — chỉ xem".

## 7. Xuất Excel

Apache POI (`poi-ooxml`) trong access-service, `SXSSFWorkbook` để file lớn không ăn hết RAM. Một sheet `Tuan tra`, cột:

`Ngày | Ca | Khu vực | Bảo vệ | Điểm kiểm tra | Trạng thái | Ghi chú | Ảnh (hyperlink) | Giờ kiểm tra`

Sheet thứ hai `Tong hop`: mỗi phân công một dòng — số điểm, đã kiểm tra, OK, có vấn đề, chưa kiểm tra. Tên file `bao-cao-tuan-tra_<from>_<to>.xlsx`.

## 8. Kiểm thử

| Mức | Nội dung |
|---|---|
| Unit | `CaTrucClock`: ca ngày, ca qua đêm, mép trước/sau khoảng dư, phân công ngày hôm trước. |
| Unit | Q2: sai người, ngoài ca, điểm khác khu vực, điểm đã tắt, `VAN_DE` thiếu ảnh. |
| Persistence (Testcontainers) | unique (phân công, điểm), CHECK `VAN_DE` phải có ghi chú + ảnh, ghi lại = cập nhật. |
| Controller | phân quyền ADMIN/MANAGER/SECURITY trên từng nhóm API; SECURITY chỉ thấy báo cáo của mình. |
| Excel | sinh file, đọc lại bằng POI: đúng số dòng, điểm chưa kiểm tra có mặt, hyperlink ảnh. |
| Gateway | luật mới đặt đúng thứ tự (MANAGER `GET` được admin, không `POST` được). |
| Sprint 4 | mỗi API ghi bảo vệ: trong ca → chạy, ngoài ca → 403, ADMIN → chạy; `enforce-shift=false` → không chặn. |
| E2E | `ui.mjs`: admin tạo khu vực + ca + phân công; `test.security` đánh dấu điểm; tải Excel. |

## 9. Lộ trình sprint

Mỗi sprint: kế hoạch riêng (`docs/superpowers/plans/`), PR backend + PR frontend, demo được.

### Sprint 1 — Ca trực & phân công (nền móng)

- Migration: `khu_vuc`, `diem_kiem_tra`, `ca_truc`, `phan_cong`.
- CRUD admin cho khu vực, điểm, ca, phân công; `CaTrucClock` + test.
- Luật gateway mới.
- FE: trang `/patrol-admin` 3 tab, chọn bảo vệ từ danh sách tài khoản SECURITY.
- **Demo:** admin dựng lịch trực một tuần cho 2 khu vực × 3 ca.

### Sprint 2 — Tuần tra & báo cáo

- Migration: `ket_qua_kiem_tra`.
- API bảo vệ `/me/*` theo Q1–Q2; báo cáo JSON + xuất Excel theo Q3.
- FE: tab `/security/tuan-tra` (checklist, chụp ảnh qua `FileController`), trang `/patrol-reports`.
- **Demo:** `test.security` đi tuần, báo một điểm có vấn đề kèm ảnh; quản lý tải Excel thấy điểm sót.

### Sprint 3 — Bàn giao ca

- Migration: `ban_giao`.
- API bàn giao theo Q4; biên bản chụp tiến độ, điểm có vấn đề, sự cố đang mở.
- FE: nút "Bàn giao ca", banner biên bản chờ nhận, xem + xác nhận.
- **Demo:** bảo vệ ca sáng bàn giao, bảo vệ ca chiều vào ca thấy biên bản và xác nhận.

### Sprint 4 — Ngoài ca chỉ xem

- access-service: `TrongCaService` + cờ `patrol.enforce-shift`, endpoint nội bộ `GET /internal/patrol/trong-ca/{userId}` và `GET /security/patrol/me/trong-ca` cho giao diện.
- Gateway: `ShiftGuardFilter` (GlobalFilter) chặn request ghi của SECURITY ngoài ca theo Q5; miễn khẩn cấp; lỗi → 503.
- FE: hook `useTrongCa()`; banner "Ngoài ca trực — chỉ xem" và vô hiệu nút ghi trên các tab bảo vệ, `/quet-mat`, `/cameras` (không đụng thanh khẩn cấp).
- **Rủi ro cao nhất** (chạm mọi tính năng bảo vệ đang chạy): chạy toàn bộ test access-service + `dev.sh smoke` + kiểm tay từng tab trước khi merge. Tài khoản demo `test.security` cần có phân công phủ giờ demo, hoặc tắt cờ.

## 10. Rủi ro & quyết định mở

- **Thứ tự merge**: tuần tra dùng V12+, nên `feat/cong-ra-vao` (V10–V11) phải vào `main` trước — xem mục 3.
- **Giờ hệ thống**: mọi so sánh ca dùng múi `Asia/Ho_Chi_Minh`, không dùng UTC.
- **Ảnh lưu đĩa local** của residence-service: mất khi xóa thư mục `uploads`. Chấp nhận cho khóa luận.
- **Sprint 4 khóa demo**: nếu quên phân công cho tài khoản demo thì mọi nút bảo vệ bị khóa — kịch bản demo phải tạo phân công trước, hoặc đặt `patrol.enforce-shift=false`.
