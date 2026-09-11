# Khách thăm & kiểm soát ra vào — giai đoạn 1

**Ngày:** 2026-09-11
**Phạm vi:** đăng ký khách, mã QR ra vào, lịch sử khách — cho ba vai RESIDENT, SECURITY, MANAGER.
**Không thuộc phạm vi:** nhận diện khuôn mặt, WebSocket realtime, cảnh báo an ninh (giai đoạn 2).

---

## 1. Vấn đề

`access-service` là dịch vụ duy nhất còn rỗng: chỉ có `AccessServiceApplication.java`,
`application.yml` và `V1__init_outbox.sql`. Nhưng kiến trúc đã dành sẵn chỗ cho nó —
`Topics.java` khai báo đủ `visitor.events`, `access.events`, `ai.recognition`,
`security.alerts`, và `srp-kafka-init` tạo sẵn cả 8 topic lúc khởi động.

Hệ quả đang thấy được: hai ô trên bảng điều khiển quản trị — "Khách đang trong chung cư"
và "Thống kê ra/vào" — là **dữ liệu giả**, vì không có gì sinh ra chúng.

Tài liệu kiến trúc đã chốt sẵn một phần:

| Điều | Nguồn |
|---|---|
| `residence-service` sở hữu bảng `visitor` (cùng bounded context "đăng ký") | `kien-truc-he-thong.md:219, 377` |
| `visitor.events`: residence phát, access tiêu thụ | `:315` |
| Cổng quyết định **không gọi đồng bộ** sang dịch vụ khác — chỉ đọc read model cục bộ | `:202, 640` |
| RESIDENT: "Đăng ký khách thăm · xem lịch sử ra vào của căn hộ mình" | `chuc-nang-theo-vai-tro.md:104` |
| TODO: tách `/residence/visitors` cho RESIDENT ghi được | `SecurityConfig.java` |

Phần QR **không có trong tài liệu**. Toàn bộ luồng cổng được thiết kế quanh nhận diện
khuôn mặt cho cư dân; khách không có embedding nào để đối chiếu, nên QR chính là chứng
chỉ thay thế khuôn mặt.

---

## 2. Ranh giới dịch vụ

### 2.1 residence-service sở hữu *lượt thăm*

Ai mời, mời ai, thăm căn nào, hiệu lực từ lúc nào tới lúc nào. Đây là dữ liệu đăng ký,
đúng bounded context mà tài liệu đã định.

Trạng thái ở residence **chỉ có hai giá trị**: `HIEU_LUC` và `DA_HUY` — hai thứ residence
thật sự điều khiển. `HET_HAN` **suy ra** từ `hieu_luc_den`, không lưu.

### 2.2 access-service sở hữu *sự kiện ra vào*

"Đã dùng mã" và "đang trong tòa nhà" đều **suy ra từ `access_event`**, không lưu ở
residence.

Lý do dứt khoát: nhánh căn hộ vừa phải sửa đúng lớp lỗi này. Cột `apartment.status` lưu ở
residence trong khi sự thật nằm ở bảng cư dân, không gì buộc chúng khớp, và giá trị cũ trôi
qua Kafka vào `billing.apartment_read` rồi quyết định căn nào được lập hóa đơn. Nếu residence
lưu `DA_DUNG` trong khi check-in xảy ra ở access thì đó là đúng con bug đó, mặc áo khác.

---

## 3. Mô hình dữ liệu

### 3.1 `residence` — `V11__visitor.sql`

```sql
CREATE TABLE visitor (
    id             UUID         PRIMARY KEY,
    ma             VARCHAR(16)  NOT NULL UNIQUE,   -- chuoi trong QR, xem 4.1
    ho_ten         VARCHAR(100) NOT NULL,
    so_dien_thoai  VARCHAR(20),
    bien_so_xe     VARCHAR(20),
    apartment_code VARCHAR(20)  NOT NULL,
    nguoi_moi_id   UUID,                           -- resident.id; NULL khi bao ve tao
    tao_boi        VARCHAR(20)  NOT NULL,          -- CU_DAN | BAO_VE
    hieu_luc_tu    TIMESTAMPTZ  NOT NULL,
    hieu_luc_den   TIMESTAMPTZ  NOT NULL,
    trang_thai     VARCHAR(20)  NOT NULL,          -- HIEU_LUC | DA_HUY
    ghi_chu        VARCHAR(500),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT visitor_trang_thai_hop_le CHECK (trang_thai IN ('HIEU_LUC', 'DA_HUY')),
    CONSTRAINT visitor_tao_boi_hop_le    CHECK (tao_boi IN ('CU_DAN', 'BAO_VE')),
    -- Khoang hieu luc phai co huong. Khong co rang buoc nay thi mot luot "het han truoc
    -- khi bat dau" se lot xuong DB va khong bao gio dung duoc, cung khong ai biet vi sao.
    CONSTRAINT visitor_khoang_hieu_luc    CHECK (hieu_luc_den > hieu_luc_tu)
);

CREATE INDEX idx_visitor_apartment ON visitor (apartment_code);
CREATE INDEX idx_visitor_nguoi_moi ON visitor (nguoi_moi_id) WHERE nguoi_moi_id IS NOT NULL;
```

`nguoi_moi_id` **không** đặt khóa ngoại tới `resident`: lượt khách là bản ghi lịch sử, xóa
cư dân không được xóa theo dấu vết ai đã mời ai vào tòa nhà.

### 3.2 `access` — `V2__visitor_access.sql`

```sql
-- Ban sao cuc bo tu visitor.events (muc 5.2). Cong doi chieu o day, KHONG goi sang residence.
CREATE TABLE visitor_read (
    ma             VARCHAR(16)  PRIMARY KEY,
    ho_ten         VARCHAR(100) NOT NULL,
    apartment_code VARCHAR(20)  NOT NULL,
    bien_so_xe     VARCHAR(20),
    hieu_luc_tu    TIMESTAMPTZ  NOT NULL,
    hieu_luc_den   TIMESTAMPTZ  NOT NULL,
    da_huy         BOOLEAN      NOT NULL DEFAULT false
);

CREATE TABLE access_event (
    id           UUID         PRIMARY KEY,
    visitor_ma   VARCHAR(16),                 -- NULL danh cho su kien cua cu dan (giai doan 2)
    huong        VARCHAR(10)  NOT NULL,       -- VAO | RA
    ket_qua      VARCHAR(20)  NOT NULL,       -- CHO_PHEP | TU_CHOI
    ly_do        VARCHAR(200),                -- bat buoc khi TU_CHOI
    cong         VARCHAR(50),
    bao_ve_id    UUID,
    xay_ra_luc   TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT access_huong_hop_le  CHECK (huong  IN ('VAO', 'RA')),
    CONSTRAINT access_ket_qua_hop_le CHECK (ket_qua IN ('CHO_PHEP', 'TU_CHOI')),
    -- Tu choi ma khong ghi ly do thi ban ghi vo dung: nguoi doc lich su khong biet
    -- chuyen gi da xay ra, va bao ve khong giai thich duoc cho khach.
    CONSTRAINT access_tu_choi_phai_co_ly_do
        CHECK (ket_qua = 'CHO_PHEP' OR ly_do IS NOT NULL)
);

CREATE INDEX idx_access_visitor ON access_event (visitor_ma) WHERE visitor_ma IS NOT NULL;
CREATE INDEX idx_access_thoi_gian ON access_event (xay_ra_luc DESC);
```

### 3.3 Chốt "một mã một lần" — `V3__khach_vao_mot_lan.sql`

```sql
-- Moi ma khach chi VAO duoc MOT lan va RA duoc MOT lan.
--
-- Cung thu thuat da chot payment_mot_don_cho_moi_hoa_don va household_mot_chu_ho: partial
-- unique index la cach DUY NHAT dieu nay dung ke ca khi hai bao ve quet cung mot ma cung
-- luc. Kiem "da dung chua" o tang ung dung roi moi INSERT la mot cua so doc-roi-ghi —
-- dung cua so ma nhanh thanh toan da phai dong bang khoa bi quan.
--
-- Chi rang buoc tren ban ghi CHO_PHEP: mot ma bi tu choi nhieu lan (khach quet lai) van
-- phai ghi duoc du moi lan de con truy vet.
CREATE UNIQUE INDEX access_khach_vao_mot_lan ON access_event (visitor_ma)
    WHERE huong = 'VAO' AND ket_qua = 'CHO_PHEP' AND visitor_ma IS NOT NULL;

CREATE UNIQUE INDEX access_khach_ra_mot_lan ON access_event (visitor_ma)
    WHERE huong = 'RA'  AND ket_qua = 'CHO_PHEP' AND visitor_ma IS NOT NULL;
```

**Khách đang trong tòa nhà** = có bản ghi `VAO/CHO_PHEP` mà chưa có `RA/CHO_PHEP`. Suy ra
bằng truy vấn, không lưu cột.

### 3.4 Vì sao chưa dùng Redis `occupancy:visitor`

Tài liệu (`:468`) có nhắc bộ đếm Redis. Giai đoạn 1 **không** dùng: số khách của một chung
cư là hàng chục, một câu `COUNT` trên index là đủ, còn bộ đếm Redis thì thêm một nguồn chân
lý thứ hai phải giữ đồng bộ — đúng lớp lỗi mà toàn bộ nhánh trước phải đi sửa. Khi nào đo
được là truy vấn chậm thật thì thêm cache, và lúc đó nó là *cache*, không phải sự thật.

---

## 4. Mã ra vào

### 4.1 Hình dạng

12 ký tự từ bảng chữ 31 ký tự (chữ hoa + số, **bỏ** `0 O 1 I L`) — gõ nhầm khó xảy ra.
Không gian mã là 31¹² ≈ 7,9×10¹⁷.

**Lưu 12 ký tự trần, không có dấu gạch.** Dấu gạch chỉ là cách hiển thị: `A7K2-M9QX-3RTV`
dễ đọc to cho nhau hơn `A7K2M9QX3RTV`. Cột vẫn để `VARCHAR(16)` chứ không phải `CHAR(12)`
để sau này đổi độ dài không phải migrate.

Mọi đầu vào phải **chuẩn hóa trước khi tra**: bỏ khoảng trắng, bỏ dấu gạch, chuyển hoa.
Thiếu bước này thì bảo vệ gõ đúng thứ nhìn thấy trên màn hình khách lại nhận "không tìm
thấy mã" — và sẽ không bao giờ đoán ra vì sao.

Mã **mờ**: không mang thông tin gì. Không suy ra được căn hộ, tên khách hay thời gian từ
chính chuỗi mã, nên một ảnh QR rò rỉ cũng không lộ gì về cư dân.

Sinh bằng `SecureRandom`, **không** phải `Random` — mã đoán được là mã vào được tòa nhà.

QR chỉ là cách *chở* chuỗi đó cho tiện. Bảo vệ luôn gõ tay được, nên camera hỏng không
chặn được lối vào.

### 4.2 Vì sao không dùng JWT ký sẵn

JWT xác thực được offline, nhưng **không thu hồi được trước hạn** và **không chặn được
dùng lại**: một ảnh QR chụp màn hình rồi chuyển cho người khác thì cả hai cùng vào được.
Đó đúng là phiên bản khách của lỗi trừ tiền hai lần.

Cái giá đã chấp nhận: **cổng phải có mạng** mới quét được. Đổi lại được thu hồi tức thì và
chốt một-lần ở tầng DB.

### 4.3 Thứ tự kiểm và lý do từ chối

Kiểm theo đúng thứ tự này, báo lý do **cụ thể đầu tiên gặp** — bảo vệ phải giải thích được
cho khách đang đứng trước mặt:

| Thứ tự | Điều kiện | Lý do trả về |
|---|---|---|
| 0 | chuỗi rỗng sau khi chuẩn hóa | `thieu ma` |
| 1 | không có trong `visitor_read` | `khong tim thay ma` |
| 2 | `da_huy` | `luot tham da bi huy` |
| 3 | `now() < hieu_luc_tu` | `chua toi gio hen` |
| 4 | `now() > hieu_luc_den` | `ma da het han` |
| 5 | đã có `VAO/CHO_PHEP` | `ma da duoc su dung` |

Mọi lần từ chối **đều ghi** một `access_event` với `ket_qua = TU_CHOI` và lý do. Mã bị thử
nhiều lần là tín hiệu an ninh, không được vứt đi.

Bước 5 là kiểm **phòng thủ**, không phải chốt: chốt thật là partial unique index. Ứng dụng
kiểm trước chỉ để trả thông điệp tiếng Việt tử tế thay vì lỗi constraint của Postgres —
và phải bắt `DataIntegrityViolationException` để hai bảo vệ quét cùng lúc thì người thứ hai
nhận đúng "mã đã được sử dụng" chứ không phải lỗi 500.

---

## 5. Sự kiện Kafka

| Topic | Bên phát | Loại sự kiện | Payload |
|---|---|---|---|
| `visitor.events` | residence | `visitor.invited`, `visitor.cancelled` | `ma`, `hoTen`, `apartmentCode`, `bienSoXe`, `hieuLucTu`, `hieuLucDen` |
| `access.events` | access | `access.entered`, `access.exited` | `visitorMa`, `apartmentCode`, `huong`, `xayRaLuc` |

**Lệch so với tài liệu, có chủ ý.** Bảng ở `kien-truc-he-thong.md:315` ghi `visitor.events`
mang cả `checked-in / checked-out` và do residence phát. Nhưng sơ đồ luồng cổng ở `:640`
lại cho access ghi `access_event` rồi phát `access.events`. Hai chỗ mâu thuẫn nhau. Spec
này theo sơ đồ luồng: **bên nào ghi dữ liệu thì bên đó phát sự kiện** — nguyên tắc của
Transactional Outbox, vì sự kiện phải nằm cùng transaction với dữ liệu nghiệp vụ. Residence
không thể phát `checked-in` cho một thao tác nó không thực hiện.

Sau khi làm xong phải sửa lại bảng ở `kien-truc-he-thong.md` cho khớp.

---

## 6. API

### 6.1 residence-service — lượt thăm

| Phương thức | Đường dẫn | Vai | Ghi chú |
|---|---|---|---|
| `POST` | `/visitors` | RESIDENT | tự đăng ký khách cho **căn của mình**; `nguoi_moi_id` lấy từ `X-User-Id` |
| `POST` | `/visitors` | SECURITY, MANAGER | tạo lượt vãng lai; phải truyền `apartmentCode` |
| `GET` | `/visitors/toi` | RESIDENT | lượt của chính mình |
| `GET` | `/visitors` | MANAGER, SECURITY | toàn bộ, lọc theo `apartmentCode`, khoảng thời gian, trạng thái |
| `PATCH` | `/visitors/{id}/huy` | RESIDENT (của mình), MANAGER | chuyển `DA_HUY` |

**Một đường dẫn, hai đường xử lý — service rẽ theo `X-Roles`, không theo thân request.**

- Người gọi có `RESIDENT` (và không có `MANAGER`/`SECURITY`): `apartmentCode` trong thân
  bị **bỏ qua hoàn toàn**, mã căn lấy từ hồ sơ cư dân tra theo `X-User-Id`, và
  `nguoi_moi_id` đặt bằng id cư dân đó. Tin vào `apartmentCode` client gửi lên thì cư dân
  căn này đăng ký khách vào căn khác được — gateway không chặn nổi vì nó không đọc thân.
- Người gọi có `MANAGER` hoặc `SECURITY`: `apartmentCode` là **bắt buộc** (khách tới thăm
  căn nào), `nguoi_moi_id` để `NULL`, `tao_boi = BAO_VE`.
- `RESIDENT` mà `X-User-Id` không tra ra hồ sơ cư dân nào → **400** với thông điệp rõ
  ("tai khoan chua gan voi ho so cu dan"), không phải 500. Đây là trạng thái có thật:
  tài khoản vừa tạo mà sự kiện identity chưa kịp dựng hồ sơ.

Phản hồi trả về **mã đầy đủ** để frontend dựng QR ngay, không cần gọi thêm lượt nữa.

`GET /visitors/toi` lọc theo `nguoi_moi_id`, không theo `apartmentCode` — cư dân thấy lượt
**mình** mời, không phải mọi lượt vào căn mình. Hai người cùng căn không nhất thiết được
xem khách của nhau.

### 6.2 access-service — cổng

| Phương thức | Đường dẫn | Vai | Ghi chú |
|---|---|---|---|
| `POST` | `/access/quet` | SECURITY, MANAGER | thân: `{ ma, huong, cong }`; trả kết quả + lý do |
| `GET` | `/access/dang-trong-toa` | SECURITY, MANAGER | khách đã vào chưa ra |
| `GET` | `/access/lich-su` | MANAGER, SECURITY | lọc theo ngày, căn, kết quả |
| `GET` | `/access/thong-ke` | ADMIN, MANAGER | lượt vào/ra hôm nay + số đang trong tòa |

`/access/quet` **không** gọi sang residence: đối chiếu trên `visitor_read`, đúng nguyên tắc
ở `:202`.

### 6.3 Gateway — hai luật phải sửa

Hiện `/api/v1/access/**` chặn RESIDENT (đúng — cư dân không có việc ở cổng), còn
`/api/v1/residence/**` ghi thì chặn SECURITY. Cần:

```java
// Cu dan tu dang ky khach cua minh — dat TRUOC luat /residence/** tong quat.
.pathMatchers(HttpMethod.POST, "/api/v1/residence/visitors")
        .hasAnyRole("ADMIN", "MANAGER", "SECURITY", "RESIDENT")
.pathMatchers("/api/v1/residence/visitors/**")
        .hasAnyRole("ADMIN", "MANAGER", "SECURITY", "RESIDENT")
```

Lọc theo bản ghi vẫn nằm ở service, không ở gateway — gateway không biết bản ghi thuộc về
ai. Đây là ràng buộc đã ghi sẵn trong `SecurityConfig`.

---

## 7. Giao diện — ba màn, ba vai

### 7.1 Cư dân — `/khach-cua-toi`

Đăng ký khách (tên, SĐT, biển số, khoảng thời gian), nhận mã + QR để gửi cho khách, hủy
lượt chưa dùng, xem lịch sử lượt mình mời kèm trạng thái *chưa đến / đang trong tòa / đã về*.

QR sinh **ở phía client** từ chuỗi mã — không cần endpoint trả ảnh, và chuỗi mã không phải
đi thêm một vòng qua mạng.

### 7.2 Bảo vệ — `/cong`

Tối giản có chủ ý: đây là màn hình dùng một tay, ngoài trời, có người đang đứng đợi.

- Ô quét QR bằng camera điện thoại, **kèm ô gõ mã** làm đường lui khi camera hỏng.
- Kết quả to và dứt khoát: **CHO VÀO** kèm tên/căn/người mời, hoặc **TỪ CHỐI** kèm lý do
  cụ thể. Không dùng riêng màu để phân biệt — phải có chữ và biểu tượng.
- Nút tạo khách vãng lai tại chỗ.
- Danh sách khách đang trong tòa, bấm để ghi RA.

### 7.3 Quản lý — `/khach`

Toàn bộ lượt khách, lọc theo căn/thời gian/trạng thái, thu hồi lượt đáng ngờ, thống kê
ra/vào. Đánh dấu rõ những lượt **đã quá hiệu lực mà chưa ghi ra** — xem mục 9.

### 7.4 Dashboard hết mock

`api/dashboard.ts` đang lấy `yeuCauDangXuLy`, `khachTrongChungCu`, `luotVaoHomNay`,
`luotRaHomNay` từ `soLieuGia()`. Ba mục sau nối vào `/access/thong-ke` và cờ `that` chuyển
thành `true`; dải cảnh báo "CHƯA CÓ BACKEND" tự thu lại vì nó bám theo cờ đó.

`yeuCauDangXuLy` **vẫn là giả** — tính năng tiếp nhận yêu cầu không thuộc phạm vi này.

---

## 8. Kiểm thử

- **Partial unique index**: hai luồng thật cùng quét một mã trên Postgres thật, đúng khuôn
  `PaymentConcurrencyTest`. Phải đỏ trước khi có index.
- Thứ tự lý do từ chối: mỗi nhánh ở bảng 4.3 một test.
- Từ chối vẫn ghi `access_event`.
- Cư dân không đăng ký được khách vào căn của người khác.
- `GET /visitors/toi` không trả lượt của cư dân khác cùng căn.
- Consumer `visitor.events` dựng đúng `visitor_read`, và `visitor.cancelled` đặt `da_huy`.
- `hieu_luc_den <= hieu_luc_tu` bị DB từ chối.

`access-service` chưa có test nào — đây là bộ đầu tiên. Test chạm DB dùng
`@DataJpaTest` + `@AutoConfigureTestDatabase(Replace.NONE)`, đặt cấu hình trong
`@DynamicPropertySource` của chính lớp test. **Không** tạo `src/test/resources/application.yml`:
file đó che khuất `src/main/resources/application.yml` và tước cấu hình của mọi test trong
module — bẫy này đã làm hỏng `ResidentControllerTest` ở nhánh trước.

---

## 9. Điểm yếu đã biết, không che giấu

**Khách không được ghi ra sẽ "ở trong tòa" mãi mãi.** Không có tự động đóng: đoán bừa rằng
khách đã về là bịa dữ liệu an ninh. Thay vào đó màn quản lý đánh dấu những lượt đã quá
`hieu_luc_den` mà chưa có bản ghi RA, để người thật xử lý. Tự động hóa việc này cần một
quyết định nghiệp vụ mà giai đoạn 1 chưa cần chốt.

**Chưa chống dò mã.** Không gian 10¹⁸ khiến dò mù là không khả thi, và gateway đã chặn
10 req/s, nhưng chưa có khóa theo số lần thử sai. Mọi lần từ chối đều được ghi nên sau này
dựng cảnh báo từ chính dữ liệu đó được.

**Cổng phải có mạng.** Là cái giá đã chọn ở mục 4.2.

---

## 10. Ngoài phạm vi — giai đoạn 2

- Nhận diện khuôn mặt cư dân: `ai.recognition` → access, pgvector, `ai-service` chưa tồn tại.
- WebSocket đẩy realtime về dashboard (`spring-boot-starter-websocket` đã có trong pom).
- `security.alerts` và màn cảnh báo.
- Redis `occupancy:visitor` như một cache, khi đo được là cần.
- Khách đi cùng xe: hiện chỉ ghi một biển số trên lượt.
