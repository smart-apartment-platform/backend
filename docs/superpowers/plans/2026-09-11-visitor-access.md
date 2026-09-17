# Khách thăm & kiểm soát ra vào — giai đoạn 1

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Cư dân đăng ký khách và nhận mã QR, bảo vệ quét mã ở cổng, quản lý xem toàn bộ — và hai ô mock trên dashboard trở thành số thật.

**Architecture:** `residence-service` sở hữu *lượt thăm* (đăng ký, hủy); `access-service` sở hữu *sự kiện ra vào* và giữ bản sao cục bộ `visitor_read` dựng từ `visitor.events`. Cổng đối chiếu trên bản sao đó, không gọi đồng bộ sang dịch vụ khác. "Đã dùng mã" và "đang trong tòa" đều suy ra từ `access_event`, chốt bằng partial unique index.

**Tech Stack:** Spring Boot 3.5 / JDK 21, PostgreSQL 17, Kafka (Transactional Outbox), React 19 + Vite + TypeScript.

**Spec:** `docs/superpowers/specs/2026-09-11-visitor-access-design.md`

## Global Constraints

- Backend viết **tiếng Việt KHÔNG DẤU** trong code và comment; frontend viết **tiếng Việt CÓ DẤU**. Comment giải thích *tại sao*, không phải *cái gì*.
- Mã khách: **12 ký tự**, bảng chữ `ABCDEFGHJKMNPQRSTUVWXYZ23456789` (bỏ `0 O 1 I L`), sinh bằng `SecureRandom`. **Lưu trần**, hiển thị thành ba cụm bốn ký tự. Mọi đầu vào phải chuẩn hóa (bỏ khoảng trắng, bỏ gạch, chuyển hoa) trước khi tra.
- Thứ tự lý do từ chối, báo cái **đầu tiên gặp**: `thieu ma` → `khong tim thay ma` → `luot tham da bi huy` → `chua toi gio hen` → `ma da het han` → `ma da duoc su dung`.
- Mọi lần từ chối **đều ghi** một `access_event` với `ket_qua = TU_CHOI` và lý do.
- Trạng thái ở `residence.visitor` chỉ có `HIEU_LUC` / `DA_HUY`. `HET_HAN` suy ra từ `hieu_luc_den`, **không lưu**.
- `POST /visitors` rẽ theo `X-Roles`, **không** theo thân request: RESIDENT thì `apartmentCode` client gửi lên bị bỏ qua.
- Trong Maven, nhiều lớp test ngăn bằng **dấu phẩy**: `-Dtest=A,B`.
- **Đừng tạo `src/test/resources/application.yml`** ở bất kỳ module nào — nó che khuất `src/main/resources/application.yml` và tước cấu hình của mọi test trong module. Đặt cấu hình test vào `@DynamicPropertySource` của chính lớp test.
- Muốn kiểm chứng giả thuyết về tài nguyên test thì **luôn `mvn clean` trước** — bản đã sao chép trong `target/test-classes` sống sót qua việc xóa file nguồn.
- Thí nghiệm kiểu đột biến (tạm phá code cho test đỏ) **phải `git diff` trước khi commit** — đã từng để sót một dòng trả ngược đúng con bug đang sửa.
- `frontend/` là **repo git riêng** — commit tách khỏi repo gốc.
- Chỉ `git add` đúng file đã sửa. `docs/KLTN-Smart-Residence-Platform.docx` phải giữ nguyên **chưa theo dõi**; không commit `.claude/`.
- Mọi commit kết thúc bằng dòng `Co-Authored-By: Claude Opus 5 (1M context) <noreply@anthropic.com>`.

## Bối cảnh có sẵn — đọc trước khi bắt đầu

- `AccessServiceApplication` **đã nối đủ**: `scanBasePackages = "vn.edu.srp"`, `@EntityScan`, `@EnableJpaRepositories`, `@EnableScheduling`. Outbox chạy được ngay, không phải dựng.
- **CẢNH BÁO trong chính file đó**: `@EnableJpaRepositories("vn.edu.srp")` quét cả cây gói, nên **repository Mongo đầu tiên sẽ làm dịch vụ chết lúc khởi động**. Giai đoạn 1 không dùng Mongo — đừng thêm.
- `access-service` pom có sẵn web, validation, actuator, JPA, kafka, websocket, redis, mongodb, mail, flyway, postgresql, common-lib — nhưng **thiếu `common-web`** (nơi chứa `Trang` và `PhanTrang`).
- Khuôn để noi theo: `ResidentEvent.java` (phát sự kiện), `ApartmentEventListener.java` ở billing (consumer), `PaymentConcurrencyTest.java` ở billing (test hai luồng trên Postgres thật), `HouseholdPersistenceTest.java` ở residence (khuôn `@DataJpaTest` + `@DynamicPropertySource`).

---

## File Structure

| File | Trách nhiệm |
|---|---|
| `residence/.../V11__visitor.sql` | bảng lượt thăm |
| `residence/.../Visitor.java`, `VisitorRepository.java` | entity + truy vấn |
| `residence/.../VisitorService.java` | luật đăng ký, sinh mã, hủy; rẽ theo vai |
| `residence/.../VisitorEvent.java` | `visitor.invited`, `visitor.cancelled` |
| `residence/.../VisitorController.java` | `/visitors`, `/visitors/toi`, `/visitors/{id}/huy` |
| `access/.../V2__visitor_access.sql` | `visitor_read` + `access_event` |
| `access/.../V3__khach_vao_mot_lan.sql` | **hai partial unique index — chốt của cả tính năng** |
| `access/.../VisitorEventListener.java` | dựng `visitor_read` từ Kafka |
| `access/.../QuetService.java` | logic quét: đối chiếu, thứ tự từ chối, ghi sự kiện |
| `access/.../AccessController.java` | `/access/quet`, `/dang-trong-toa`, `/lich-su`, `/thong-ke` |
| `gateway/.../SecurityConfig.java` | mở `/residence/visitors` cho RESIDENT + SECURITY |
| `frontend/src/api/khach.ts` | quy đổi hình dạng dữ liệu khách |
| `frontend/src/pages/KhachCuaToiPage.tsx` | màn cư dân |
| `frontend/src/pages/CongPage.tsx` | màn bảo vệ |
| `frontend/src/pages/KhachManagementPage.tsx` | màn quản lý |

---

### Task 1: residence — bảng lượt thăm và luật đăng ký

**Files:**
- Create: `backend/residence-service/src/main/resources/db/migration/V11__visitor.sql`
- Create: `backend/residence-service/src/main/java/vn/edu/srp/residence/Visitor.java`
- Create: `.../VisitorRepository.java`, `.../VisitorService.java`, `.../VisitorEvent.java`, `.../VisitorController.java`
- Create: `.../dto/CreateVisitorRequest.java`, `.../dto/VisitorResponse.java`
- Test: `backend/residence-service/src/test/java/vn/edu/srp/residence/VisitorServiceTest.java`

**Interfaces:**
- Produces: `VisitorService.dangKy(CreateVisitorRequest, String vaiTro, UUID userId): VisitorResponse`
- Produces: `VisitorEvent.daMoi(Visitor)`, `VisitorEvent.daHuy(Visitor)` trên topic `Topics.VISITOR_EVENTS`
- Produces: payload sự kiện `{ ma, hoTen, apartmentCode, bienSoXe, hieuLucTu, hieuLucDen }` — Task 3 đọc đúng các tên này.
- Produces: `VisitorResponse(UUID id, String ma, String hoTen, String soDienThoai, String bienSoXe, String apartmentCode, String taoBoi, Instant hieuLucTu, Instant hieuLucDen, String trangThai, String ghiChu)` — Task 7 dựng kiểu TypeScript khớp đúng thứ tự và tên này.
- Produces: `VisitorService.huy(UUID id, String vaiTro, UUID userId)` — RESIDENT chỉ hủy được lượt của chính mình, MANAGER hủy được mọi lượt.

- [ ] **Step 1: Viết migration V11**

Chép nguyên khối SQL ở **spec mục 3.1**, không sửa gì.

- [ ] **Step 2: Viết test đỏ cho luật đăng ký**

Tạo `VisitorServiceTest` (Mockito thuần, khuôn như `HouseholdServiceTest`). Phải có đủ:

```java
    @Test
    void cuDanDangKyThiLayMaCanTuHoSo_khongLayTuThanRequest() {
        // Cu dan gui len apartmentCode cua CAN KHAC. Neu service tin than request thi
        // nguoi o A1-101 dang ky duoc khach vao B2-305 — gateway khong chan noi vi no
        // khong doc than request.
        when(residents.findByUserId(any())).thenReturn(Optional.of(cuDanA1101));

        VisitorResponse r = visitorService.dangKy(
                yeuCau("B2-305"), "RESIDENT", UUID.randomUUID());

        assertThat(r.apartmentCode()).isEqualTo("A1-101");
    }

    @Test
    void cuDanChuaGanHoSoThiTraLoiRoRang() {
        when(residents.findByUserId(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> visitorService.dangKy(yeuCau(null), "RESIDENT", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void baoVeDangKyThiBatBuocCoMaCan() {
        assertThatThrownBy(() -> visitorService.dangKy(yeuCau(null), "SECURITY", null))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void maSinhRaDung12KyTuVaKhongChuaKyTuDeNhamLan() {
        when(residents.findByUserId(any())).thenReturn(Optional.of(cuDanA1101));

        String ma = visitorService.dangKy(yeuCau(null), "RESIDENT", UUID.randomUUID()).ma();

        assertThat(ma).hasSize(12).matches("[ABCDEFGHJKMNPQRSTUVWXYZ23456789]+");
    }

    @Test
    void haiLanSinhMaKhongTrungNhau() {
        // Khong chung minh duoc tinh ngau nhien bang mot test, nhung bat duoc loi
        // "sinh ma tu mot seed co dinh" — loi da tung xay ra that trong cac codebase khac.
        when(residents.findByUserId(any())).thenReturn(Optional.of(cuDanA1101));
        var id = UUID.randomUUID();

        String a = visitorService.dangKy(yeuCau(null), "RESIDENT", id).ma();
        String b = visitorService.dangKy(yeuCau(null), "RESIDENT", id).ma();

        assertThat(a).isNotEqualTo(b);
    }

    @Test
    void huyLuotCuaNguoiKhacThiBiTuChoi() {
        // Hai cu dan khac nhau. Neu chi kiem "co phai RESIDENT khong" ma khong kiem
        // "co phai luot CUA MINH khong" thi bat ky cu dan nao cung huy duoc ma cua
        // nguoi khac — mot kieu pha hoai im lang, nan nhan chi biet khi bi chan o cong.
        UUID nguoiKhac = UUID.randomUUID();
        Visitor luot = luotCua(nguoiKhac);
        when(visitors.findById(any())).thenReturn(Optional.of(luot));
        when(residents.findByUserId(any())).thenReturn(Optional.of(cuDanA1101));

        assertThatThrownBy(() -> visitorService.huy(luot.getId(), "RESIDENT", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);

        assertThat(luot.getTrangThai()).isEqualTo("HIEU_LUC");
    }

    @Test
    void dangKyThiGhiSuKienVaoOutbox() {
        when(residents.findByUserId(any())).thenReturn(Optional.of(cuDanA1101));

        visitorService.dangKy(yeuCau(null), "RESIDENT", UUID.randomUUID());

        ArgumentCaptor<VisitorEvent> bat = ArgumentCaptor.forClass(VisitorEvent.class);
        verify(outbox).record(bat.capture());
        assertThat(bat.getValue().eventType()).isEqualTo("visitor.invited");
        assertThat(bat.getValue().topic()).isEqualTo(Topics.VISITOR_EVENTS);
        // Payload phai mang du sau truong Task 3 se doc — thieu mot truong la consumer
        // dung visitor_read sai ma khong ai biet cho toi luc bao ve quet.
        assertThat(bat.getValue().data().toString())
                .contains("A1-101").contains("hieuLucTu").contains("hieuLucDen");
    }
```

- [ ] **Step 3: Chạy để thấy ĐỎ**

`cd backend && ./mvnw -pl residence-service test -Dtest=VisitorServiceTest`
Kỳ vọng: không biên dịch được — chưa có `VisitorService`.

- [ ] **Step 4: Viết entity, repository, service, event, controller, DTO**

Điểm bắt buộc đúng:

```java
    private static final String BANG_CHU = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final SecureRandom NGAU_NHIEN = new SecureRandom();

    /**
     * Ma doan duoc la ma vao duoc toa nha — nen dung SecureRandom, khong phai Random.
     * Bang chu bo 0 O 1 I L: bao ve go tay tu man hinh dien thoai cua khach, nham mot
     * ky tu la khach bi chan oan ngay truoc mat.
     */
    private static String sinhMa() {
        StringBuilder sb = new StringBuilder(12);
        for (int i = 0; i < 12; i++) {
            sb.append(BANG_CHU.charAt(NGAU_NHIEN.nextInt(BANG_CHU.length())));
        }
        return sb.toString();
    }
```

`dangKy` rẽ theo vai đúng như spec mục 6.1. Vai lấy từ header `X-Roles` (xem `HouseholdController.list` để biết cách đọc và tách).

`VisitorEvent` theo đúng khuôn `ResidentEvent`: record ba trường `(aggregateId, eventType, data)`, `topic()` trả `Topics.VISITOR_EVENTS`, payload chỉ gồm sáu trường đã liệt kê ở Interfaces.

Trùng mã (xác suất ~0 nhưng vẫn có): bắt `DataIntegrityViolationException` trên `UNIQUE (ma)` rồi sinh lại, tối đa 3 lần. Không bắt thì cư dân nhận 500 vô cớ.

- [ ] **Step 5: Chạy để thấy XANH, rồi chạy cả module**

`./mvnw -pl residence-service test -Dtest=VisitorServiceTest` rồi `./mvnw -pl residence-service test`.
Kỳ vọng: toàn bộ PASS. Nền hiện tại là **77/77** — đừng để tụt.

- [ ] **Step 6: Commit**

```bash
git add backend/residence-service/src/main/resources/db/migration/V11__visitor.sql \
        backend/residence-service/src/main/java/vn/edu/srp/residence/Visitor*.java \
        backend/residence-service/src/main/java/vn/edu/srp/residence/dto/*Visitor*.java \
        backend/residence-service/src/test/java/vn/edu/srp/residence/VisitorServiceTest.java
git commit -m "feat:[BE][Residence] Luot tham khach: dang ky, sinh ma, huy, phat visitor.events

Co-Authored-By: Claude Opus 5 (1M context) <noreply@anthropic.com>"
```

---

### Task 2: access — khung dịch vụ và lược đồ

**Files:**
- Modify: `backend/access-service/pom.xml` (thêm `common-web`)
- Create: `backend/access-service/src/main/resources/db/migration/V2__visitor_access.sql`
- Create: `.../access/VisitorRead.java`, `.../access/AccessEvent.java`, hai repository
- Create: `.../access/ApiException.java`, `.../access/ApiExceptionHandler.java`
- Test: `.../access/AccessSchemaPersistenceTest.java`

**Interfaces:**
- Produces: `VisitorRead` (khóa chính `ma`), `AccessEvent`, `AccessEventRepository`, `VisitorReadRepository`.

- [ ] **Step 1: Thêm `common-web` vào pom**

`access-service` chưa có, mà `Trang`/`PhanTrang` nằm ở đó. Chép đúng khối `<dependency>` từ `backend/residence-service/pom.xml`.

- [ ] **Step 2: Viết migration V2**

Chép nguyên hai khối `CREATE TABLE` ở **spec mục 3.2**, không sửa.

- [ ] **Step 3: Viết test lược đồ**

`AccessSchemaPersistenceTest`, khuôn `@DataJpaTest` + `@AutoConfigureTestDatabase(Replace.NONE)` + `@DynamicPropertySource` giống `HouseholdPersistenceTest` nhưng **schema `access`**, user mặc định local `access_user` / `access_dev`, và ghim Hikari trong chính `@DynamicPropertySource`:

```java
        registry.add("spring.flyway.schemas", () -> "access");
        registry.add("spring.flyway.default-schema", () -> "access");
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> "access");
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "5");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
```

Test phải khẳng định: ghi `TU_CHOI` mà thiếu `ly_do` bị DB từ chối (`access_tu_choi_phai_co_ly_do`), và `huong` ngoài `VAO`/`RA` bị từ chối.

- [ ] **Step 4: Viết entity + repository + ApiException/Handler**

`access-service` chưa có lớp lỗi nào. Chép khuôn `ApiException` + `ApiExceptionHandler` từ `residence-service` (giữ nguyên hành vi RFC 7807).

**Kiểm tra `application.yml` của access có `spring.mvc.problemdetails.enabled: true` chưa** — residence có, và thiếu nó thì chỉ lỗi nghiệp vụ được phủ, còn 404/405/body hỏng trả về dạng mặc định của Boot. Thiếu thì thêm.

- [ ] **Step 5: Chạy test, rồi commit**

`./mvnw -pl access-service test` — đây là bộ test **đầu tiên** của module này.

```bash
git add backend/access-service/pom.xml \
        backend/access-service/src/main/resources/db/migration/V2__visitor_access.sql \
        backend/access-service/src/main/resources/application.yml \
        backend/access-service/src/main/java/vn/edu/srp/access/ \
        backend/access-service/src/test/java/vn/edu/srp/access/
git commit -m "feat:[BE][Access] Luoc do visitor_read + access_event, lop loi RFC 7807

Co-Authored-By: Claude Opus 5 (1M context) <noreply@anthropic.com>"
```

---

### Task 3: access — consumer dựng `visitor_read`

**Files:**
- Create: `.../access/VisitorEventListener.java`
- Test: `.../access/VisitorEventListenerTest.java`

**Interfaces:**
- Consumes: payload `visitor.events` từ Task 1 — `{ ma, hoTen, apartmentCode, bienSoXe, hieuLucTu, hieuLucDen }`, `eventType` là `visitor.invited` hoặc `visitor.cancelled`.

- [ ] **Step 1: Viết test đỏ**

Khuôn theo `ApartmentEventListenerTest` ở billing. Phải phủ:
- `visitor.invited` → tạo hàng trong `visitor_read`
- `visitor.invited` lần hai cùng mã → cập nhật, không nhân đôi (Kafka giao **ít nhất một lần**)
- `visitor.cancelled` → đặt `da_huy = true`, **không xóa hàng** (còn phải giải thích được vì sao khách bị từ chối)
- JSON hỏng → ghi log, **không ném tiếp** (một message hỏng không được chặn cả consumer group)

- [ ] **Step 2: Chạy thấy ĐỎ, viết listener, chạy thấy XANH**

Đọc `ApartmentEventListener.java` trước — nó đã xử lý đúng chuyện nuốt lỗi và log. Giữ nguyên cách đó.

- [ ] **Step 3: Commit**

---

### Task 4: access — chốt "một mã một lần" và logic quét

Đây là task quan trọng nhất của cả plan. Đi **đỏ trước**: viết test khi chưa có index để thấy DB nhận hai lần vào, rồi mới thêm index.

**Files:**
- Create: `.../access/V3__khach_vao_mot_lan.sql` (ở `db/migration`)
- Create: `.../access/QuetService.java`, `.../access/dto/KetQuaQuet.java`
- Test: `.../access/QuetConcurrencyTest.java`, `.../access/QuetServiceTest.java`

- [ ] **Step 1: Viết test đồng thời — hai luồng quét cùng một mã**

Khuôn: `backend/billing-service/src/test/java/vn/edu/srp/billing/PaymentConcurrencyTest.java` — **đọc file đó trước**, nó chạy hai luồng thật trên Postgres thật.

Kỳ vọng sau khi có index: đúng **một** luồng ghi được `VAO/CHO_PHEP`, luồng kia nhận `TU_CHOI` với lý do `ma da duoc su dung`. Không luồng nào nhận lỗi 500.

- [ ] **Step 2: Chạy để thấy ĐỎ**

Chưa có V3 thì **cả hai** luồng ghi được `VAO/CHO_PHEP` — một mã cho hai người vào. Dán output đỏ này vào report; đó là bằng chứng chính của task.

- [ ] **Step 3: Thêm V3**

Chép nguyên khối ở **spec mục 3.3**, giữ cả chú thích.

- [ ] **Step 4: Viết `QuetService`**

Thứ tự kiểm đúng bảng ở spec mục 4.3. Hai điểm bắt buộc:

```java
    /** Chuan hoa truoc khi tra: bao ve go dung thu nhin thay tren man hinh khach
     *  (co dau gach) ma khong chuan hoa thi nhan "khong tim thay ma" va khong bao gio
     *  doan ra vi sao. */
    private static String chuanHoa(String ma) {
        return ma == null ? "" : ma.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }
```

Bước kiểm "đã dùng chưa" ở tầng ứng dụng chỉ để trả thông điệp tử tế — **chốt thật là index**. Phải bắt `DataIntegrityViolationException` quanh lệnh ghi và đổi thành cùng một `KetQuaQuet` từ chối với lý do `ma da duoc su dung`, để luồng thua cuộc nhận đúng thông điệp thay vì 500:

```java
        try {
            events.saveAndFlush(AccessEvent.choPhep(ma, huong, cong, baoVeId));
        } catch (DataIntegrityViolationException e) {
            // Luong kia vua thang cuoc giua hai lan kiem cua ta. Khong phai loi he thong —
            // day dung la dieu index sinh ra de chan.
            return KetQuaQuet.tuChoi("ma da duoc su dung");
        }
```

- [ ] **Step 5: Chạy để thấy XANH, cộng `QuetServiceTest` cho từng nhánh từ chối**

Mỗi dòng trong bảng 4.3 một test, và một test khẳng định **từ chối vẫn ghi** `access_event`.

- [ ] **Step 6: Commit**

---

### Task 5: access — endpoint cổng và thống kê

**Files:**
- Create: `.../access/AccessController.java`, `.../access/ThongKeService.java`, `.../access/AccessEventPublisher` (nếu cần tách)
- Test: `.../access/AccessControllerTest.java`

- [ ] **Step 1: Bốn endpoint theo spec mục 6.2**

`POST /access/quet` · `GET /access/dang-trong-toa` · `GET /access/lich-su` · `GET /access/thong-ke`.

"Đang trong tòa" là truy vấn suy ra, **không phải cột**:

```sql
SELECT v.* FROM access_event v
WHERE v.huong = 'VAO' AND v.ket_qua = 'CHO_PHEP' AND v.visitor_ma IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM access_event r
                  WHERE r.visitor_ma = v.visitor_ma
                    AND r.huong = 'RA' AND r.ket_qua = 'CHO_PHEP')
```

`/thong-ke` trả `{ khachTrongToa, luotVaoHomNay, luotRaHomNay }` — đúng ba con số Task 9 cần để bỏ mock.

- [ ] **Step 2: Phát `access.events` qua outbox**

`access.entered` / `access.exited`, cùng transaction với `access_event` (`OutboxRecorder` là `Propagation.MANDATORY` nên gọi ngoài transaction sẽ ném ngay).

- [ ] **Step 3: Test, chạy cả module, commit**

---

### Task 6: gateway — mở đúng hai cánh cửa

**Files:**
- Modify: `backend/api-gateway/src/main/java/vn/edu/srp/gateway/config/SecurityConfig.java`
- Test: `backend/api-gateway/src/test/.../SecurityConfigTest.java` (nếu đã có; nếu chưa thì thêm)

- [ ] **Step 1: Thêm luật theo spec mục 6.3**

Đặt **TRƯỚC** luật `/api/v1/residence/**` tổng quát, nếu không Spring Security lấy luật khớp đầu tiên và RESIDENT vẫn bị chặn.

- [ ] **Step 2: Cập nhật khối chú thích**

Chú thích hiện tại nói "cu dan khong co nghiep vu nay" cho `/access/**` và "BAO VE khong co phan viec o day" cho `/residence/**` — cả hai **nay đã sai một phần**. Sửa cho khớp thực tế mới, đừng để lại lời giải thích lỗi thời.

- [ ] **Step 3: Kiểm chứng bằng lời gọi thật**

Sau khi dựng lại: `cudan.a1` gọi `POST /residence/visitors` phải **thành công**; gọi `GET /access/dang-trong-toa` phải **403**.

- [ ] **Step 4: Commit**

---

### Task 7: frontend — `api/khach.ts` và màn hình cư dân

**Files (repo `frontend/`):**
- Create: `src/api/khach.ts`
- Create: `src/pages/KhachCuaToiPage.tsx`
- Modify: `src/App.tsx`, `src/auth/permissions.ts`, `src/components/Layout.tsx`
- Modify: `package.json` (một dependency mới — đọc kỹ Step 1)

**Interfaces:**
- Consumes: `POST /residence/visitors`, `GET /residence/visitors/toi`, `PATCH /residence/visitors/{id}/huy`.

- [ ] **Step 1: Thêm thư viện sinh QR — và CHỈ một thư viện**

Frontend hiện có đúng **4** dependency chạy thật (`react`, `react-dom`, `react-router-dom`, `lucide-react`). Sự gọn gàng đó là có chủ ý; mỗi lần thêm phải xứng đáng.

**Sinh QR cần một thư viện** — tự viết bộ mã Reed–Solomon là việc vô nghĩa ở đây. Dùng một gói sinh QR nhỏ, không phụ thuộc gì khác (`qrcode` là lựa chọn phổ biến). **Phải kiểm chứng sau khi cài**: `npm ls <ten-goi>` không báo peer dependency thiếu, `npx tsc --noEmit` sạch, và gói có sẵn kiểu TypeScript (hoặc `@types/*` tương ứng).

**KHÔNG thêm thư viện quét camera ở task này** — xem Task 8 Step 1, đó là một quyết định riêng và có đường lui không cần thư viện.

- [ ] **Step 2: Viết `src/api/khach.ts`**

Đúng khuôn `src/api/households.ts`: DTO riêng của backend để private, kiểu công khai cho màn hình, `toKhach`/`toPayload` gói gọn quy đổi trong file này.

Hai thứ **phải** nằm ở đây, một chỗ duy nhất:

```ts
/** Hiển thị mã thành ba cụm bốn ký tự — đọc to cho nhau qua điện thoại dễ hơn hẳn.
 *  Backend lưu 12 ký tự trần; dấu gạch thuần túy là chuyện trình bày. */
export const hienThiMa = (ma: string) => ma.replace(/(.{4})(?=.)/g, '$1-');

/** Chuẩn hóa trước khi gửi lên: bảo vệ gõ tay thường kèm dấu gạch hoặc khoảng trắng. */
export const chuanHoaMa = (v: string) => v.replace(/[\s-]/g, '').toUpperCase();
```

Trạng thái hiển thị (*chưa đến / đang trong tòa / đã về / đã hủy / hết hạn*) **suy ra ở đây**, không để mỗi màn hình tự tính — ba màn hình cùng hiển thị khái niệm này.

- [ ] **Step 3: Màn `/khach-cua-toi`**

Đăng ký (tên, SĐT, biển số, khoảng thời gian), nhận mã + QR, hủy lượt chưa dùng, danh sách lượt mình mời kèm trạng thái.

Mặc định khoảng hiệu lực: từ **bây giờ** đến **cuối ngày hôm nay**. Đây là ca dùng áp đảo; bắt người dùng gõ hai mốc thời gian cho một người khách sắp tới là ma sát vô ích.

Sau khi tạo xong: hiện QR **to**, mã dạng `A7K2-M9QX-3RTV` **chọn/sao chép được**, và nút sao chép. Khách nhận mã qua Zalo là chính, nên chuỗi text quan trọng ngang cái QR.

- [ ] **Step 4: Nối route, quyền, menu**

`'/khach-cua-toi': ['RESIDENT']` trong `permissions.ts`; thêm vào `navItems`; thêm `<Route>`. Đặt cạnh "Phí của tôi" — cùng nhóm việc cá nhân.

- [ ] **Step 5: `npx tsc --noEmit` và `npx oxlint src` phải sạch**

- [ ] **Step 6: Kiểm chứng bằng trình duyệt thật**

```bash
SRP_USER=cudan.a1 SRP_PASS=MatKhau123 \
  node .claude/skills/run-smart-apartment-platform/ui.mjs /khach-cua-toi
```

**Phải mở ảnh ra nhìn.** Tạo thật một lượt khách rồi tải lại trang — dữ liệu phải còn. Ảnh QR phải hiện ra thật, không phải ô trống.

- [ ] **Step 7: Commit trong repo `frontend/`**

---

### Task 8: frontend — màn hình cổng cho bảo vệ

**Files (repo `frontend/`):**
- Create: `src/pages/CongPage.tsx`
- Modify: `src/App.tsx`, `src/auth/permissions.ts`, `src/components/Layout.tsx`

- [ ] **Step 1: Quyết định về quét camera — đọc hết trước khi chọn**

`BarcodeDetector` là API **có sẵn trong trình duyệt**, không cần thư viện — nhưng **Safari trên iOS không hỗ trợ**. Chủ dự án dùng iPhone, nên nếu chỉ dựa vào nó thì lúc demo bảo vệ sẽ phải gõ tay.

Ba đường:

| Cách | Được | Mất |
|---|---|---|
| `BarcodeDetector` + gõ tay làm đường lui | 0 thư viện | trên iOS luôn phải gõ tay |
| Thêm polyfill (zxing-wasm) | chạy mọi nơi kể cả iOS | +1 phụ thuộc, thêm ~vài trăm KB |
| Chỉ gõ tay | đơn giản nhất | mất hẳn phần demo ấn tượng nhất |

**Mặc định của plan: cách 1** — dựng đủ cả hai đường, dùng `BarcodeDetector` khi trình duyệt có và gõ tay khi không. Nếu chủ dự án muốn quét được trên iPhone thì đổi sang cách 2; đó là thêm một thư viện chứ không phải viết lại màn hình, vì ô gõ tay vẫn giữ nguyên.

Dù chọn cách nào, **ô gõ mã luôn phải có**: camera hỏng hoặc thiếu sáng không được phép chặn lối vào tòa nhà.

Lưu ý: camera trong trình duyệt chỉ chạy trên `https` hoặc `localhost`. Bản dev ở `localhost:5173` thì được; demo qua IP mạng LAN thì **không**.

- [ ] **Step 2: Màn hình**

Đây là màn dùng **một tay, ngoài trời, có người đang đứng đợi**. Thiết kế theo đúng hoàn cảnh đó:

- Ô quét/gõ mã chiếm phần trên, chữ to.
- Kết quả **to và dứt khoát**: `CHO VÀO` kèm tên khách / căn / người mời, hoặc `TỪ CHỐI` kèm đúng lý do backend trả về.
- **Không dùng riêng màu** để phân biệt cho/từ chối — phải có cả biểu tượng và chữ. Bảo vệ có thể mù màu, và màn hình ngoài nắng thì màu nhạt đi.
- Nút tạo khách vãng lai tại chỗ (tên + căn cần đến).
- Danh sách khách đang trong tòa, mỗi dòng một nút ghi RA.

- [ ] **Step 3: `'/cong': ['SECURITY', 'MANAGER', 'ADMIN']`, route, menu**

Với SECURITY thì `/cong` phải là **trang đích sau đăng nhập** — thêm vào `landingPath`. Bảo vệ đăng nhập xong rơi vào trang khác là sai việc.

- [ ] **Step 4: tsc + lint sạch**

- [ ] **Step 5: Kiểm chứng bằng trình duyệt thật**

Cần một tài khoản SECURITY dùng được. DB có `baove01` và `test.security` nhưng **chưa biết mật khẩu** — đặt lại qua màn Quản lý tài khoản bằng `admin`, rồi ghi lại vào report.

Chụp cả ba trạng thái: mã hợp lệ, mã đã dùng, mã không tồn tại. **Mở ảnh ra nhìn.**

- [ ] **Step 6: Commit**

---

### Task 9: frontend — màn quản lý và gỡ mock khỏi dashboard

**Files (repo `frontend/`):**
- Create: `src/pages/KhachManagementPage.tsx`
- Modify: `src/api/dashboard.ts`, `src/mocks/api.ts`, `src/App.tsx`, `src/auth/permissions.ts`, `src/components/Layout.tsx`

- [ ] **Step 1: Màn `/khach` cho quản lý**

Toàn bộ lượt khách, lọc theo căn / khoảng thời gian / trạng thái, nút thu hồi.

**Đánh dấu rõ những lượt đã quá `hieuLucDen` mà chưa có bản ghi RA** — đây là điểm yếu đã biết ở spec mục 9, và màn này là chỗ duy nhất người thật xử lý được nó. Đừng để nó lẫn vào danh sách chung.

- [ ] **Step 2: Ba chỉ số dashboard thành số thật**

Trong `src/api/dashboard.ts`, ba chỉ số `khachTrongChungCu`, `luotVaoHomNay`, `luotRaHomNay` đang lấy từ `soLieuGia()`. Nối vào `GET /access/thong-ke` và đổi `that` thành `true`.

`yeuCauDangXuLy` **vẫn giả** — tính năng tiếp nhận yêu cầu không thuộc phạm vi này. Giữ nguyên `that: false` cho nó, và **kiểm lại** rằng dải "CHƯA CÓ BACKEND" vẫn hiện đúng cho riêng ô đó.

Trong `src/mocks/api.ts`: bỏ ba trường đã hết dùng khỏi `soLieuGia()`, giữ lại `yeuCauDangXuLy`. Dọn cả import nào trở thành mồ côi.

- [ ] **Step 3: tsc + lint sạch**

- [ ] **Step 4: Kiểm chứng bằng trình duyệt thật**

Chụp `/khach` và `/dashboard` bằng `admin`. Trên dashboard: ba ô khách/ra/vào phải **hết nhãn "dữ liệu giả"**, ô "Yêu cầu đang xử lý" phải **còn nhãn**. Mở ảnh ra nhìn để xác nhận đúng ba ô, không nhiều hơn.

- [ ] **Step 5: Commit**

---

### Task 10: Chốt cả nhánh

- [ ] **Step 1: Toàn bộ test backend**

`cd backend && ./mvnw -fae test`
Kỳ vọng: mọi module PASS **trừ** `identity-service/UserControllerTest` (7 lỗi `NoSuchBeanDefinitionException` / `entityManagerFactory`) — lỗi có sẵn trên `main`, đã xác nhận nhiều lần, **đừng sửa**.

- [ ] **Step 2: Dựng lại và smoke**

```bash
.claude/skills/run-smart-apartment-platform/dev.sh down
.claude/skills/run-smart-apartment-platform/dev.sh up --rebuild
.claude/skills/run-smart-apartment-platform/dev.sh smoke
```

**Phải `down` trước** — `up --rebuild` không khởi động lại tiến trình đang chạy.

- [ ] **Step 3: Kiểm chứng chuỗi đi hết đường — đây là điều cả nhánh tồn tại để làm**

Không suy đoán, phải chạy thật:

1. `cudan.a1` đăng ký một lượt khách → lấy mã.
2. Truy vấn `access.visitor_read` → hàng đó **phải xuất hiện** (chứng minh `visitor.events` đã đi qua Kafka).
3. Bảo vệ quét mã → `CHO VÀO`; truy vấn `access.access_event` → có `VAO/CHO_PHEP`.
4. Quét lại đúng mã đó → `TỪ CHỐI` với lý do `ma da duoc su dung`; và **vẫn có** thêm một `access_event` `TU_CHOI`.
5. `GET /access/thong-ke` → `khachTrongToa` tăng đúng 1.
6. Ghi RA → `khachTrongToa` về lại như cũ.
7. Dọn dữ liệu thử sau khi xong.

- [ ] **Step 4: Sửa lại tài liệu đã lỗi thời**

- `docs/kien-truc-he-thong.md:315`: bảng topic ghi `visitor.events` mang `checked-in / checked-out` do residence phát. Nay access phát `access.events` cho hai việc đó — sửa bảng cho khớp và ghi một dòng vì sao (bên nào ghi dữ liệu thì bên đó phát sự kiện, ràng buộc của Transactional Outbox).
- `docs/chuc-nang-hien-co.md`: `access-service` không còn rỗng; ba chỉ số dashboard không còn giả.
- `.claude/skills/run-smart-apartment-platform/SKILL.md`: thêm ba route mới vào bảng, nhóm "API thật". File này **không theo git** — sửa xong không commit.

- [ ] **Step 5: Chốt nhánh**

Dùng skill `superpowers:finishing-a-development-branch`. Nhớ **hai** repo: repo gốc và `frontend/` đều có commit mới.
