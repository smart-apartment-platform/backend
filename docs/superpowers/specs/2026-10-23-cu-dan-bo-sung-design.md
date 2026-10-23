# Bổ sung chức năng cư dân — thiết kế

Ngày: 2026-10-23 · Nhánh: `feat/cu-dan` (backend + frontend) · Tạo từ `main` (sau PR #20/#21).

## 0. Phạm vi

| Sprint | Nội dung | Service | Migration |
|---|---|---|---|
| S1 | Sổ hộ là nguồn chính + chủ hộ đăng ký khuôn mặt cho thành viên | residence, FE | residence **V29** |
| S2 | Phản ánh: loại chi tiết, đính kèm ảnh/video, dòng thời gian, đánh giá | residence, gateway, FE | residence **V30** |
| S3 | Hóa đơn: chỉ số điện nước × đơn giá, biên nhận PDF, tự nhắc sắp hạn/quá hạn | billing, residence, FE | billing **V8**, residence **V31** |
| S4 | Khách ở qua đêm | residence, access, FE | residence **V32**, access **V15** |
| S5 | Lịch bảo trì / cắt điện / cắt nước | residence, FE | residence **V33** |
| S6 | Chủ hộ mời thành viên tạo tài khoản (liên kết hồ sơ có sẵn) | residence, identity, FE | residence **V34** |

Số migration đã chia trước; **không đổi số**. Ngoài phạm vi: 2FA, thẻ ra vào, gộp 2 trang tổng quan, nhắn tin với ban quản lý, cổng thanh toán khác MoMo.

### Ràng buộc chung

- Không ghi "Co-Authored-By" hay "Generated with Claude Code" trong commit.
- Commit message theo kiểu repo: `feat:[BE][Residence] ...` / `feat:[FE][CuDan] ...`, tiếng Việt không dấu được.
- Test persistence (`@DataJpaTest`, Flyway, `ddl-auto=validate`) chạy trên **DB nháp của track**, KHÔNG chạy trên `srp`:
  luôn chạy `mvn test` với `TEST_DB_URL=jdbc:postgresql://localhost:55432/srp_cudan_<track>` **và** `DB_NAME=srp_cudan_<track> DB_PORT=55432` (test persistence đọc `TEST_DB_URL`, mặc định trỏ `srp` — tuyệt đối không để rơi về mặc định). Postgres dev ở `localhost:55432`, admin `srp_admin/srp_admin_dev`; 4 DB nháp đã tạo sẵn đủ schema.
- Danh tính người gọi luôn lấy từ header `X-User-Id` (gateway ghi từ JWT); **không bao giờ** nhận `residentId`/`userId` của chính mình từ body.
- Lỗi trả `ApiException(HttpStatus, "thong diep")` như code hiện có; thông điệp tiếng Việt không dấu như các service đang làm.
- Frontend: không có test runner; kiểm bằng `npx tsc -b` (hoặc `npm run build`) và `npx oxlint` — 0 lỗi mới.
- Giữ phong cách file đang sửa (tên tiếng Việt không dấu cho biến/hàm mới ở FE như `CuaTab`, component một dòng trong `ResidentPortalPage.tsx` thì vẫn có thể tách component mới ra file riêng trong `src/pages/resident/`).

## S1 — Sổ hộ là nguồn chính, khuôn mặt cho người nhà

**Vấn đề.** `household_member.resident_id` nullable; trẻ em/ông bà chỉ là dòng tên → không có khuôn mặt. Đăng ký mặt chỉ qua `/residents/me/faces`. Chủ hộ không có quyền gì.

**Quyết định.**
1. V29:
   - `resident.id_card` bỏ NOT NULL; thay unique bằng partial unique index `WHERE id_card IS NOT NULL` (giữ tên index/constraint cũ được thì giữ; tra tên trong V2).
   - `resident.face_enrolled_by UUID NULL` — userId người đăng ký mặt gần nhất (nhật ký tối thiểu); `face_consent_at TIMESTAMPTZ NULL`.
2. "Chủ hộ" = cư dân đang đăng nhập có `household_member.is_head = true` trong household **APPROVED** mới nhất của căn hộ mình (cùng cách `ResidentPortalService.apartment()` chọn household).
3. API mới (prefix `/resident/household`, gateway đã cho RESIDENT qua `/residence/resident/**`):
   - `GET /resident/household` → `{ apartmentCode, laChuHo, members: [{ memberId, residentId, fullName, relation, dob, isHead, laToi, coTaiKhoan, soAnhKhuonMat }] }`. Mọi thành viên trong căn đều xem được.
   - `POST /resident/household/members` (chỉ chủ hộ) body `{ fullName, relation, dob, gender, idCard?, phone? }` → tạo `Resident` (block + apartmentCode của chủ hộ, status ACTIVE, joinDate hôm nay, userId NULL) **và** `HouseholdMember` trỏ tới nó. `idCard` nếu có phải 9/12 số và chưa tồn tại (409). `relation` theo CHECK V17 (không cho `is_head`).
   - `DELETE /resident/household/members/{memberId}` (chỉ chủ hộ): không xóa được chính mình/chủ hộ; **không xóa được thành viên có tài khoản** (409 "thanh vien co tai khoan, lien he ban quan ly"). Xóa: gọi ai-service xóa embedding (idempotent), đặt resident `status=MOVED_OUT`, `face_enrolled_count=0`, xóa dòng household_member. Thứ tự: xóa embedding trước, lỗi ai-service → 503 và không đổi DB.
   - `GET|POST|DELETE /resident/household/members/{memberId}/faces`, `POST .../faces/check`: cùng hành vi với `/residents/me/faces*` nhưng cho resident của thành viên. Quyền: chủ hộ, hoặc chính thành viên (resident.userId = X-User-Id). `POST .../faces` bắt buộc part/param `dongY=true` (400 nếu thiếu) → ghi `face_consent_at`, `face_enrolled_by`.
   - Thành viên đích phải thuộc đúng household đó (404 nếu không — không tiết lộ).
4. `FaceEnrollService` tách lõi `dangKy(Resident, images, actorUserId)` dùng chung cho `/me` và cho thành viên; `/me` giữ nguyên hành vi.
5. Manager (`HouseholdController.update` thay toàn bộ members): nếu một member bị loại khỏi danh sách mà resident của họ không có tài khoản → xóa embedding + MOVED_OUT như trên. Có tài khoản → chỉ bỏ liên kết (giữ hành vi cũ).
6. FE: trang Căn hộ của cư dân (`ResidentPortalPage.tsx` phần Apartment) dùng `GET /resident/household`: badge "Chủ hộ", "Có tài khoản", số ảnh khuôn mặt thật (bỏ icon xanh giả). Chủ hộ thấy: nút **Thêm thành viên** (form), **Đăng ký khuôn mặt** / **Xóa khuôn mặt** từng người, **Xóa thành viên** (ẩn với người có tài khoản). `DangKyKhuonMat` nhận prop tùy chọn `memberId?: string` (không có → `/me` như cũ) và hiện ô "Tôi xác nhận đã được thành viên đồng ý" bắt buộc khi có `memberId`.

**Kiểm thử BE bắt buộc:** chủ hộ thêm thành viên không CCCD → có resident + member; người không phải chủ hộ thêm → 403; chủ hộ đăng ký mặt cho thành viên căn khác → 404; thiếu `dongY` → 400; xóa thành viên có tài khoản → 409; xóa thành viên → embedding bị xóa (mock ai client) và MOVED_OUT; hai resident `id_card` NULL cùng tồn tại (persistence); `/me/faces` không đổi hành vi (test cũ vẫn xanh).

## S2 — Phản ánh và sửa chữa

1. V30 trên `resident_service_request`:
   - `category`: giữ cột; giá trị mới là mã `DIEN, NUOC, THIET_BI, THANG_MAY, TIENG_ON, VE_SINH, AN_NINH, KHAC`. Dữ liệu cũ giữ nguyên (FE hiển thị nhãn theo mã, mã lạ hiển thị nguyên văn). Validate mã mới ở service khi tạo.
   - `rating SMALLINT NULL CHECK (rating BETWEEN 1 AND 5)`, `rating_comment VARCHAR(1000)`, `rated_at TIMESTAMPTZ`.
   - Bảng `resident_service_request_attachment(id UUID PK, request_id FK ON DELETE CASCADE, url VARCHAR(300) NOT NULL, kind VARCHAR(10) CHECK IN ('IMAGE','VIDEO'), sort_order SMALLINT)`; tối đa 5 / yêu cầu.
   - Bảng `resident_service_request_history(id UUID PK, request_id FK, status VARCHAR(20), note VARCHAR(1000), actor_user_id UUID, actor_role VARCHAR(20), created_at TIMESTAMPTZ)`. Backfill: mỗi yêu cầu cũ một dòng trạng thái hiện tại.
2. Tạo yêu cầu: body thêm `attachments: [{url, kind}]`. URL phải khớp `^/api/v1/residence/files/[A-Za-z0-9-]+\.(jpg|jpeg|png|webp|mp4|webm|mov)$` (400). Ghi history `NEW` (actor = cư dân).
3. Upload: `FileController` nhận thêm `video/mp4`, `video/webm`, `video/quicktime`; giới hạn ảnh 10MB, video 50MB (nâng `spring.servlet.multipart.max-file-size/max-request-size` lên 50MB, kiểm ảnh ≤10MB trong controller). Gateway: thêm RESIDENT vào `POST /api/v1/residence/files/upload`.
4. Manager PATCH `/resident/admin/requests/{id}`: nhận `X-User-Id`, body thêm `note?`; ghi history (actor_role MANAGER/ADMIN theo `X-Roles`). Chuyển trạng thái giữ luật cũ. Hủy bởi cư dân cũng ghi history.
5. `POST /resident/requests/{id}/rating` `{rating, comment?}`: chỉ chủ yêu cầu, chỉ khi `DONE`, chỉ một lần (409 nếu đã đánh giá).
6. Response yêu cầu (cư dân + manager) thêm `attachments`, `history` (tăng dần theo thời gian), `rating`, `ratingComment`, `ratedAt`.
7. FE cư dân: chọn loại mới, đính kèm tối đa 5 ảnh/video (upload trước, hiện thumbnail/tên file, xóa được), xem chi tiết với dòng thời gian, đánh giá sao khi DONE. `filesApi.upload` mở cho video. Ảnh/video hiển thị qua đường có token (theo `AuthenticatedImage`; video dùng blob URL tương tự).
8. FE manager (`ManagerOperationsPage.tsx`): xem đính kèm, nhập ghi chú khi đổi trạng thái, thấy dòng thời gian và đánh giá.

**Kiểm thử BE:** URL đính kèm sai dạng → 400; >5 đính kèm → 400; đánh giá khi chưa DONE → 409; đánh giá lần 2 → 409; người khác đánh giá → 404; PATCH ghi history có actor; upload video mp4 nhận, `application/pdf` từ chối.

## S3 — Hóa đơn

1. billing V8 trên `invoice_item`: `unit VARCHAR(20) NULL`, `chi_so_cu NUMERIC(12,2) NULL`, `chi_so_moi NUMERIC(12,2) NULL`, `so_luong NUMERIC(12,2) NULL`, `don_gia BIGINT NULL` (VND, snapshot). `invoice.due_soon_notified_at TIMESTAMPTZ NULL`.
2. `ItemRequest` (tạo/sửa hóa đơn thủ công) thêm `chiSoCu?, chiSoMoi?, donGia?`. Với `feeTypeCode` ELECTRIC/WATER và có chỉ số: bắt buộc `chiSoMoi ≥ chiSoCu`; `soLuong = moi - cu`; `donGia` mặc định = `fee_type.unit_price` (nếu 0 và không gửi → 400); `amount = round(soLuong × donGia)` do **server** tính (bỏ qua amount client gửi). Không có chỉ số → hành vi cũ.
3. `InvoiceItemResponse` thêm `unit, chiSoCu, chiSoMoi, soLuong, donGia`.
4. PDF: `GET /invoices/toi/{id}/pdf` (cư dân, cùng kiểm căn như `myInvoiceDetail`, 404 nếu căn khác) và `GET /invoices/{id}/pdf` (ADMIN/MANAGER). Dùng **OpenPDF** (`com.github.librepdf:openpdf`, bản 2.x ổn định) + font **DejaVu Sans** nhúng trong `src/main/resources/fonts/` (hỗ trợ tiếng Việt; giấy phép tự do). Nội dung: tên tòa nhà, mã căn, kỳ, hạn, bảng khoản phí (kèm chỉ số × đơn giá), tổng, trạng thái; nếu đã thanh toán: "BIÊN NHẬN" + phương thức + thời điểm + mã giao dịch. `Content-Disposition: attachment; filename="hoa-don-<can>-<ky>.pdf"`.
5. Nhắc tự động:
   - Job billing `DueSoonJob` (cron 08:00 hằng ngày, zone Asia/Ho_Chi_Minh): hóa đơn UNPAID có `due_date` trong [hôm nay, hôm nay+3] và `due_soon_notified_at IS NULL` → ghi outbox `invoice.due_soon` (payload như các event billing hiện có) + đặt cờ, trong cùng transaction.
   - residence: listener mới cho topic `billing.events` xử lý `invoice.issued`, `invoice.due_soon`, `invoice.overdue` → tạo `ResidentNotification("PERSONAL", null, apartmentCode, ...)` type `HOA_DON`. Chống trùng: residence V31 bảng `processed_event(event_id VARCHAR PK, processed_at)` (hoặc unique key tương đương); event lặp → bỏ qua. Theo mẫu `IdentityEventListener` (DLQ nếu có).
6. FE cư dân (`ResidentBillingPage.tsx`): dòng điện/nước hiển thị `chỉ số cũ → mới = N kWh × đơn giá`; nút **Tải PDF** (helper `apiFetchBlob` mới, không đụng `apiFetch`). FE manager: form khoản phí điện/nước có ô chỉ số cũ/mới, đơn giá (gợi ý từ fee type), số tiền tự tính (chỉ hiển thị).

**Kiểm thử BE:** chỉ số mới < cũ → 400; amount do server tính đúng; PDF trả `application/pdf` bắt đầu `%PDF` và chứa chữ có dấu không lỗi (render được); cư dân lấy PDF căn khác → 404; DueSoonJob chỉ chọn đúng khoảng và chỉ một lần; listener tạo thông báo căn hộ và bỏ qua event lặp.

## S4 — Khách ở qua đêm

1. residence V32 trên `visitor`: `qua_dem BOOLEAN NOT NULL DEFAULT false`, `cccd_khach VARCHAR(12) NULL`. CHECK: `NOT qua_dem OR (cccd_khach ~ '^[0-9]{12}$')`.
2. Luật (service): `quaDem=true` → bắt buộc CCCD 12 số, `validTo - validFrom ≤ 7 ngày` và phải qua ít nhất một nửa đêm (khác ngày lịch theo giờ VN). `quaDem=false` → giữ luật cũ. Vẫn cần ban quản lý duyệt như khách thường.
3. Event `VisitorEvent` thêm `quaDem`, `cccdKhach` (contract với access `VisitorEventListener` — sửa cả hai). access V15: `visitor_read` thêm `qua_dem BOOLEAN NOT NULL DEFAULT false`, `cccd_khach VARCHAR(12)`. Event cũ không có trường → mặc định false.
4. API response visitor (cư dân, manager, bảo vệ) thêm `quaDem`, `soDem` (tính), `cccdKhach` (cư dân của căn và nhân viên thấy; che 8 số đầu khi hiển thị cho bảo vệ ở FE không cần — hiển thị đủ cho bảo vệ để đối chiếu).
5. FE cư dân: ô "Ở qua đêm" → hiện CCCD khách, chọn số đêm (1–7) tự đặt `validTo`; lịch sử hiện badge "Qua đêm · N đêm". Manager duyệt thấy badge + CCCD. Bảo vệ (`KhachTab.tsx`, danh sách đang ở trong) thấy badge "Qua đêm" và hạn ra.

**Kiểm thử BE:** qua đêm thiếu/sai CCCD → 400; quá 7 ngày → 400; cùng ngày → 400; event mang `quaDem`; access listener lưu cờ; event cũ (thiếu trường) vẫn xử lý được.

## S5 — Lịch bảo trì / cắt điện / cắt nước

1. residence V33 bảng `maintenance_schedule(id UUID PK, loai VARCHAR(20) CHECK IN ('BAO_TRI','CAT_DIEN','CAT_NUOC','KHAC'), tieu_de VARCHAR(200) NOT NULL, noi_dung VARCHAR(2000), bat_dau TIMESTAMPTZ NOT NULL, ket_thuc TIMESTAMPTZ NOT NULL CHECK (ket_thuc > bat_dau), pham_vi VARCHAR(10) CHECK IN ('TOAN_TOA','TOA','CAN_HO'), toa VARCHAR(10), apartment_code VARCHAR(20), tao_boi UUID NOT NULL, tao_luc TIMESTAMPTZ NOT NULL, huy_luc TIMESTAMPTZ)`; CHECK phạm vi ↔ cột (`TOA` cần `toa`, `CAN_HO` cần `apartment_code`).
2. Manager: `POST/GET /resident/admin/schedules`, `POST /resident/admin/schedules/{id}/cancel`. Tạo → sinh thông báo: TOAN_TOA = 1 thông báo GENERAL; TOA = 1 thông báo PERSONAL mỗi căn của tòa (từ `apartment.block`); CAN_HO = 1 thông báo PERSONAL cho căn. type `LICH_BAO_TRI`. Hủy → thông báo "Đã hủy lịch ..." cùng phạm vi.
3. Cư dân: `GET /resident/schedules` → lịch chưa hủy, `ket_thuc ≥ now`, khớp phạm vi của cư dân (toàn tòa, tòa = block của cư dân, hoặc căn của cư dân), sắp theo `bat_dau`.
4. FE: tab/ khối "Lịch bảo trì" trong `ManagerOperationsPage.tsx` (form + danh sách + hủy). Cư dân: thẻ "Lịch sắp tới" trên dashboard `/tong-quan` và mục trong trang Thông báo; badge "Đang diễn ra" khi now ∈ [bắt đầu, kết thúc].

**Kiểm thử BE:** phạm vi TOA thiếu tòa → 400; cư dân tòa A không thấy lịch tòa B; tạo lịch tòa sinh đúng số thông báo; hủy ẩn khỏi danh sách cư dân.

## S6 — Mời thành viên tạo tài khoản

1. residence V34 bảng `household_invite(code VARCHAR(12) PK, resident_id UUID FK NOT NULL, created_by UUID NOT NULL, expires_at TIMESTAMPTZ NOT NULL, used_at TIMESTAMPTZ)`. Mã 8–12 ký tự SecureRandom (theo `VisitorService.generateCode`), hết hạn 7 ngày; mỗi resident tối đa 1 mã còn hiệu lực (tạo mới thì vô hiệu mã cũ).
2. `POST /resident/household/members/{memberId}/invite` (chủ hộ; thành viên chưa có tài khoản) → `{code, expiresAt}`.
3. identity: `/auth/register` nhận `inviteCode?`; truyền vào `UserRegisteredEvent` (trường mới, tùy chọn). Khi có `inviteCode`, identity KHÔNG bắt các trường hồ sơ cư dân (idCard/gender/apartment) — chỉ username/password/fullName/email/phone theo luật tài khoản.
4. residence `IdentityEventListener`/`createFromAccount`: có `inviteCode` hợp lệ (chưa dùng, chưa hết hạn) → gán `resident.userId` của resident trong mã, đánh dấu `used_at`, KHÔNG tạo resident mới. Mã không hợp lệ → đưa vào DLQ như lỗi hiện có (tài khoản vẫn tồn tại nhưng chưa liên kết; manager xử lý).
5. FE: chủ hộ bấm **Mời tạo tài khoản** → hiện mã + hạn (copy được). Trang đăng ký có ô "Mã mời (nếu có)"; có mã thì ẩn các trường hồ sơ cư dân.

**Kiểm thử:** mã hết hạn/đã dùng → không liên kết; mã hợp lệ → resident cũ có userId, không sinh resident mới; event không có `inviteCode` giữ hành vi cũ.

## Triển khai

4 track song song, mỗi track một cặp worktree (BE + FE) nhánh con từ `feat/cu-dan`, DB nháp riêng:

| Track | Sprint | Nhánh | DB nháp |
|---|---|---|---|
| A | S1 → S6 | `feat/cu-dan-a` | `srp_cudan_a` |
| B | S2 → S5 | `feat/cu-dan-b` | `srp_cudan_b` |
| C | S3 | `feat/cu-dan-c` | `srp_cudan_c` |
| D | S4 | `feat/cu-dan-d` | `srp_cudan_d` |

Xong mỗi track: review → merge vào `feat/cu-dan` (giải conflict ở `ResidentPortalService`, `ResidentPortalPage.tsx`, `ManagerOperationsPage.tsx`, `SecurityConfig`) → chạy toàn bộ test residence/billing/access/identity/gateway trên DB nháp mới `srp_cudan_final` (V1→V34 đủ thứ tự) → build FE → chạy local kiểm giao diện thật.
