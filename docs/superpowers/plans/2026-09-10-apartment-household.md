# Apartment — nối hộ gia đình vào backend thật & chấm dứt trạng thái căn hộ lệch

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Trang hộ gia đình chạy trên backend thật với chủ hộ là một cờ chứ không phải một chuỗi, và trạng thái căn hộ chỉ có duy nhất một nơi được ghi.

**Architecture:** `household_member` tách vai trò (`is_head`) khỏi quan hệ (`relation`), partial unique index ép mỗi hộ nhiều nhất một chủ hộ; `household.head_name` bị bỏ và suy ra khi đọc. Bên căn hộ, `ApartmentService.dongBoTrangThai()` trở thành nơi duy nhất ghi cột `status` và phát `apartment.events`, `ResidentService` gọi nó ở mọi thao tác làm số cư dân đổi.

**Tech Stack:** Spring Boot 3.5 / JDK 21, PostgreSQL 17, Flyway, JUnit 5 + Mockito + AssertJ, React 19 + Vite + TypeScript.

**Spec:** `docs/superpowers/specs/2026-09-10-apartment-household-design.md`

## Global Constraints

- Code và comment backend viết **tiếng Việt không dấu**, đúng phong cách file xung quanh. Giao diện frontend viết **tiếng Việt có dấu**.
- Tập quan hệ hợp lệ, dùng y hệt ở cả hai đầu: `SPOUSE, CHILD, PARENT, SIBLING, GRANDPARENT, GRANDCHILD, RELATIVE, TENANT, OTHER`.
- Chủ hộ có `relation = NULL`; không phải chủ hộ thì `relation` bắt buộc có.
- `Trang` nằm ở `common-web` và dùng `items()`, **không phải** `noiDung()`.
- Lệnh test chạy từ thư mục `backend/`. Nhiều lớp thì ngăn bằng **dấu phẩy**, không phải dấu `+`: `./mvnw -pl residence-service test -Dtest=A,B`
- Test chạm DB dùng `@DataJpaTest` + `@AutoConfigureTestDatabase(Replace.NONE)`, đọc env `TEST_DB_URL` / `TEST_DB_USER` / `TEST_DB_PASSWORD`, mặc định local là `jdbc:postgresql://localhost:55432/srp` + `residence_user` / `residence_dev`.
- `frontend/` là **repo git riêng** — commit tách khỏi repo gốc.
- Chỉ `git add` đúng những file mình sửa. `docs/KLTN-*.docx` phải để nguyên trạng thái chưa theo dõi; `.claude/` không được commit.
- Mọi commit kết thúc bằng dòng `Co-Authored-By: Claude Opus 5 (1M context) <noreply@anthropic.com>`.

---

## File Structure

| File | Trách nhiệm |
|---|---|
| `V6__household_chu_ho.sql` | thêm `is_head`, chuyển dữ liệu quan hệ sang mã, bỏ `head_name` |
| `V7__household_mot_chu_ho.sql` | partial unique index — chốt "nhiều nhất một chủ hộ" ở tầng DB |
| `V8__dong_bo_trang_thai_can_ho.sql` | sửa một lần cột `apartment.status` đang cũ |
| `Household.java` / `HouseholdMember.java` | hình dạng entity |
| `HouseholdService.java` | luật chủ hộ + quan hệ, suy ra `headName` |
| `ApartmentService.java` | **nơi duy nhất** ghi `apartment.status` và phát sự kiện |
| `ApartmentEvent.java` | nhận trạng thái truyền vào, không tự đọc cột |
| `ResidentService.java` | gọi `dongBoTrangThai` ở 4 đường |
| `frontend/src/api/households.ts` | quy đổi hình dạng dữ liệu hộ gia đình, nhãn quan hệ |
| `frontend/src/pages/HouseholdManagementPage.tsx` | bỏ mock, đánh dấu chủ hộ thay vì gõ tên |
| `frontend/src/pages/ApartmentManagementPage.tsx` | công tắc bảo trì thay dropdown 3 trạng thái |

---

### Task 1: Migration V6 + hình dạng entity

**Files:**
- Create: `backend/residence-service/src/main/resources/db/migration/V6__household_chu_ho.sql`
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/Household.java`
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/HouseholdMember.java`
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/HouseholdService.java` (chỉ để biên dịch được)

**Interfaces:**
- Produces: `new Household(String apartmentCode, LocalDate moveInDate, String status)` — **bỏ** tham số `headName`.
- Produces: `new HouseholdMember(String fullName, boolean isHead, String relation, LocalDate dob, String phone, String job)`; `member.isHead()`, `member.getRelation()` có thể null.

- [ ] **Step 1: Viết migration V6**

```sql
-- backend/residence-service/src/main/resources/db/migration/V6__household_chu_ho.sql
-- =============================================================================
-- Tach VAI TRO (chu ho) khoi QUAN HE (quan he VOI chu ho).
--
-- Truoc day chu ho duoc nhan dien bang cach so khop dung chuoi 'Chủ hộ' co dau —
-- go thieu dau la vo. Va 'Chủ hộ' von khong phai mot quan he: khong ai co quan he
-- voi chinh minh. Nay chu ho la mot co, con relation chi con nghia "quan he VOI chu ho".
-- =============================================================================

ALTER TABLE household_member ADD COLUMN is_head BOOLEAN NOT NULL DEFAULT false;
UPDATE household_member SET is_head = true WHERE relation = 'Chủ hộ';

ALTER TABLE household_member ALTER COLUMN relation DROP NOT NULL;
UPDATE household_member SET relation = NULL WHERE is_head;
UPDATE household_member SET relation = CASE relation
        WHEN 'Vợ'    THEN 'SPOUSE'
        WHEN 'Chồng' THEN 'SPOUSE'
        WHEN 'Con'   THEN 'CHILD'
        WHEN 'Bố'    THEN 'PARENT'
        WHEN 'Mẹ'    THEN 'PARENT'
        WHEN 'Bố/Mẹ' THEN 'PARENT'
        ELSE 'OTHER'
    END
    WHERE NOT is_head;

ALTER TABLE household_member ADD CONSTRAINT household_member_quan_he_hop_le
    CHECK (relation IS NULL OR relation IN
        ('SPOUSE', 'CHILD', 'PARENT', 'SIBLING', 'GRANDPARENT', 'GRANDCHILD', 'RELATIVE', 'TENANT', 'OTHER'));

-- Chu ho thi khong co quan he; khong phai chu ho thi bat buoc co.
ALTER TABLE household_member ADD CONSTRAINT household_member_vai_tro_quan_he
    CHECK (is_head <> (relation IS NOT NULL));

-- head_name suy ra tu thanh vien is_head. Luu lap thi se co ngay doi ten thanh vien
-- ma quen cot nay — cung ly do danh sach nguoi o cua can ho khong duoc luu lap.
ALTER TABLE household DROP COLUMN head_name;
```

- [ ] **Step 2: Sửa `HouseholdMember`**

Thêm trường `is_head`, bỏ `nullable = false` khỏi `relation`, đổi constructor:

```java
    @Column(name = "is_head", nullable = false)
    private boolean head;

    @Column
    private String relation;
```

```java
    public HouseholdMember(String fullName, boolean head, String relation, LocalDate dob, String phone, String job) {
        this.id = UUID.randomUUID();
        this.fullName = fullName;
        this.head = head;
        this.relation = relation;
        this.dob = dob;
        this.phone = phone;
        this.job = job;
    }

    public boolean isHead() { return head; }
```

Thêm `void setHead(boolean head) { this.head = head; }` cạnh các setter sẵn có.

- [ ] **Step 3: Sửa `Household`**

Bỏ trường `headName`, getter `getHeadName()` và setter `setHeadName(...)`. Constructor thành:

```java
    public Household(String apartmentCode, LocalDate moveInDate, String status) {
        this.id = UUID.randomUUID();
        this.apartmentCode = apartmentCode;
        this.moveInDate = moveInDate;
        this.status = status;
    }
```

- [ ] **Step 4: Vá `HouseholdService` cho biên dịch được**

Chỉ làm tối thiểu để `mvn compile` xanh — luật chủ hộ thật để Task 2 làm:
- `create`: `new Household(req.apartment(), req.moveInDate(), req.status())`, và `new HouseholdMember(dto.name(), false, dto.relation(), dto.dob(), dto.phone(), dto.job())`.
- Bỏ dòng `h.setHeadName(headName)` trong `update`.
- `toResponse`: tạm truyền `""` vào chỗ `headName`.

- [ ] **Step 5: Biên dịch**

Chạy: `cd backend && ./mvnw -pl residence-service -q compile`
Kỳ vọng: không lỗi.

- [ ] **Step 6: Commit**

```bash
git add backend/residence-service/src/main/resources/db/migration/V6__household_chu_ho.sql \
        backend/residence-service/src/main/java/vn/edu/srp/residence/Household.java \
        backend/residence-service/src/main/java/vn/edu/srp/residence/HouseholdMember.java \
        backend/residence-service/src/main/java/vn/edu/srp/residence/HouseholdService.java
git commit -m "refactor:[BE][Residence] Chu ho thanh co is_head, quan he thanh ma, bo cot head_name

Co-Authored-By: Claude Opus 5 (1M context) <noreply@anthropic.com>"
```

---

### Task 2: Chốt "nhiều nhất một chủ hộ" ở tầng DB

Task này cố tình đi **đỏ trước**: viết test khi chưa có index để thấy DB nhận hai chủ hộ, rồi mới thêm index. Nếu viết index trước thì test xanh ngay và không chứng minh được index làm việc gì.

**Files:**
- Create: `backend/residence-service/src/test/java/vn/edu/srp/residence/HouseholdPersistenceTest.java`
- Create: `backend/residence-service/src/main/resources/db/migration/V7__household_mot_chu_ho.sql`
- Modify: `.github/workflows/ci.yml` (chỉ phần chú thích)

**Interfaces:**
- Consumes: `Household`, `HouseholdMember` từ Task 1.

- [ ] **Step 1: Ghim pool kết nối — KHÔNG tạo `src/test/resources/application.yml`**

Cần ghim pool nhỏ vì Spring TestContext giữ mọi context đã nạp cùng nguyên pool Hikari của nó cho tới hết lần chạy, mặc định 10 kết nối mở sẵn mỗi context sẽ chạm trần `max_connections`.

**Đừng làm theo cách của `billing-service`** (một `src/test/resources/application.yml` dùng chung). File đó **che khuất** `src/main/resources/application.yml` — Maven đặt `target/test-classes` trước `target/classes`, và Spring Boot chỉ nạp `classpath:/application.yml` **đầu tiên** nó thấy. Toàn bộ cấu hình chính biến mất khỏi mọi test của module, trong đó có `spring.mvc.problemdetails.enabled: true` mà `ResidentControllerTest` phụ thuộc — chính `ResidentControllerTest` đã có Javadoc cảnh báo đúng cái bẫy này.

Module này chỉ có **một** lớp test chạm DB, nên file dùng chung không được lợi gì mà lại xóa sạch cấu hình. Đặt thẳng vào `@DynamicPropertySource` của `HouseholdPersistenceTest` ở Step 2:

```java
        // Ghim pool nho: Spring TestContext giu moi context da nap (va nguyen pool Hikari
        // cua no) cho den het lan chay, mac dinh 10 ket noi mo san moi context. DB dev chi
        // co max_connections=100.
        //
        // KHONG dat vao src/test/resources/application.yml: file do che khuat
        // src/main/resources/application.yml (Maven dat test-classes truoc classes), lam
        // moi test trong module mat spring.mvc.problemdetails.enabled va het thay.
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "5");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
```

Nếu phải kiểm chứng một giả thuyết về file cấu hình test, **luôn `mvn clean` trước**: gỡ file khỏi `src/test/resources` mà không dọn thì bản đã sao chép vẫn nằm nguyên trong `target/test-classes` và cho kết quả sai.

- [ ] **Step 2: Viết test đỏ**

```java
package vn.edu.srp.residence;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Chot "moi ho nhieu nhat MOT chu ho" nam o tang DB, khong chi o tang service.
 *
 * <p>Luat o service van can (no cho ra loi tieng Viet tu te va bat ca truong hop
 * KHONG co chu ho nao — dieu partial unique index khong dien dat duoc). Nhung mot
 * client khac, mot script sua tay, hay mot dong code sau nay quen goi service deu
 * khong pha duoc rang buoc nay. Chay tren Postgres that (khong H2).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class HouseholdPersistenceTest {

    @DynamicPropertySource
    static void datasourceProps(DynamicPropertyRegistry registry) {
        String url = System.getenv().getOrDefault("TEST_DB_URL", "jdbc:postgresql://localhost:55432/srp");
        String user = System.getenv().getOrDefault("TEST_DB_USER", "residence_user");
        String pass = System.getenv().getOrDefault("TEST_DB_PASSWORD", "residence_dev");
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> user);
        registry.add("spring.datasource.password", () -> pass);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.schemas", () -> "residence");
        registry.add("spring.flyway.default-schema", () -> "residence");
        registry.add("spring.flyway.create-schemas", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> "residence");
    }

    @Autowired
    private HouseholdRepository households;

    @Test
    void haiChuHoTrongCungMotHoBiDbTuChoi() {
        Household h = new Household("A1-101", LocalDate.of(2023, 1, 15), "APPROVED");
        h.addMember(new HouseholdMember("Nguyen Van A", true, null, LocalDate.of(1985, 5, 12), null, null));
        h.addMember(new HouseholdMember("Tran Thi B", true, null, LocalDate.of(1987, 8, 22), null, null));

        assertThatThrownBy(() -> households.saveAndFlush(h))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void motChuHoVaMotThanhVienThiLuuDuoc() {
        Household h = new Household("A1-102", LocalDate.of(2023, 1, 15), "APPROVED");
        h.addMember(new HouseholdMember("Le Van C", true, null, LocalDate.of(1985, 5, 12), null, null));
        h.addMember(new HouseholdMember("Le Thi D", false, "SPOUSE", LocalDate.of(1987, 8, 22), null, null));

        households.saveAndFlush(h);
    }
}
```

- [ ] **Step 3: Chạy để thấy nó ĐỎ**

Chạy: `cd backend && ./mvnw -pl residence-service test -Dtest=HouseholdPersistenceTest`
Kỳ vọng: `haiChuHoTrongCungMotHoBiDbTuChoi` **FAIL** — không có ngoại lệ nào ném ra, vì chưa có gì cấm hai chủ hộ. `motChuHoVaMotThanhVienThiLuuDuoc` phải PASS.

Nếu cả hai cùng fail vì không kết nối được DB thì dựng hạ tầng trước: `.claude/skills/run-smart-apartment-platform/dev.sh up` rồi chạy lại.

- [ ] **Step 4: Thêm migration V7**

```sql
-- backend/residence-service/src/main/resources/db/migration/V7__household_mot_chu_ho.sql
-- Moi ho nhieu nhat MOT chu ho, chot o tang DB.
--
-- Cung thu thuat da dung cho payment_mot_don_cho_moi_hoa_don: partial unique index la
-- cach duy nhat dieu nay dung ke ca khi co hai request chay song song.
--
-- GIOI HAN: index chi chan duoc NHIEU HON MOT. Luat "phai co IT NHAT mot chu ho" khong
-- dien dat duoc bang constraint don gian nen van nam o HouseholdService.
CREATE UNIQUE INDEX household_mot_chu_ho ON household_member (household_id) WHERE is_head;
```

- [ ] **Step 5: Chạy lại để thấy nó XANH**

Chạy: `cd backend && ./mvnw -pl residence-service test -Dtest=HouseholdPersistenceTest`
Kỳ vọng: cả 2 test PASS.

Nếu Flyway báo lệch checksum vì V6 đã chạy trên DB dev từ Task 1, đó là bình thường — V7 là file mới nên không đụng checksum cũ. Chỉ khi phải **sửa** một migration đã chạy thì mới cần dựng lại schema.

- [ ] **Step 6: Cập nhật chú thích CI**

Trong `.github/workflows/ci.yml`, đoạn chú thích đang nói "Cac module con lai chi co unit/@WebMvcTest nen khong dung toi DB nay" — nay đã sai. Sửa thành:

```
  # residence-service co HouseholdPersistenceTest chot partial unique index
  # household_mot_chu_ho, cung dung service `postgres` va cac bien TEST_DB_* duoi day.
  # Cac module con lai chi co unit/@WebMvcTest nen khong dung toi DB nay.
```

Không cần đổi biến môi trường: `TEST_DB_USER: srp` trong CI là superuser của DB đó nên tạo được schema `residence`.

- [ ] **Step 7: Commit**

```bash
git add backend/residence-service/src/main/resources/db/migration/V7__household_mot_chu_ho.sql \
        backend/residence-service/src/test/resources/application.yml \
        backend/residence-service/src/test/java/vn/edu/srp/residence/HouseholdPersistenceTest.java \
        .github/workflows/ci.yml
git commit -m "test:[BE][Residence] Chot moi ho nhieu nhat mot chu ho bang partial unique index

Co-Authored-By: Claude Opus 5 (1M context) <noreply@anthropic.com>"
```

---

### Task 3: `HouseholdService` — luật chủ hộ theo cờ, `headName` suy ra

**Files:**
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/dto/HouseholdMemberDto.java`
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/HouseholdService.java`
- Test: `backend/residence-service/src/test/java/vn/edu/srp/residence/HouseholdServiceTest.java` (tạo mới — hiện **không có test nào** cho service này)

**Interfaces:**
- Produces: `HouseholdMemberDto(String id, String name, boolean isHead, String relation, LocalDate dob, String phone, String job)`
- Produces: `HouseholdResponse.headName` suy ra từ thành viên `isHead` (chữ ký record giữ nguyên).

- [ ] **Step 1: Viết test đỏ**

```java
package vn.edu.srp.residence;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import vn.edu.srp.residence.dto.CreateHouseholdRequest;
import vn.edu.srp.residence.dto.HouseholdMemberDto;
import vn.edu.srp.residence.dto.HouseholdResponse;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * Kiem thu nghiep vu ho gia dinh.
 *
 * <p>Trong tam: chu ho la mot CO chu khong phai mot chuoi, va {@code headName} tra ve
 * duoc SUY RA tu thanh vien do — khong con cot luu lap de lech.
 */
@ExtendWith(MockitoExtension.class)
class HouseholdServiceTest {

    @Mock HouseholdRepository households;
    @Mock ApartmentRepository apartments;
    @InjectMocks HouseholdService householdService;

    private static HouseholdMemberDto chuHo(String ten) {
        return new HouseholdMemberDto(null, ten, true, null, LocalDate.of(1985, 5, 12), null, null);
    }

    private static HouseholdMemberDto thanhVien(String ten, String quanHe) {
        return new HouseholdMemberDto(null, ten, false, quanHe, LocalDate.of(1987, 8, 22), null, null);
    }

    private static CreateHouseholdRequest yeuCau(HouseholdMemberDto... members) {
        return new CreateHouseholdRequest("A1-101", LocalDate.of(2023, 1, 15), "APPROVED", List.of(members));
    }

    private void canHoTonTaiVaTrong() {
        lenient().when(apartments.existsByCode(any())).thenReturn(true);
        lenient().when(households.existsActiveHousehold(any(), any(), any())).thenReturn(false);
        lenient().when(households.save(any(Household.class))).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void headNameSuyRaTuThanhVienDuocDanhDauChuHo() {
        canHoTonTaiVaTrong();

        HouseholdResponse r = householdService.create(
                yeuCau(thanhVien("Tran Thi B", "SPOUSE"), chuHo("Nguyen Van A")));

        // Chu ho dung o VI TRI THU HAI trong danh sach — neu code lay phan tu dau tien
        // thay vi tim theo co thi test nay do.
        assertThat(r.headName()).isEqualTo("Nguyen Van A");
    }

    @Test
    void khongCoChuHoThiTuChoi() {
        canHoTonTaiVaTrong();

        assertThatThrownBy(() -> householdService.create(yeuCau(thanhVien("Tran Thi B", "SPOUSE"))))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("chu ho");
    }

    @Test
    void haiChuHoThiTuChoi() {
        canHoTonTaiVaTrong();

        assertThatThrownBy(() -> householdService.create(yeuCau(chuHo("Nguyen Van A"), chuHo("Tran Thi B"))))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("1 chu ho");
    }

    @Test
    void quanHeLaBiTuChoiTruocKhiChamDb() {
        canHoTonTaiVaTrong();

        assertThatThrownBy(() -> householdService.create(yeuCau(chuHo("Nguyen Van A"), thanhVien("Tran Thi B", "BAN_THAN"))))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void chuHoMaCoQuanHeThiTuChoi() {
        canHoTonTaiVaTrong();
        HouseholdMemberDto chuHoCoQuanHe =
                new HouseholdMemberDto(null, "Nguyen Van A", true, "SPOUSE", LocalDate.of(1985, 5, 12), null, null);

        assertThatThrownBy(() -> householdService.create(yeuCau(chuHoCoQuanHe)))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void thanhVienThuongThieuQuanHeThiTuChoi() {
        canHoTonTaiVaTrong();
        HouseholdMemberDto thieu =
                new HouseholdMemberDto(null, "Tran Thi B", false, null, LocalDate.of(1987, 8, 22), null, null);

        assertThatThrownBy(() -> householdService.create(yeuCau(chuHo("Nguyen Van A"), thieu)))
                .isInstanceOf(ApiException.class);
    }
}
```

Nếu `ApiException` không có `getStatus()` thì đọc lại lớp đó và dùng đúng tên phương thức sẵn có; đừng thêm getter mới.

- [ ] **Step 2: Chạy để thấy nó ĐỎ**

Chạy: `cd backend && ./mvnw -pl residence-service test -Dtest=HouseholdServiceTest`
Kỳ vọng: không biên dịch được — `HouseholdMemberDto` chưa có tham số `isHead`.

- [ ] **Step 3: Thêm `isHead` vào DTO**

```java
package vn.edu.srp.residence.dto;

import java.time.LocalDate;

/**
 * Mot thanh vien ho gia dinh.
 *
 * <p>{@code isHead} va {@code relation} loai tru nhau: chu ho khong co quan he (khong ai
 * co quan he voi chinh minh), thanh vien con lai bat buoc co. DB chot bang constraint
 * household_member_vai_tro_quan_he.
 */
public record HouseholdMemberDto(
    String id,
    String name,
    boolean isHead,
    String relation,
    LocalDate dob,
    String phone,
    String job
) {}
```

- [ ] **Step 4: Viết luật chủ hộ trong `HouseholdService`**

Bỏ hẳn `timTenChuHo`. Thêm hằng số và hai hàm kiểm:

```java
    private static final Set<String> QUAN_HE_HOP_LE = Set.of(
            "SPOUSE", "CHILD", "PARENT", "SIBLING", "GRANDPARENT", "GRANDCHILD", "RELATIVE", "TENANT", "OTHER");

    /**
     * Kiem tra ca danh sach thanh vien va tra ve chinh chu ho.
     *
     * <p>Truoc day chu ho duoc tim bang cach so khop dung chuoi "Chủ hộ" co dau. Nay la mot
     * co, nen go thieu dau hay doi nhan hien thi o frontend deu khong pha duoc gi.
     */
    private static HouseholdMemberDto kiemTraChuHo(List<HouseholdMemberDto> members) {
        if (members == null || members.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ho gia dinh phai co it nhat mot thanh vien");
        }
        for (HouseholdMemberDto m : members) {
            if (m.isHead() && m.relation() != null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "chu ho khong co quan he voi chinh minh");
            }
            if (!m.isHead() && m.relation() == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "thieu quan he cua thanh vien " + m.name());
            }
            if (m.relation() != null && !QUAN_HE_HOP_LE.contains(m.relation())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "quan he khong hop le: " + m.relation());
            }
        }
        List<HouseholdMemberDto> chuHo = members.stream().filter(HouseholdMemberDto::isHead).toList();
        if (chuHo.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "phai co dung 1 chu ho");
        }
        if (chuHo.size() > 1) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "chi duoc phep co 1 chu ho");
        }
        return chuHo.get(0);
    }
```

`create` bỏ dòng lấy `headName`, chỉ gọi `kiemTraChuHo(req.members())` để kiểm rồi dựng entity:

```java
        kiemTraChuHo(req.members());
        Household h = new Household(req.apartment(), req.moveInDate(), req.status());
        for (HouseholdMemberDto dto : req.members()) {
            h.addMember(new HouseholdMember(dto.name(), dto.isHead(), dto.relation(), dto.dob(), dto.phone(), dto.job()));
        }
```

Chú ý: `req.members()` nay là bắt buộc (`kiemTraChuHo` ném lỗi khi null), nên bỏ nhánh `if (req.members() != null)` trong `create`. Trong `update` thì `members` vẫn có thể null (nghĩa là không đổi danh sách) — giữ nguyên nhánh đó, chỉ đổi phần thân thành gọi `kiemTraChuHo` rồi dựng lại thành viên như trên, bỏ `h.setHeadName(...)`.

`toResponse` suy ra `headName`:

```java
    private static HouseholdResponse toResponse(Household h) {
        List<HouseholdMemberDto> memberDtos = h.getMembers().stream()
                .map(m -> new HouseholdMemberDto(m.getId().toString(), m.getFullName(), m.isHead(),
                        m.getRelation(), m.getDob(), m.getPhone(), m.getJob()))
                .toList();
        // Suy ra thay vi doc cot: doi ten chu ho o bang thanh vien la response doi theo ngay.
        String headName = h.getMembers().stream()
                .filter(HouseholdMember::isHead)
                .map(HouseholdMember::getFullName)
                .findFirst()
                .orElse("");
        return new HouseholdResponse(h.getId(), h.getApartmentCode(), headName,
                h.getMoveInDate(), h.getStatus(), memberDtos);
    }
```

- [ ] **Step 5: Chạy để thấy nó XANH**

Chạy: `cd backend && ./mvnw -pl residence-service test -Dtest=HouseholdServiceTest`
Kỳ vọng: 6/6 PASS.

- [ ] **Step 6: Commit**

```bash
git add backend/residence-service/src/main/java/vn/edu/srp/residence/dto/HouseholdMemberDto.java \
        backend/residence-service/src/main/java/vn/edu/srp/residence/HouseholdService.java \
        backend/residence-service/src/test/java/vn/edu/srp/residence/HouseholdServiceTest.java
git commit -m "feat:[BE][Residence] Chu ho theo co is_head, headName suy ra, kiem quan he truoc khi cham DB

Co-Authored-By: Claude Opus 5 (1M context) <noreply@anthropic.com>"
```

---

### Task 4: `ApartmentService.dongBoTrangThai` — một nơi duy nhất ghi trạng thái

**Files:**
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/ApartmentRepository.java`
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/ResidentRepository.java`
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/ApartmentEvent.java`
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/ApartmentService.java`
- Test: `backend/residence-service/src/test/java/vn/edu/srp/residence/ApartmentServiceTest.java`

**Interfaces:**
- Produces: `ApartmentService.dongBoTrangThai(String maCanHo)` — Task 5 gọi.
- Produces: `ApartmentEvent.daTao(Apartment, String trangThai)`, `daCapNhat(Apartment, String trangThai)`, `daXoa(Apartment, String trangThai)`.
- Produces: `ApartmentRepository.findByCode(String): Optional<Apartment>`, `ResidentRepository.countByApartmentCodeAndStatus(String, String): long`.

- [ ] **Step 1: Viết test đỏ**

Thêm vào `ApartmentServiceTest` (giữ nguyên phần đã có):

```java
    @Nested
    @DisplayName("dongBoTrangThai")
    class DongBoTrangThai {

        @Test
        void khongConAiOThiThanhVacantVaPhatSuKien() {
            when(apartments.findByCode("A1-101")).thenReturn(Optional.of(a1101));
            when(residents.countByApartmentCodeAndStatus("A1-101", "ACTIVE")).thenReturn(0L);

            apartmentService.dongBoTrangThai("A1-101");

            assertThat(a1101.getStatus()).isEqualTo("VACANT");
            ArgumentCaptor<ApartmentEvent> bat = ArgumentCaptor.forClass(ApartmentEvent.class);
            verify(outbox).record(bat.capture());
            assertThat(bat.getValue().eventType()).isEqualTo("apartment.updated");
            // TomTat la record nen toString() co ca gia tri cac truong — du de chung minh
            // su kien mang trang thai MOI chu khong phai gia tri cu con nam trong cot.
            assertThat(bat.getValue().data().toString()).contains("VACANT");
        }

        @Test
        void dangBaoTriThiKhongBiDeLen() {
            Apartment baoTri = new Apartment("A1-102", "A1", (short) 1, new BigDecimal("65.0"),
                    (short) 2, (short) 1, "MAINTENANCE", 3_500_000L, null);
            when(apartments.findByCode("A1-102")).thenReturn(Optional.of(baoTri));

            apartmentService.dongBoTrangThai("A1-102");

            assertThat(baoTri.getStatus()).isEqualTo("MAINTENANCE");
            // Trang thai khong doi thi khong duoc phat su kien thua.
            verify(outbox, never()).record(any());
        }

        @Test
        void trangThaiKhongDoiThiKhongPhatSuKien() {
            when(apartments.findByCode("A1-101")).thenReturn(Optional.of(a1101));
            when(residents.countByApartmentCodeAndStatus("A1-101", "ACTIVE")).thenReturn(2L);

            apartmentService.dongBoTrangThai("A1-101");   // a1101 von da la OCCUPIED

            verify(outbox, never()).record(any());
        }

        @Test
        void maCanHoKhongConTrongDanhMucThiBoQua() {
            when(apartments.findByCode("XX-999")).thenReturn(Optional.empty());

            apartmentService.dongBoTrangThai("XX-999");

            verify(outbox, never()).record(any());
        }
    }

    @Test
    void updateGuiStatusOccupiedLenCanTrongVanRaVacant() {
        // Cot status nay chi con mang nghia BAT/TAT bao tri. Gui OCCUPIED cho mot can
        // khong co cu dan nao thi ket qua van phai la VACANT — cot khong ghi tu do duoc nua.
        when(apartments.findById(any())).thenReturn(Optional.of(a1101));
        when(residents.findAllByStatus("ACTIVE")).thenReturn(List.of());

        var r = apartmentService.update(UUID.randomUUID(),
                new UpdateApartmentRequest(null, null, null, null, null, "OCCUPIED", null, null));

        assertThat(r.status()).isEqualTo("VACANT");
    }
```

`UpdateApartmentRequest` có đúng 8 trường theo thứ tự `block, floor, areaSqm, bedrooms, bathrooms, status, monthlyFee, note` — lời gọi trên đã khớp.

- [ ] **Step 2: Chạy để thấy nó ĐỎ**

Chạy: `cd backend && ./mvnw -pl residence-service test -Dtest=ApartmentServiceTest`
Kỳ vọng: không biên dịch được — chưa có `dongBoTrangThai`, `findByCode`, `countByApartmentCodeAndStatus`.

- [ ] **Step 3: Thêm phương thức repository**

`ApartmentRepository`: `Optional<Apartment> findByCode(String code);` (thêm `import java.util.Optional;`)

`ResidentRepository`: `long countByApartmentCodeAndStatus(String apartmentCode, String status);`

- [ ] **Step 4: `ApartmentEvent` nhận trạng thái truyền vào**

```java
    public static ApartmentEvent daTao(Apartment a, String trangThai)     { return new ApartmentEvent(a.getId().toString(), "apartment.registered", tomTat(a, trangThai)); }
    public static ApartmentEvent daCapNhat(Apartment a, String trangThai) { return new ApartmentEvent(a.getId().toString(), "apartment.updated", tomTat(a, trangThai)); }
    public static ApartmentEvent daXoa(Apartment a, String trangThai)     { return new ApartmentEvent(a.getId().toString(), "apartment.deleted", tomTat(a, trangThai)); }

    /**
     * Chi gui truong consumer thuc su can, khong gui ca ban ghi (xem ResidentEvent).
     *
     * <p>Trang thai duoc TRUYEN VAO chu khong doc {@code a.getStatus()}: cot do tung bi
     * ghi tu do trong khi API tra ve gia tri suy ra, nen billing.apartment_read nhan phai
     * gia tri cu — va chinh no quyet dinh can nao duoc lap hoa don.
     */
    private static Object tomTat(Apartment a, String trangThai) {
        return new TomTat(a.getId().toString(), a.getCode(), trangThai, a.getMonthlyFee());
    }
```

- [ ] **Step 5: Gom luật trạng thái về một hàm trong `ApartmentService`**

Bỏ `trangThaiThuc(Apartment, List<String>)`, thay bằng:

```java
    /**
     * Luat trang thai, mot cho duy nhat.
     *
     * <p>Hai nguoi goi cap "co nguoi o" tu hai nguon khac nhau — {@code list()} da co san
     * danh sach nen dung {@code !nguoiO.isEmpty()}, {@code dongBoTrangThai} thi dem bang
     * mot cau COUNT. Neu tach thanh hai ham thi som muon cung lech nhau.
     */
    private static String tinhTrangThai(boolean baoTri, boolean coNguoiO) {
        if (baoTri) {
            return "MAINTENANCE";
        }
        return coNguoiO ? "OCCUPIED" : "VACANT";
    }

    private static boolean dangBaoTri(Apartment a) {
        return "MAINTENANCE".equals(a.getStatus());
    }

    /**
     * Tinh lai trang thai cua mot can ho roi ghi cot va phat su kien — NOI DUY NHAT
     * duoc ghi {@code apartment.status}.
     *
     * <p>Goi tu ResidentService moi khi so cu dan doi. Chay trong transaction cua thao tac
     * goi no, nen ban ghi outbox va thay doi du lieu cung song cung chet (Outbox Pattern).
     */
    @Transactional
    public void dongBoTrangThai(String maCanHo) {
        Apartment a = apartments.findByCode(maCanHo).orElse(null);
        if (a == null) {
            return;   // ma can ho khong con trong danh muc — khong co gi de dong bo
        }
        String moi = tinhTrangThai(dangBaoTri(a),
                residents.countByApartmentCodeAndStatus(maCanHo, "ACTIVE") > 0);
        if (moi.equals(a.getStatus())) {
            return;   // khong doi thi khong lam ban topic
        }
        a.setStatus(moi);
        outbox.record(ApartmentEvent.daCapNhat(a, moi));
    }
```

`create` và `update` đi cùng đường đó. Trong `create`:

```java
        boolean baoTri = "MAINTENANCE".equals(req.status());
        String trangThai = tinhTrangThai(baoTri, false);   // can vua tao thi chua ai o
        Apartment a = apartments.save(new Apartment(
                req.code(), req.block(), req.floor(), req.areaSqm(), req.bedrooms(),
                req.bathrooms(), trangThai, req.monthlyFee(), rongThanhNull(req.note())));
        outbox.record(ApartmentEvent.daTao(a, trangThai));
        return toResponse(a, List.of());
```

Trong `update`, thay khối `if (req.status() != null)` bằng:

```java
        // Tu nay `status` khong con la "dat trang thai" ma la Y DINH bat/tat bao tri:
        // gui MAINTENANCE la bat, gui OCCUPIED hay VACANT la tat. Gia tri that van do
        // tinhTrangThai quyet dinh.
        boolean baoTri = req.status() != null ? "MAINTENANCE".equals(req.status()) : dangBaoTri(a);
        if (req.status() != null) {
            kiemTraTrangThai(req.status());
        }
        List<String> nguoiO = nguoiDangO(a.getCode());
        String trangThai = tinhTrangThai(baoTri, !nguoiO.isEmpty());
        a.setStatus(trangThai);

        outbox.record(ApartmentEvent.daCapNhat(a, trangThai));
        return toResponse(a, nguoiO);
```

`delete` truyền trạng thái hiện tại: `outbox.record(ApartmentEvent.daXoa(a, a.getStatus()));`

`toResponse` và `list()` dùng chung hàm mới:

```java
    private static ApartmentResponse toResponse(Apartment a, List<String> nguoiO) {
        return new ApartmentResponse(a.getId(), a.getCode(), a.getBlock(), a.getFloor(),
                a.getAreaSqm(), a.getBedrooms(), a.getBathrooms(),
                tinhTrangThai(dangBaoTri(a), !nguoiO.isEmpty()),
                a.getMonthlyFee(), a.getNote(), nguoiO);
    }
```

- [ ] **Step 6: Chạy để thấy nó XANH**

Chạy: `cd backend && ./mvnw -pl residence-service test -Dtest=ApartmentServiceTest`
Kỳ vọng: toàn bộ PASS, gồm cả các test cũ.

- [ ] **Step 7: Commit**

```bash
git add backend/residence-service/src/main/java/vn/edu/srp/residence/ApartmentRepository.java \
        backend/residence-service/src/main/java/vn/edu/srp/residence/ResidentRepository.java \
        backend/residence-service/src/main/java/vn/edu/srp/residence/ApartmentEvent.java \
        backend/residence-service/src/main/java/vn/edu/srp/residence/ApartmentService.java \
        backend/residence-service/src/test/java/vn/edu/srp/residence/ApartmentServiceTest.java
git commit -m "fix:[BE][Residence] dongBoTrangThai la noi duy nhat ghi apartment.status, su kien het gui gia tri cu

Co-Authored-By: Claude Opus 5 (1M context) <noreply@anthropic.com>"
```

---

### Task 5: `ResidentService` gọi `dongBoTrangThai` ở cả 4 đường

Đây là task khiến việc sửa trở nên có nghĩa: nếu thiếu nó thì `billing.apartment_read` vẫn đứng yên cho tới khi có người vào sửa căn hộ.

**Files:**
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/ResidentService.java`
- Test: `backend/residence-service/src/test/java/vn/edu/srp/residence/ResidentServiceTest.java`

**Interfaces:**
- Consumes: `ApartmentService.dongBoTrangThai(String)` từ Task 4.

- [ ] **Step 1: Viết test đỏ**

Thêm `@Mock ApartmentService apartmentService;` vào `ResidentServiceTest` rồi thêm:

```java
    @Nested
    @DisplayName("dong bo trang thai can ho")
    class DongBoCanHo {

        @Test
        void themCuDanThiDongBoDungCanDo() {
            when(residents.save(any(Resident.class))).thenAnswer(i -> i.getArgument(0));

            residentService.create(yeuCauTao("001111111111", "MALE", "ACTIVE"));

            verify(apartmentService).dongBoTrangThai("A1-101");
        }

        @Test
        void xoaCuDanThiDongBoCanCuaHo() {
            when(residents.findById(any())).thenReturn(Optional.of(hoa));

            residentService.delete(UUID.randomUUID());

            verify(apartmentService).dongBoTrangThai("A1-101");
        }

        @Test
        void chuyenDiThiDongBo() {
            when(residents.findById(any())).thenReturn(Optional.of(hoa));

            residentService.update(UUID.randomUUID(), yeuCauDoiTrangThai("MOVED_OUT"));

            verify(apartmentService).dongBoTrangThai("A1-101");
        }

        @Test
        void doiMaCanHoThiDongBoCaHaiCan() {
            // Nhanh de quen nhat: can cu co the thanh VACANT va can moi thanh OCCUPIED.
            // Chi dong bo mot ben la de lai mot can sai trang thai vinh vien.
            when(residents.findById(any())).thenReturn(Optional.of(hoa));

            residentService.update(UUID.randomUUID(), yeuCauDoiCanHo("A1-202"));

            verify(apartmentService).dongBoTrangThai("A1-101");
            verify(apartmentService).dongBoTrangThai("A1-202");
        }

        @Test
        void doiMoiSoDienThoaiThiKhongDongBo() {
            when(residents.findById(any())).thenReturn(Optional.of(hoa));

            residentService.update(UUID.randomUUID(), yeuCauDoiSoDienThoai("0909999999"));

            verify(apartmentService, never()).dongBoTrangThai(any());
        }
    }
```

`UpdateResidentRequest` có 9 trường theo thứ tự `fullName, block, apartmentCode, phone, email, gender, status, joinDate, avatarUrl`. Ba hàm dựng request:

```java
    private static UpdateResidentRequest yeuCauDoiTrangThai(String trangThai) {
        return new UpdateResidentRequest(null, null, null, null, null, null, trangThai, null, null);
    }

    private static UpdateResidentRequest yeuCauDoiCanHo(String maCanHo) {
        return new UpdateResidentRequest(null, null, maCanHo, null, null, null, null, null, null);
    }

    private static UpdateResidentRequest yeuCauDoiSoDienThoai(String soDienThoai) {
        return new UpdateResidentRequest(null, null, null, soDienThoai, null, null, null, null, null);
    }
```

Nếu trong lớp test đã có hàm dựng tương đương thì dùng lại, đừng viết trùng.

- [ ] **Step 2: Chạy để thấy nó ĐỎ**

Chạy: `cd backend && ./mvnw -pl residence-service test -Dtest=ResidentServiceTest`
Kỳ vọng: FAIL — `ResidentService` chưa gọi `dongBoTrangThai` lần nào.

- [ ] **Step 3: Nối `ApartmentService` vào `ResidentService`**

Thêm vào trường và constructor (không có vòng phụ thuộc: `ApartmentService` chỉ phụ thuộc repository, không phụ thuộc `ResidentService`):

```java
    private final ApartmentService apartmentService;

    ResidentService(ResidentRepository residents, ApartmentRepository apartments,
                    OutboxRecorder outbox, ApartmentService apartmentService) {
        this.residents = residents;
        this.apartments = apartments;
        this.outbox = outbox;
        this.apartmentService = apartmentService;
    }
```

Trong **`taoTuTaiKhoan`** (không phải `create` — `create(req)` chỉ gọi lại `taoTuTaiKhoan(req, null)`, đặt nhầm chỗ thì hồ sơ cư dân do identity-service tự tạo sẽ không đồng bộ), sau `outbox.record(ResidentEvent.daTao(r));`:

```java
        // flush truoc khi dong bo: dongBoTrangThai dem cu dan bang mot cau COUNT, ban ghi
        // vua save phai xuong DB thi no moi dem duoc. Khong dua vao auto-flush cua Hibernate.
        residents.flush();
        apartmentService.dongBoTrangThai(r.getApartmentCode());
```

Trong `update`, ghi lại mã căn **trước** khi đổi rồi đồng bộ sau khi ghi sự kiện:

```java
        String canCu = r.getApartmentCode();          // TRUOC moi thay doi
        ...
        if (req.apartmentCode() != null) { ... }      // giu nguyen doan dang co
        ...
        residents.flush();
        if (!canCu.equals(r.getApartmentCode())) {
            apartmentService.dongBoTrangThai(canCu);              // can cu co the thanh VACANT
            apartmentService.dongBoTrangThai(r.getApartmentCode()); // can moi co the thanh OCCUPIED
        } else if (vuaChuyenDi || vuaQuayLai) {
            apartmentService.dongBoTrangThai(canCu);
        }
```

Trong `delete`, sau `residents.delete(r);`:

```java
        residents.flush();
        apartmentService.dongBoTrangThai(r.getApartmentCode());
```

- [ ] **Step 4: Chạy để thấy nó XANH**

Chạy: `cd backend && ./mvnw -pl residence-service test -Dtest=ResidentServiceTest`
Kỳ vọng: toàn bộ PASS.

- [ ] **Step 5: Thêm migration sửa dữ liệu cũ**

```sql
-- backend/residence-service/src/main/resources/db/migration/V8__dong_bo_trang_thai_can_ho.sql
-- Sua MOT LAN cot apartment.status cho khop voi thuc te.
--
-- Tu nay chi ApartmentService.dongBoTrangThai duoc ghi cot nay, nhung du lieu co san tu
-- truoc do da lech (cot nhap tay, danh sach nguoi o suy ra, khong gi buoc chung khop).
UPDATE apartment a SET status = CASE
        WHEN a.status = 'MAINTENANCE' THEN 'MAINTENANCE'
        WHEN EXISTS (SELECT 1 FROM resident r WHERE r.apartment_code = a.code AND r.status = 'ACTIVE')
            THEN 'OCCUPIED'
        ELSE 'VACANT'
    END;
```

Ghi rõ giới hạn trong chú thích commit: migration này sửa cột ở `residence`, **không** sửa được `billing.apartment_read` (khác service, chỉ Kafka cập nhật). Bản đọc bên billing sẽ đúng dần khi từng căn có thay đổi tiếp theo.

- [ ] **Step 6: Chạy toàn bộ test residence**

Chạy: `cd backend && ./mvnw -pl residence-service test`
Kỳ vọng: toàn bộ PASS.

- [ ] **Step 7: Commit**

```bash
git add backend/residence-service/src/main/java/vn/edu/srp/residence/ResidentService.java \
        backend/residence-service/src/test/java/vn/edu/srp/residence/ResidentServiceTest.java \
        backend/residence-service/src/main/resources/db/migration/V8__dong_bo_trang_thai_can_ho.sql
git commit -m "fix:[BE][Residence] Moi thay doi cu dan deu dong bo trang thai can ho, doi ma can dong bo ca hai

Co-Authored-By: Claude Opus 5 (1M context) <noreply@anthropic.com>"
```

---

### Task 6: Frontend — `api/households.ts` và bỏ mock

**Files (repo `frontend/`):**
- Create: `src/api/households.ts`
- Modify: `src/pages/HouseholdManagementPage.tsx`
- Modify: `src/mocks/api.ts`

**Interfaces:**
- Consumes: `GET/POST/PATCH/DELETE /residence/households` với `HouseholdMemberDto` đã có `isHead` (Task 3).

- [ ] **Step 1: Viết `src/api/households.ts`**

```ts
import { apiFetch } from './client';
import { tatCaTrang, type Trang } from './trang';

/**
 * Nhãn tiếng Việt của mã quan hệ — MỘT chỗ duy nhất.
 *
 * Backend lưu mã (`SPOUSE`…) chứ không lưu chữ tiếng Việt, nên đổi nhãn hiển thị ở đây
 * không đụng gì tới dữ liệu. Trước đây quan hệ là chuỗi tiếng Việt có dấu lưu thẳng
 * xuống DB và "chủ hộ" được nhận ra bằng cách so khớp đúng chuỗi đó.
 */
export const QUAN_HE = {
  SPOUSE: 'Vợ / Chồng',
  CHILD: 'Con',
  PARENT: 'Bố / Mẹ',
  SIBLING: 'Anh / Chị / Em',
  GRANDPARENT: 'Ông / Bà',
  GRANDCHILD: 'Cháu',
  RELATIVE: 'Họ hàng',
  TENANT: 'Người thuê',
  OTHER: 'Khác',
} as const;

export type MaQuanHe = keyof typeof QUAN_HE;

/** Nguyên văn `HouseholdMemberDto` của residence-service. */
interface HouseholdMemberResponse {
  id: string | null;
  name: string;
  isHead: boolean;
  relation: MaQuanHe | null;
  dob: string;
  phone: string | null;
  job: string | null;
}

interface HouseholdApiResponse {
  id: string;
  apartment: string;
  headName: string;
  moveInDate: string;
  status: 'APPROVED' | 'PENDING' | 'MOVED_OUT';
  members: HouseholdMemberResponse[];
}

export interface HouseholdMember {
  id: string;
  name: string;
  /** Chủ hộ không có quan hệ — không ai có quan hệ với chính mình. */
  isHead: boolean;
  relation: MaQuanHe | null;
  dob: string;
  phone?: string;
  job?: string;
}

export interface Household {
  id: string;
  apartment: string;
  /** CHỈ ĐỌC: backend suy ra từ thành viên được đánh dấu chủ hộ, gửi lên cũng bị bỏ qua. */
  headName: string;
  moveInDate: string;
  status: 'APPROVED' | 'PENDING' | 'MOVED_OUT';
  members: HouseholdMember[];
}

export type HouseholdInput = Omit<Household, 'id' | 'headName'>;

function toHousehold(h: HouseholdApiResponse): Household {
  return {
    id: h.id,
    apartment: h.apartment,
    headName: h.headName,
    moveInDate: h.moveInDate,
    status: h.status,
    members: h.members.map((m, i) => ({
      id: m.id ?? `m-${i}`,
      name: m.name,
      isHead: m.isHead,
      relation: m.relation,
      dob: m.dob,
      phone: m.phone ?? undefined,
      job: m.job ?? undefined,
    })),
  };
}

function toPayload(input: Partial<HouseholdInput>) {
  return {
    ...(input.apartment !== undefined && { apartment: input.apartment }),
    ...(input.moveInDate !== undefined && { moveInDate: input.moveInDate }),
    ...(input.status !== undefined && { status: input.status }),
    ...(input.members !== undefined && {
      // `id` do frontend sinh ra cho hàng mới (m-new-…) nên không gửi lên.
      members: input.members.map(m => ({
        name: m.name,
        isHead: m.isHead,
        relation: m.isHead ? null : m.relation,
        dob: m.dob,
        phone: m.phone || null,
        job: m.job || null,
      })),
    }),
  };
}

export const householdsApi = {
  list: async (): Promise<Household[]> =>
    tatCaTrang<HouseholdApiResponse>((page, size) =>
      apiFetch<Trang<HouseholdApiResponse>>(`/residence/households?page=${page}&size=${size}`),
    ).then(ds => ds.map(toHousehold)),

  create: async (input: HouseholdInput): Promise<Household> =>
    toHousehold(await apiFetch<HouseholdApiResponse>('/residence/households', {
      method: 'POST',
      body: toPayload(input),
    })),

  update: async (id: string, input: Partial<HouseholdInput>): Promise<Household> =>
    toHousehold(await apiFetch<HouseholdApiResponse>(`/residence/households/${id}`, {
      method: 'PATCH',
      body: toPayload(input),
    })),

  remove: (id: string): Promise<void> =>
    apiFetch<void>(`/residence/households/${id}`, { method: 'DELETE' }),
};
```

Trước khi viết, mở `src/api/apartments.ts` và `src/api/trang.ts` để dùng đúng chữ ký `tatCaTrang` và `apiFetch` đang có — đừng đoán.

- [ ] **Step 2: Nối trang vào API thật**

Trong `src/pages/HouseholdManagementPage.tsx`:

- Đổi `import { api, type Household, type HouseholdMember } from '../mocks/api';` thành
  `import { householdsApi, QUAN_HE, type Household, type HouseholdMember, type MaQuanHe } from '../api/households';`
- `api.getHouseholds()` → `householdsApi.list()`; `api.createHousehold(data)` → `householdsApi.create(data)`;
  `api.updateHousehold(hh!.id, data)` → `householdsApi.update(hh!.id, data)`;
  `api.deleteHousehold(hh.id)` → `householdsApi.remove(hh.id)`.
- **Bỏ ô nhập "Chủ hộ"** (khối `form-group` chứa `form.headName`) và bỏ `headName` khỏi `useState` của form. Backend suy ra tên chủ hộ từ thành viên được đánh dấu — để lại ô này thì người dùng gõ một đằng, hệ thống lưu một nẻo. Thay vào chỗ đó là thẻ chỉ đọc hiện tên chủ hộ đang chọn, hoặc để lưới còn 3 ô.
- Dropdown quan hệ: bỏ 6 `<option>` tiếng Việt cứng, sinh từ `QUAN_HE`:

```tsx
<select className="form-input" value={m.relation ?? ''} disabled={m.isHead}
        onChange={e => updateMember(m.id, 'relation', e.target.value as MaQuanHe)}>
  {Object.entries(QUAN_HE).map(([ma, nhan]) => (
    <option key={ma} value={ma}>{nhan}</option>
  ))}
</select>
```

- Thêm ô đánh dấu chủ hộ trên mỗi hàng thành viên. Đánh dấu một người thì **bỏ đánh dấu mọi người khác** ngay trong `onChange` — để hai người cùng được đánh dấu rồi mới báo lỗi khi lưu là bắt người dùng sửa mò:

```tsx
<label style={{ display: 'flex', alignItems: 'center', gap: '0.4rem', fontSize: '0.8rem' }}>
  <input type="radio" name="chu-ho" checked={m.isHead}
         onChange={() => setMembers(ds => ds.map(x =>
           x.id === m.id ? { ...x, isHead: true, relation: null }
                         : { ...x, isHead: false, relation: x.relation ?? 'OTHER' }))} />
  Chủ hộ
</label>
```

- Hàng thành viên mới (`addMember`) mặc định `{ isHead: false, relation: 'CHILD' }`; nếu danh sách đang rỗng thì người đầu tiên `isHead: true, relation: null`.
- Chỗ hiện quan hệ ở thẻ hộ gia đình (`<span>{m.relation}</span>`) đổi thành `{m.isHead ? 'Chủ hộ' : QUAN_HE[m.relation!]}`.
- Bọc mọi lời gọi API bằng `try/catch`, hiện lỗi thật lên màn hình theo đúng cách `ApartmentManagementPage` đang làm (`doiLoi` + dải lỗi đỏ). Hiện tại `load()` và `DeleteModal` không bắt lỗi nào — 403 sẽ thành màn hình trắng im lặng.

- [ ] **Step 3: Xóa mock hộ gia đình**

Trong `src/mocks/api.ts`: xóa `interface Household`, `interface HouseholdMember`, mảng `households`, và 4 hàm `getHouseholds` / `createHousehold` / `updateHousehold` / `deleteHousehold`. Giữ nguyên phần phương tiện và camera — chúng vẫn là mock thật sự.

- [ ] **Step 4: Kiểm tra biên dịch và lint**

Chạy: `cd frontend && npx tsc --noEmit && npm run lint`
Kỳ vọng: không lỗi. Nếu còn chỗ nào import `Household` từ `../mocks/api` thì `tsc` sẽ chỉ ra.

- [ ] **Step 5: Kiểm chứng bằng trình duyệt thật**

```bash
.claude/skills/run-smart-apartment-platform/dev.sh down
.claude/skills/run-smart-apartment-platform/dev.sh up --rebuild
node .claude/skills/run-smart-apartment-platform/ui.mjs /households
```

**Phải mở ảnh ra nhìn**, không chỉ đọc dòng text. Kỳ vọng: danh sách hộ gia đình lấy từ DB thật (ban đầu rỗng nếu chưa ai tạo — đó là kết quả ĐÚNG, khác hẳn 3 hộ mock cũ). Tạo thử một hộ rồi tải lại trang: dữ liệu phải còn.

Nhớ `down` trước: `up --rebuild` **không** khởi động lại tiến trình đang chạy, nó chỉ in "da chay (pid …)" rồi bỏ qua.

- [ ] **Step 6: Commit (repo `frontend/`)**

```bash
cd frontend
git add src/api/households.ts src/pages/HouseholdManagementPage.tsx src/mocks/api.ts
git commit -m "feat:[FE][Household] Noi trang ho gia dinh vao backend that, chu ho chon bang danh dau

Co-Authored-By: Claude Opus 5 (1M context) <noreply@anthropic.com>"
```

---

### Task 7: Frontend — công tắc bảo trì thay dropdown 3 trạng thái

**Files (repo `frontend/`):**
- Modify: `src/pages/ApartmentManagementPage.tsx`

- [ ] **Step 1: Thay ô chọn trạng thái trong `ApartmentFormModal`**

Dropdown 3 giá trị đang nói dối: chọn "Có người ở" cho một căn không có cư dân nào thì lưu xong vẫn hiện "Trống", và không ai báo gì. Thay bằng công tắc + một dòng giải thích:

```tsx
<div className="form-group" style={{ gridColumn: '1 / -1' }}>
  <label style={{ display: 'flex', alignItems: 'center', gap: '0.5rem', cursor: 'pointer' }}>
    <input type="checkbox" checked={form.status === 'MAINTENANCE'}
           onChange={e => set('status', e.target.checked ? 'MAINTENANCE' : 'VACANT')} />
    <span className="form-label" style={{ marginBottom: 0 }}>Đang bảo trì</span>
  </label>
  <p style={{ fontSize: '0.75rem', color: 'var(--text-muted)', marginTop: '0.35rem' }}>
    Có người ở / Trống do hệ thống tự tính từ danh bạ cư dân, không đặt tay được.
  </p>
</div>
```

Giữ nguyên tên trường `status` trong state và payload — hợp đồng API không đổi, chỉ đổi nghĩa: `MAINTENANCE` là bật, `VACANT` là tắt.

- [ ] **Step 2: Kiểm tra biên dịch**

Chạy: `cd frontend && npx tsc --noEmit && npm run lint`
Kỳ vọng: không lỗi.

- [ ] **Step 3: Kiểm chứng bằng trình duyệt thật**

```bash
node .claude/skills/run-smart-apartment-platform/ui.mjs /apartments
```

Mở ảnh ra nhìn: lưới căn hộ vẫn đúng, mở form Sửa thấy công tắc thay cho dropdown. Kiểm ở cả hai giao diện sáng/tối nếu có thay đổi màu.

- [ ] **Step 4: Commit (repo `frontend/`)**

```bash
cd frontend
git add src/pages/ApartmentManagementPage.tsx
git commit -m "fix:[FE][Apartment] Form chi con cong tac bao tri, thoi cho chon trang thai khong co tac dung

Co-Authored-By: Claude Opus 5 (1M context) <noreply@anthropic.com>"
```

---

### Task 8: Chốt cả nhánh

- [ ] **Step 1: Chạy toàn bộ test backend**

Chạy: `cd backend && ./mvnw test`
Kỳ vọng: mọi module PASS **trừ** `identity-service/UserControllerTest` (7/7 lỗi `NoSuchBeanDefinitionException: entityManagerFactory`). Lỗi đó có sẵn trên `main` từ trước, không phải do nhánh này — xác nhận lại bằng `git stash` rồi chạy nếu nghi ngờ, đừng cố sửa.

- [ ] **Step 2: Smoke qua gateway**

```bash
.claude/skills/run-smart-apartment-platform/dev.sh down
.claude/skills/run-smart-apartment-platform/dev.sh up --rebuild
.claude/skills/run-smart-apartment-platform/smoke 2>/dev/null || .claude/skills/run-smart-apartment-platform/dev.sh smoke
```

Kỳ vọng: `SMOKE PASS`.

- [ ] **Step 3: Kiểm chứng chuỗi trạng thái đã liền**

Đây là điều cả nhánh này tồn tại để làm — phải chứng minh, không được suy đoán:

1. Chọn một căn đang `OCCUPIED`, xóa (hoặc chuyển đi) hết cư dân của nó.
2. Gọi lại `GET /residence/apartments` → căn đó phải là `VACANT`.
3. Truy vấn `residence.apartment` → **cột** `status` cũng phải là `VACANT` (trước đây cột này đứng yên).
4. Truy vấn `billing.apartment_read` → cũng `VACANT`, chứng minh sự kiện đã đi hết đường qua Kafka.

- [ ] **Step 4: Cập nhật bảng route trong skill**

`.claude/skills/run-smart-apartment-platform/SKILL.md` đang xếp `/households` vào nhóm "dữ liệu giả". Chuyển nó sang nhóm API thật. File này **không theo git** (đó là chủ ý của chủ repo) nên sửa xong không commit.

- [ ] **Step 5: Chốt nhánh**

Dùng skill `superpowers:finishing-a-development-branch`. Nhớ **hai** repo: repo gốc và `frontend/` đều có commit mới.
