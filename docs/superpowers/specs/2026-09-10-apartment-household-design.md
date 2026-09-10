# Apartment — nối hộ gia đình vào backend thật & chấm dứt trạng thái căn hộ lệch

**Ngày:** 2026-09-10
**Phạm vi người dùng chốt:** nối thật + sửa mâu thuẫn trạng thái. Giữ `/apartments` và
`/households` là hai trang tách rời.

---

## 1. Vấn đề

Cây tính năng Apartment gồm 5 mục. Khảo sát code hiện tại:

| Mục | Hiện trạng |
|---|---|
| Danh sách căn hộ | Đã có thật, gọi API qua gateway. Không phải làm gì. |
| Thông tin căn hộ | `SidePanel` hiện lại đúng các trường đã có trong danh sách. Không mở rộng trong phạm vi này. |
| Quản lý chủ hộ | Backend đủ, **frontend vẫn đọc `src/mocks/api.ts`** — F5 là mất dữ liệu. |
| Quản lý thành viên | Như trên. Thêm: `relation` là text tự do, "chủ hộ" nhận diện bằng so khớp đúng chuỗi `"Chủ hộ"` có dấu. |
| Trạng thái căn hộ | Cột lưu và giá trị API **suy ra** không có gì buộc phải khớp nhau. |

### 1.1 Chuỗi lỗi trạng thái căn hộ (chạm vào tiền)

```
residence.apartment.status  (cột lưu, có thể đã cũ)
  └─> ApartmentEvent.tomTat()   gửi đi cột lưu, không phải giá trị suy ra
      └─> topic apartment.events
          └─> billing.ApartmentEventListener
              └─> billing.apartment_read.status
                  └─> InvoiceService.generate() gọi findByStatus("OCCUPIED")
                      khi request không truyền apartmentCodes
```

Hệ quả thật:

- Căn **có người ở** mà cột ghi `VACANT` → không được lập hóa đơn → thất thu.
- Căn **trống** mà cột ghi `OCCUPIED` → lập hóa đơn cho căn không ai ở.

`ApartmentService.trangThaiThuc()` suy ra `OCCUPIED`/`VACANT` từ số cư dân `ACTIVE`
và chỉ `MAINTENANCE` là do người đặt. Nhưng cột `status` vẫn được ghi tự do từ form
sửa, và **không thao tác nào lên cư dân phát `ApartmentEvent`** — nên `apartment_read`
đứng yên cho tới khi có người vào sửa căn hộ.

Sửa mỗi `tomTat()` là **không đủ**. Đây là lý do mục 3 dưới đây động vào `ResidentService`.

---

## 2. Mô hình dữ liệu — `V6__household_chu_ho.sql`

Quyết định đã chốt: **tách vai trò khỏi quan hệ.** `relation` chỉ còn mang nghĩa
"quan hệ VỚI chủ hộ", nên chính chủ hộ không có `relation`.

```sql
ALTER TABLE household_member ADD COLUMN is_head BOOLEAN NOT NULL DEFAULT false;
UPDATE household_member SET is_head = true WHERE relation = 'Chủ hộ';

ALTER TABLE household_member ALTER COLUMN relation DROP NOT NULL;
UPDATE household_member SET relation = NULL WHERE is_head;
UPDATE household_member SET relation = CASE relation
    WHEN 'Vợ'     THEN 'SPOUSE'
    WHEN 'Chồng'  THEN 'SPOUSE'
    WHEN 'Con'    THEN 'CHILD'
    WHEN 'Bố'     THEN 'PARENT'
    WHEN 'Mẹ'     THEN 'PARENT'
    WHEN 'Bố/Mẹ'  THEN 'PARENT'
    ELSE 'OTHER' END
  WHERE NOT is_head;

ALTER TABLE household_member ADD CONSTRAINT household_member_quan_he_hop_le
  CHECK (relation IS NULL OR relation IN
    ('SPOUSE','CHILD','PARENT','SIBLING','GRANDPARENT','GRANDCHILD','RELATIVE','TENANT','OTHER'));

-- chủ hộ thì không có quan hệ; không phải chủ hộ thì bắt buộc có
ALTER TABLE household_member ADD CONSTRAINT household_member_vai_tro_quan_he
  CHECK (is_head <> (relation IS NOT NULL));

-- head_name suy ra từ thành viên is_head, không lưu lặp nữa
ALTER TABLE household DROP COLUMN head_name;
```

Partial unique index đi **riêng** ở `V7__household_mot_chu_ho.sql`:

```sql
CREATE UNIQUE INDEX household_mot_chu_ho ON household_member (household_id) WHERE is_head;
```

Tách ra không phải để cho gọn mà để test đi được **đỏ trước**: viết test khi chưa có
index thì thấy DB nhận hai chủ hộ, thêm index vào thì test xanh. Gộp vào V6 thì test
xanh ngay từ đầu và không chứng minh được index làm việc gì.

Và `V8__dong_bo_trang_thai_can_ho.sql` sửa **một lần** cột `apartment.status` đang cũ:

```sql
UPDATE apartment a SET status = CASE
        WHEN a.status = 'MAINTENANCE' THEN 'MAINTENANCE'
        WHEN EXISTS (SELECT 1 FROM resident r WHERE r.apartment_code = a.code AND r.status = 'ACTIVE')
            THEN 'OCCUPIED'
        ELSE 'VACANT'
    END;
```

Giới hạn của V8, phải nói rõ: nó sửa được cột ở schema `residence` nhưng **không** sửa
được `billing.apartment_read` — bảng đó ở service khác và chỉ Kafka cập nhật. Bản đọc bên
billing sẽ đúng dần khi từng căn có thay đổi tiếp theo.

### 2.1 Giới hạn phải nói rõ

`household_mot_chu_ho` chỉ chặn được **nhiều hơn một** chủ hộ. Luật "phải có **ít nhất**
một" không diễn đạt được bằng constraint đơn giản (cần trigger hoãn), nên nó nằm ở tầng
service — giống hệt cách `payment` đang làm với `payment_mot_don_cho_moi_hoa_don`.

### 2.2 Vì sao bỏ `head_name`

Cùng lý do với danh sách người ở của căn hộ, đã ghi sẵn trong `ApartmentService`:
lưu lặp thì sẽ có ngày lệch. Đổi tên chủ hộ ở bảng thành viên mà quên cột `head_name`
là ra ngay dữ liệu tự mâu thuẫn. Một nguồn chân lý thì không bao giờ lệch.

---

## 3. Backend

### 3.1 Hộ gia đình

- `HouseholdMember`: thêm `boolean isHead`; `relation` bỏ `nullable = false`.
- `Household`: bỏ trường `headName`, bỏ tham số đó khỏi constructor.
- `HouseholdMemberDto`: thêm `boolean isHead`; `relation` cho phép null.
- `HouseholdResponse.headName`: **suy ra** từ thành viên có `isHead`.
- `HouseholdService.timTenChuHo()` (so khớp chuỗi) → thay bằng `kiemTraChuHo()` trả về
  chính thành viên chủ hộ. Luật giữ nguyên: đúng một chủ hộ, ít nhất một thành viên.
- Thêm kiểm quan hệ hợp lệ **ở tầng service, trước khi chạm DB**, để người dùng nhận
  400 tiếng Việt thay vì lỗi constraint của Postgres.

Tập quan hệ hợp lệ (dùng chung backend/frontend):
`SPOUSE, CHILD, PARENT, SIBLING, GRANDPARENT, GRANDCHILD, RELATIVE, TENANT, OTHER`

### 3.2 Trạng thái căn hộ — một nơi duy nhất được ghi

Thêm `ApartmentService.dongBoTrangThai(String maCanHo)`:

1. tính lại trạng thái từ số cư dân `ACTIVE` của căn đó (giữ nguyên `MAINTENANCE` nếu đang bật),
2. ghi vào cột `status`,
3. `outbox.record(ApartmentEvent.daCapNhat(...))`.

Cả ba bước nằm trong transaction của thao tác gây ra thay đổi — đúng nguyên tắc Outbox.

`ApartmentEvent` nhận trạng thái **được truyền vào** (`daTao(Apartment, String trangThai)`
và hai hàm còn lại cùng dạng), không tự đọc `a.getStatus()`, để không còn cách nào gửi
nhầm giá trị cũ.

`ApartmentService.create()` và `update()` cũng đi qua một đường đó. API vẫn nhận trường
`status`, nhưng từ nay nó chỉ mang nghĩa **ý định bật/tắt bảo trì**: gửi `MAINTENANCE`
là bật, gửi `OCCUPIED` hay `VACANT` là tắt — giá trị thật vẫn do `dongBoTrangThai` tính.
Giữ nguyên trường này thay vì đổi thành cờ boolean để không phá hợp đồng API đang chạy;
frontend chỉ còn hiện công tắc nên người dùng không bao giờ gửi hai giá trị kia nữa.

`ResidentService` gọi `dongBoTrangThai` ở mọi chỗ làm số cư dân đổi:

| Thao tác | Căn bị ảnh hưởng |
|---|---|
| `create` | 1 — căn của cư dân mới |
| `delete` | 1 |
| `update` đổi `status` `ACTIVE` ↔ `MOVED_OUT` | 1 |
| `update` đổi `apartmentCode` | **2** — căn cũ và căn mới |

Cột `apartment.status` **không cần migration**: nó vẫn tồn tại, chỉ là từ nay chỉ có
`dongBoTrangThai` được ghi nó.

Repository cần thêm:
- `ApartmentRepository.findByCode(String): Optional<Apartment>`
- `ResidentRepository.countByApartmentCodeAndStatus(String, String): long`

### 3.3 Kiểm thử

Hiện **không có test nào** cho `HouseholdService`. Cần viết mới:

- `HouseholdServiceTest`: tạo/sửa hộ; từ chối 0 chủ hộ; từ chối 2 chủ hộ; từ chối quan hệ
  lạ; từ chối chủ hộ có `relation`; `headName` trả về đúng người `isHead`; đổi tên chủ hộ
  thì `headName` đổi theo (chứng minh không còn lưu lặp).
- Test cho `household_mot_chu_ho`: chèn thẳng 2 chủ hộ qua repository phải vỡ ở tầng DB.
- `ApartmentServiceTest` bổ sung: `dongBoTrangThai` giữ `MAINTENANCE`; chuyển từ có người
  sang không còn ai thì thành `VACANT`; `update` gửi `status = "OCCUPIED"` cho một căn
  trống vẫn ra `VACANT` (chứng minh cột không còn ghi được tự do).
- `ResidentServiceTest` bổ sung: mỗi thao tác ở bảng mục 3.2 phát đúng số `ApartmentEvent`,
  và **đổi mã căn hộ phát 2 sự kiện** — đây là nhánh dễ quên nhất.

---

## 4. Frontend

- `src/api/households.ts` mới, đúng khuôn `src/api/apartments.ts` (quy đổi hình dạng dữ
  liệu gói gọn trong file này).
- `HouseholdManagementPage.tsx`: bỏ `import { api } from '../mocks/api'`; thêm dropdown
  quan hệ cố định + ô đánh dấu chủ hộ; hiện lỗi 400/403 thật từ backend.
- Xóa `households`, `Household`, `HouseholdMember` và 4 hàm CRUD tương ứng khỏi `mocks/api.ts`.
- Form sửa căn hộ: bỏ dropdown 3 trạng thái, thay bằng công tắc "Đang bảo trì" kèm dòng
  giải thích rằng Có người ở / Trống do hệ thống tự tính từ danh bạ cư dân.
- Nhãn tiếng Việt cho mã quan hệ nằm **một chỗ duy nhất** ở frontend.

Lưu ý khi nối:

- `GET /households` đọc header `X-Roles` do gateway gắn → trang chỉ chạy qua cổng 8080;
  gọi thẳng 8082 sẽ 400 vì thiếu header.
- `Trang` dùng `items()`, không phải `noiDung()`, và nằm ở `common-web`.
- Bảng route trong skill nói `/households` là trang mock — phải cập nhật lại sau khi nối.

---

## 5. Ngoài phạm vi (ghi lại, không làm)

- **Gộp `resident` và `household_member`.** Hai danh sách người hiện rời nhau: một hộ khai
  3 nhân khẩu mà chưa ai vào danh bạ cư dân thì căn vẫn `VACANT`, và người ở thật phải
  nhập hai lần. Giữ nguyên cách tách; chỉ ghi rõ nghĩa từng bảng trên giao diện.
- **`HouseholdRepository.findAllWithMembers`** dùng `LEFT JOIN FETCH` kèm `Pageable` →
  Hibernate nạp toàn bộ hộ vào bộ nhớ rồi mới phân trang.
- `GET /apartments/{id}` và hồ sơ căn hộ đầy đủ (công nợ, phương tiện).
