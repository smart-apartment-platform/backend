# Khách thăm hợp nhất — duyệt, khách vãng lai, check-in/out

**Ngày:** 2026-10-02
**Phạm vi:** gộp hai hệ thống khách về một; luồng duyệt; khách vãng lai tại quầy bảo vệ;
quét QR vào/ra; danh sách khách đang trong tòa — cho RESIDENT, SECURITY, MANAGER.
**Kế thừa:** `2026-09-11-visitor-access-design.md` (giai đoạn 1). Spec này sửa và mở rộng nó;
chỗ nào không nhắc tới thì giữ nguyên như spec cũ.

---

## 1. Vấn đề

Hiện có **hai hệ thống khách song song**:

| | A — `resident_visitor` (V7) | B — `visitor` (V21) + `ScanService` |
|---|---|---|
| Frontend dùng | Có (cư dân, quản lý, bảo vệ) | Không |
| Hiệu lực | Theo **ngày** | Theo **khoảng giờ** |
| Duyệt | Quản lý duyệt `PENDING → APPROVED` | Không có (`HIEU_LUC` ngay) |
| Cổng đối chiếu | access **gọi đồng bộ** sang residence | Bản sao `visitor_read` qua Kafka |
| Một mã một lần | Code ứng dụng (`USED`) | Partial unique index, có test tranh chấp |
| Khách vãng lai | Chỉ cho shipper | Có model (`tao_boi = BAO_VE`) |
| Lối vào | — | **Không controller nào gọi `ScanService.scan`**; gateway chặn SECURITY khỏi `/residence/**` và chặn RESIDENT POST |

So với chức năng cần có cho vai bảo vệ:

| Chức năng | Hiện trạng |
|---|---|
| Xem khách cư dân đăng ký trước | Có (A, qua tra cứu) |
| Xác nhận / check-in | Có (A, gõ mã; chưa quét QR) |
| Check-out | Có chiều `OUT`, nhưng không có danh sách "đang trong tòa" |
| Khách vãng lai | Chưa có cho khách thăm |

**Quyết định:** gộp về B, giữ bước duyệt, gỡ phần khách thăm của A (giữ luồng shipper).

---

## 2. Quyết định đã chốt

1. **Nền là B.** Đúng nguyên tắc "cổng không gọi đồng bộ" (`kien-truc-he-thong.md:202, 640`).
2. **Khách đăng ký trước** do quản lý duyệt.
3. **Khách vãng lai** do cư dân căn đó xác nhận trên app; bảo vệ được ghi đè sau khi gọi điện,
   bắt buộc ghi chú.
4. **Một mã: vào một lần, ra một lần.** Giữ partial unique index của V5. Khách ở nhiều ngày →
   nhiều lượt.
5. **Đi từng lát**, mỗi lát một PR demo được (mục 9).
6. **Bỏ dữ liệu khách thăm cũ** của `resident_visitor`, không chuyển đổi.
7. **Không tự đóng** lượt "đang trong tòa" và **không tự hủy** lượt vãng lai chờ lâu — người
   thật xử lý (giữ nguyên lập luận mục 9 của spec cũ).

---

## 3. Trạng thái và mô hình dữ liệu

### 3.1 Trạng thái lượt khách (residence)

```
                 quản lý duyệt (khách đăng ký trước)
                 cư dân xác nhận / bảo vệ ghi đè (khách vãng lai)
   CHO_DUYET ─────────────────────────────────────► HIEU_LUC
      │  │                                              │
      │  └── từ chối ──► TU_CHOI                         │
      └───── hủy ─────► DA_HUY ◄──────── hủy ─────────────┘
```

Chỉ lưu bốn giá trị trên. **Suy ra, không lưu:** `HET_HAN` (từ `hieu_luc_den`), và
"chưa đến / đang trong tòa / đã về" (từ `access_event` bên access).

Cả hai loại khách đều tạo ở `CHO_DUYET`. Ai được chuyển trạng thái:

| Loại | `tao_boi` | Duyệt / từ chối | `cach_duyet` khi duyệt | Hủy |
|---|---|---|---|---|
| Đăng ký trước | `CU_DAN` | MANAGER | `QUAN_LY` | người mời (RESIDENT), MANAGER |
| Vãng lai | `BAO_VE` | RESIDENT cùng căn | `CU_DAN` | SECURITY, MANAGER |
| | | SECURITY (bắt buộc `ghi_chu`) | `BAO_VE_GOI_DIEN` | |

Duyệt và từ chối chỉ áp dụng khi lượt đang `CHO_DUYET`. Hủy áp dụng khi lượt đang
`CHO_DUYET` hoặc `HIEU_LUC`.

### 3.2 `residence` — `V23__visitor_duyet.sql`

```sql
ALTER TABLE visitor DROP CONSTRAINT visitor_trang_thai_hop_le;

ALTER TABLE visitor
    ADD COLUMN cach_duyet     VARCHAR(20),
    ADD COLUMN nguoi_duyet_id UUID,          -- user id; khong khoa ngoai, cung ly do nguoi_moi_id
    ADD COLUMN duyet_luc      TIMESTAMPTZ,
    ADD COLUMN ly_do_tu_choi  VARCHAR(500);

-- Luot HIEU_LUC tao truoc khi co buoc duyet: coi nhu quan ly da duyet.
UPDATE visitor SET cach_duyet = 'QUAN_LY', duyet_luc = created_at WHERE trang_thai = 'HIEU_LUC';

ALTER TABLE visitor ALTER COLUMN trang_thai SET DEFAULT 'CHO_DUYET';

ALTER TABLE visitor
    ADD CONSTRAINT visitor_trang_thai_hop_le
        CHECK (trang_thai IN ('CHO_DUYET', 'HIEU_LUC', 'TU_CHOI', 'DA_HUY')),
    ADD CONSTRAINT visitor_cach_duyet_hop_le
        CHECK (cach_duyet IS NULL OR cach_duyet IN ('QUAN_LY', 'CU_DAN', 'BAO_VE_GOI_DIEN')),
    -- Khong ton tai luot "co hieu luc ma khong biet ai cho".
    ADD CONSTRAINT visitor_hieu_luc_phai_co_nguoi_duyet
        CHECK (trang_thai <> 'HIEU_LUC' OR (cach_duyet IS NOT NULL AND duyet_luc IS NOT NULL)),
    -- Bao ve ghi de phai de lai dau vet ai da dong y qua dien thoai.
    ADD CONSTRAINT visitor_ghi_de_phai_co_ghi_chu
        CHECK (cach_duyet IS DISTINCT FROM 'BAO_VE_GOI_DIEN' OR ghi_chu IS NOT NULL);
```

### 3.3 `access` — `V7__visitor_read_trang_thai.sql`

```sql
ALTER TABLE visitor_read ADD COLUMN trang_thai VARCHAR(20) NOT NULL DEFAULT 'HIEU_LUC';
UPDATE visitor_read SET trang_thai = 'DA_HUY' WHERE da_huy;
ALTER TABLE visitor_read DROP COLUMN da_huy;
```

Cần `trang_thai` để `ScanService` trả lý do **"chưa được duyệt"**. Nếu chỉ đẩy sang những lượt đã
duyệt, bảo vệ sẽ nhận "không tìm thấy mã" và không đoán được vì sao.

### 3.4 Khách vãng lai

`hieu_luc_tu = now()`. `hieu_luc_den` mặc định 23:59 cùng ngày (giờ Việt Nam), bảo vệ sửa được.
`nguoi_moi_id = NULL`. Mỗi mã vẫn chỉ vào một lần.

---

## 4. Luồng

### 4.1 Khách vãng lai

```
Bảo vệ  POST /residence/visitors {fullName, phone, apartmentCode, plateNumber?, validFrom, validTo}
          → visitor CHO_DUYET
          → ResidentNotification PERSONAL cho mọi cư dân ACTIVE có tài khoản của căn
          → outbox visitor.invited ─Kafka─► access.visitor_read (CHO_DUYET)
Cư dân  PATCH /residence/visitors/{id}/decision {decision: DUYET}
        (hoặc bảo vệ PATCH ... {decision: DUYET, note: "đã gọi chị Lan 0905…"})
          → HIEU_LUC → outbox visitor.approved ─Kafka─► visitor_read (HIEU_LUC)
Bảo vệ  thấy HIEU_LUC qua polling → bấm "Cho vào" → POST /access/security/gate/scan {code, IN}
```

### 4.2 Khách đăng ký trước

Cư dân tạo lượt (`CHO_DUYET`), quản lý duyệt, cư dân mở QR gửi khách, bảo vệ quét QR lúc khách
đến. Cùng các endpoint như 4.1.

### 4.3 Kafka

Mọi sự kiện trên `visitor.events` — `visitor.invited`, `visitor.approved`, `visitor.rejected`,
`visitor.cancelled` — mang **đủ summary kèm `status`**:

```
{ code, fullName, apartmentCode, plateNumber, validFrom, validTo, status }
```

`VisitorEventListener` chỉ còn **upsert theo `code`**, bỏ nhánh đặc biệt "bỏ qua cancelled khi
chưa thấy mã". Thứ tự sự kiện được giữ vì key phân vùng là `aggregateId`. Đổi hợp đồng ở hai phía
trong **cùng một commit**.

Độ trễ residence → access khoảng 1 giây (`srp.outbox.poll-interval-ms`). Nếu bảo vệ quét trong
khoảng đó, họ nhận "chưa được duyệt" rồi quét lại. Mình chấp nhận độ trễ này, không xử lý thêm.

### 4.4 Quét cổng — thứ tự kiểm tra mới

**Chiều IN** (thứ tự này cũng là thứ tự lý do trả về):

1. thiếu mã
2. không tìm thấy mã
3. lượt thăm đã bị hủy
4. **chưa được duyệt** (`CHO_DUYET`) / **đã bị từ chối** (`TU_CHOI`) ← mới
5. chưa tới giờ hẹn
6. mã đã hết hạn
7. mã đã được sử dụng (chốt thật là partial unique index)

**Chiều OUT:**

1. thiếu mã
2. không tìm thấy mã
3. **chưa có lượt vào** ← mới
4. đã ghi ra rồi (chốt thật là partial unique index)

OUT **không** kiểm tra hủy, duyệt hay hạn. Sửa hai lỗi của `ScanService` hiện tại:

- **Lỗi 1:** OUT kiểm tra hủy và hết hạn trước khi xét chiều. Khách ở quá giờ, hoặc lượt bị hủy
  khi khách đã ở trong tòa, sẽ không check-out được, và danh sách "đang trong tòa" kẹt vĩnh viễn.
- **Lỗi 2:** OUT không đòi phải có IN. Một mã hợp lệ chưa từng vào vẫn ghi được OUT.

Mọi lần từ chối vẫn ghi `access_event` như cũ.

---

## 5. API

### 5.1 residence-service

| Phương thức | Đường dẫn | Vai | Ghi chú |
|---|---|---|---|
| `POST` | `/visitors` | RESIDENT, SECURITY, MANAGER | có sẵn; tạo ở `CHO_DUYET`; SECURITY/MANAGER tạo thì gửi thông báo cho cư dân |
| `PATCH` | `/visitors/{id}/decision` | RESIDENT, SECURITY, MANAGER | **mới**. Thân `{decision: DUYET\|TU_CHOI, reason?, note?}`. Kiểm quyền theo bảng 3.1. `reason` bắt buộc khi `TU_CHOI`; `note` bắt buộc khi SECURITY quyết định |
| `PATCH` | `/visitors/{id}/huy` | RESIDENT, SECURITY, MANAGER | có sẵn; **thêm SECURITY**, chỉ cho lượt `tao_boi = BAO_VE` |
| `GET` | `/visitors/toi` | RESIDENT | lượt mình mời **cộng** lượt vãng lai của căn mình |
| `GET` | `/visitors` | MANAGER, SECURITY | có sẵn; lọc theo căn, trạng thái, `createdBy`, và khoảng thời gian theo nghĩa **giao nhau** (`validTo >= from AND validFrom <= to`) |

`VisitorResponse` thêm `approvalMethod`, `approvedAt`, `rejectReason`, và `expired` (boolean suy ra).

Tên khóa JSON theo quy ước đang có (tiếng Anh, như `CreateVisitorRequest`); giá trị enum giữ tiếng Việt như cột DB.

### 5.2 access-service

| Phương thức | Đường dẫn | Vai | Ghi chú |
|---|---|---|---|
| `POST` | `/security/gate/scan` | SECURITY | **mới**. Thân `{code, direction: IN\|OUT, gate?}`. Trả `{allowed, reason?, fullName?, apartmentCode?}` |
| `GET` | `/security/gate/inside` | SECURITY | **mới**. Lượt có IN `ALLOWED` (GATE_SCAN) mà chưa có OUT; mỗi dòng kèm `enteredAt`, `validTo`, `overdue` |

Đường dẫn tính từ access-service; qua gateway là `/api/v1/access/security/gate/...` (`StripPrefix=3`), cùng chỗ với các endpoint `/security/*` đang có.

`X-User-Id` của bảo vệ đi vào `guardId` của `access_event`.

### 5.3 Gateway (`SecurityConfig`)

Đặt **trước** luật `/api/v1/residence/**` chung:

```java
.pathMatchers("/api/v1/residence/visitors", "/api/v1/residence/visitors/**")
        .hasAnyRole("ADMIN", "MANAGER", "SECURITY", "RESIDENT")
```

Xóa ghi chú TODO về `/residence/visitors`. Lọc theo bản ghi vẫn nằm ở service.
`/api/v1/access/**` giữ nguyên là SECURITY.

---

## 6. Giao diện

Sửa trên các trang đang có, **không thêm route**.

### 6.1 Bảo vệ — `SecurityOperationsPage`, khu "Khách"

Khu này thay form verify VISITOR cũ. Form shipper giữ nguyên.

- **Quét:** camera đọc QR, **ô gõ mã luôn hiện** làm đường lui. Có nút chọn chiều Vào/Ra.
- **Kết quả** to, có chữ và biểu tượng, không chỉ dựa vào màu: ✅ **CHO VÀO** kèm tên và căn;
  ⛔ **TỪ CHỐI** kèm lý do.
- **Tạo khách vãng lai:** tên, SĐT, căn, biển số (tùy chọn), giờ hết hạn.
- **Đang chờ cư dân xác nhận:** polling 5 giây một lần. Lượt đã `HIEU_LUC` → nút **Cho vào**
  (gọi `gate/scan` IN). Nút **Đã xác nhận qua điện thoại** bắt buộc nhập ghi chú. Nút **Hủy**
  dùng khi khách bỏ về. Lượt `TU_CHOI` hiện lý do.
- **Khách đăng ký hôm nay:** lượt `HIEU_LUC` có hiệu lực trong ngày.
- **Đang trong tòa:** nút **Ghi ra** trên từng dòng. Dòng quá hạn mang nhãn ⚠ "Quá giờ, chưa ra".

### 6.2 Cư dân — `ResidentPortalPage`, tab Khách

- **Khung "Khách đang chờ bạn xác nhận"** ở đầu tab, chỉ hiện khi có lượt vãng lai `CHO_DUYET`
  của căn. Mỗi lượt có hai nút **Cho vào / Từ chối** (từ chối hỏi lý do). Thông báo trong chuông
  trỏ về đây.
- **Form đăng ký:** tên, SĐT, biển số, từ lúc – đến lúc.
- **Danh sách lượt mình mời:** trạng thái *Chờ duyệt / Đã duyệt / Từ chối (kèm lý do) / Đã hủy /
  Hết hạn*. Lượt đã duyệt bấm vào hiện **QR kèm mã chữ**. Hủy được khi đang *Chờ duyệt* hoặc
  *Đã duyệt*.

### 6.3 Quản lý — `ManagerOperationsPage`, mục Khách

Hàng chờ duyệt khách đăng ký trước (Duyệt / Từ chối kèm lý do). Danh sách toàn bộ lượt, lọc theo
căn và trạng thái. Nguồn đổi từ `/resident/admin/visitors` sang `/visitors`.

### 6.4 Thư viện

- `qrcode`: sinh QR phía client từ chuỗi mã.
- `jsqr`: đọc QR từ khung hình camera. Phần mở camera theo cách `QuetMatPage` đang làm.

Không dùng `BarcodeDetector` có sẵn của trình duyệt vì Safari iOS chưa hỗ trợ.

---

## 7. Lỗi biên

| Tình huống | Xử lý |
|---|---|
| Hai người cùng duyệt một lượt (hai cư dân cùng căn, hoặc cư dân và bảo vệ ghi đè) | `UPDATE … WHERE trang_thai = 'CHO_DUYET'`. Người đến sau nhận **409 "lượt đã được xử lý"**; UI tải lại |
| Cư dân duyệt lượt của căn khác | **404** (không để lộ là lượt đó có tồn tại) |
| Sai loại người duyệt (quản lý duyệt vãng lai, cư dân duyệt đăng ký trước, bảo vệ duyệt đăng ký trước) | **403** |
| Bảo vệ hủy lượt cư dân đăng ký | **403** |
| Hủy khi khách đã ở trong tòa | Cho phép. Mã không vào lại được, vẫn ghi ra được (mục 4.4) |
| Quét trong khoảng trễ Kafka | Từ chối "chưa được duyệt", vẫn ghi `access_event`; bảo vệ quét lại |
| Camera hỏng hoặc bị từ chối quyền | Ô gõ mã luôn hiện |
| Căn không có cư dân nào có tài khoản | Không ai nhận thông báo; bảo vệ dùng ghi đè qua điện thoại |
| Khách quên ghi ra quá 30 ngày | `AccessRetentionService` xóa `access_event` cũ hơn 30 ngày, nên lượt đó rơi khỏi "đang trong tòa". Chấp nhận; ghi chú tại `findInside` |

---

## 8. Kiểm thử

Test chạm DB theo khuôn đang có: `@DataJpaTest` +
`@AutoConfigureTestDatabase(Replace.NONE)` + `@DynamicPropertySource`. **Không** tạo
`src/test/resources/application.yml`.

**residence**
- Ma trận quyền duyệt, từ chối và hủy theo bảng 3.1: mỗi ô một test.
- Hai lượt duyệt đua nhau trên Postgres thật: đúng một lượt thắng, lượt kia nhận 409.
- CHECK của DB: chặn `HIEU_LUC` khi thiếu `cach_duyet`; chặn `BAO_VE_GOI_DIEN` khi thiếu `ghi_chu`.
- Bảo vệ tạo lượt: mọi cư dân ACTIVE có tài khoản của căn đều nhận thông báo.
- `GET /visitors/toi`: không trả lượt của người khác cùng căn, trừ lượt vãng lai của căn.
- Mỗi chuyển trạng thái ghi đúng một sự kiện outbox, có `status`.

**access**
- **Test đỏ trước** cho lỗi 1 (OUT sau hết hạn hoặc bị hủy vẫn phải được) và lỗi 2 (OUT khi
  chưa có IN phải bị chặn).
- IN với `CHO_DUYET` và `TU_CHOI` trả đúng lý do.
- Listener upsert theo `status`, kể cả khi `visitor.cancelled` đến trước khi đã thấy mã.
- `gate/inside`: loại lượt đã ra, đánh dấu lượt quá hạn.
- `ScanServiceTest` và `ScanConcurrencyTest` đang có vẫn xanh.

**gateway**
- SECURITY và RESIDENT gọi được `/residence/visitors/**`; vẫn bị chặn ở `/residence/residents`.

**Đầu cuối**
- Chạy skill `run-smart-apartment-platform`, đi trọn luồng khách vãng lai và luồng khách đăng ký
  trước bằng ba tài khoản thật qua gateway.

---

## 9. Các lát PR

| Lát | Nội dung | Phụ thuộc |
|---|---|---|
| 1. BE | V23, duyệt/hủy/thông báo bên residence, summary có `status`, V7 `visitor_read.trang_thai`, listener upsert, `POST /security/gate/scan` kèm sửa hai lỗi, `GET /security/gate/inside`, gateway | — |
| 2. FE bảo vệ | Mục 6.1, thêm `qrcode` + `jsqr` | 1 |
| 3. FE cư dân + quản lý | Mục 6.2, 6.3 | 1 |
| 4. Dọn A | Gỡ nhánh `VISITOR` trong `AccessSecurityService.verify` và `verifyVisitorAccess` bên residence, các endpoint `/resident/visitors` và `/resident/admin/visitors` cho khách thăm cùng DTO; xóa dòng khách thăm cũ trong `resident_visitor` (giữ shipper); cập nhật `chuc-nang-theo-vai-tro.md` | 2, 3 |

Hai lát 2 và 3 làm song song được sau khi lát 1 merge. Contract là mục 5.

---

## 10. Ngoài phạm vi

- Cư dân xem khách *đang trong tòa / đã về*: dữ liệu nằm ở access, mà gateway chặn RESIDENT khỏi
  `/access/**`. Muốn làm phải thêm một luồng sự kiện ngược về residence.
- Số liệu ra/vào trên dashboard quản lý (`/access/thong-ke` của spec cũ).
- Ra vào nhiều lần với cùng một mã.
- Tự hủy lượt vãng lai chờ lâu; tự đóng lượt quên ghi ra.
- WebSocket thay cho polling.
- Chống dò mã theo số lần thử sai (giữ nguyên mục 9 của spec cũ).
