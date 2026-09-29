# Nhận diện khuôn mặt — Kế hoạch 2/3: nối vào hệ thống (backend)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Cư dân đăng ký khuôn mặt qua cổng cư dân, và bảo vệ quét mặt tại cổng ra quyết định cho vào hay chặn, có ghi nhật ký.

**Architecture:** `residence-service` sở hữu *quyền* đăng ký — nó tra cư dân từ `X-User-Id` rồi mới gọi `ai-service`, nên client **không bao giờ** tự chọn `resident_id`. `access-service` là **nơi duy nhất ra quyết định**: nó gọi `ai-service` để nhận dạng, áp ba ngưỡng, chống ghi lặp, rồi ghi `access_event`. Trình duyệt không bao giờ gọi thẳng `ai-service` — gateway đã `denyAll` toàn bộ `/api/v1/ai/**`.

**Tech Stack:** Spring Boot 3.5 / JDK 21, PostgreSQL 17 + Flyway, JUnit 5 + Mockito + AssertJ.

**Spec:** `docs/superpowers/specs/2026-09-17-nhan-dien-khuon-mat-design.md` (mục 5, 6, 7.2, 7.3)
**Kế hoạch 1 (đã xong):** `docs/superpowers/plans/2026-09-17-nhan-dien-khuon-mat-1-ai-service.md`

## Global Constraints

- Code và comment backend viết **tiếng Việt KHÔNG DẤU**, đúng phong cách file xung quanh.
- Lệnh test chạy từ `backend/`. Nhiều lớp ngăn bằng **dấu phẩy**: `./mvnw -o -pl residence-service test -Dtest=A,B`
- Test chạm DB dùng `@DataJpaTest` + `@AutoConfigureTestDatabase(Replace.NONE)`, đọc env `TEST_DB_URL` / `TEST_DB_USER` / `TEST_DB_PASSWORD`, mặc định `jdbc:postgresql://localhost:55432/srp`.
- **TUYỆT ĐỐI không đặt file `src/test/resources/application.yml`** — nó che khuất `src/main/resources/application.yml` và làm hỏng cả module. Cần ghim cấu hình cho test thì dùng `@DynamicPropertySource` của chính lớp test.
- Migration kế tiếp: **residence `V22`**, **access `V6`**. Đừng dùng số đã có.
- **`ai-service` là hàm nhận dạng thuần.** Nó trả `similarity`/`liveness` thô. Mọi ngưỡng quyết định nằm ở `access-service`. Đừng để logic chính sách rơi xuống `ai-service`.
- **Client không được chọn `resident_id`.** residence tra từ `X-User-Id`; access lấy từ kết quả nhận dạng.
- Ba ngưỡng và cửa sổ chống lặp phải **cấu hình được** trong `application.yml`, không hard-code.
- Chạy hệ thống bằng `.claude/skills/run-smart-apartment-platform/dev.sh` (`up` / `smoke` / `logs <svc>`), đừng gọi `./mvnw spring-boot:run` trần — Spring không đọc `.env`.
- `ai-service` phải đang chạy ở `localhost:8000` cho test tích hợp: `cd ai-service && FACE_PRELOAD=1 ./venv/bin/python -m uvicorn main:app --port 8000`

## Cấu trúc file

| File | Trách nhiệm |
|---|---|
| `residence-service/.../db/migration/V22__face_enrollment.sql` | Hai cờ trên `resident` |
| `residence-service/.../Resident.java` | Hai trường mới + setter |
| `residence-service/.../FaceEnrollService.java` | **Mới** — gọi `ai-service`, cập nhật cờ |
| `residence-service/.../ResidentController.java` | 3 endpoint `/me/faces` |
| `residence-service/.../dto/FaceEnrollResult.java` | **Mới** — DTO trả về |
| `access-service/.../db/migration/V6__face_scan_score.sql` | Cột `match_score` |
| `access-service/.../FaceDecision.java` | **Mới** — hàm quyết định **thuần** |
| `access-service/.../FaceScanService.java` | **Mới** — gọi ai-service, chống lặp, ghi log |
| `access-service/.../FaceScanController.java` | **Mới** — 2 endpoint |
| `api-gateway/.../GatewayErrorTest.java` | Test phân quyền đường mới |

**Vì sao tách `FaceDecision` ra file riêng:** nó là hàm thuần `(similarity, liveness) -> quyết định`, không phụ thuộc Spring, DB hay mạng. Tách ra thì test được bằng bảng đầu vào/kết quả trong vài mili giây, và chương thực nghiệm của khóa luận hiệu chỉnh ngưỡng chỉ phải đụng đúng một file.

---

### Task 1: residence — hai cờ đăng ký khuôn mặt

**Files:**
- Create: `backend/residence-service/src/main/resources/db/migration/V22__face_enrollment.sql`
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/Resident.java`
- Create: `backend/residence-service/src/test/java/vn/edu/srp/residence/FaceEnrollPersistenceTest.java`

**Interfaces:**
- Consumes: không có
- Produces: `Resident.getFaceEnrolledCount() -> int`, `Resident.getFaceEnrolledAt() -> Instant`, `Resident.setFaceEnrolled(int soLuong, Instant luc)` — đặt cả hai cùng lúc vì chúng luôn đi đôi

- [ ] **Step 1: Viết migration**

Tạo `V22__face_enrollment.sql`:

```sql
-- Hai co hien thi cho giao dien ("Da dang ky 4 anh"). KHONG co vector o day:
-- vector dac trung khuon mat nam o schema `ai`, do ai-service so huu (spec muc 2).
-- residence chi so huu QUYEN dang ky, khong so huu du lieu sinh trac.
ALTER TABLE resident
    ADD COLUMN face_enrolled_count SMALLINT   NOT NULL DEFAULT 0,
    ADD COLUMN face_enrolled_at    TIMESTAMPTZ;
```

- [ ] **Step 2: Viết test thất bại**

Tạo `FaceEnrollPersistenceTest.java` — copy nguyên khối `@DynamicPropertySource` từ `HouseholdPersistenceTest.java` trong cùng thư mục (đừng tự viết lại, phải khớp `residence_user`/`residence_dev` và `hikari.maximum-pool-size=5`), rồi thêm:

```java
    @Autowired
    private ResidentRepository residents;

    /** Can de flush + clear, buoc doc lai that su cham Postgres. */
    @Autowired
    private jakarta.persistence.EntityManager em;

    @Test
    void cu_dan_moi_mac_dinh_chua_dang_ky_khuon_mat() {
        Resident r = residents.saveAndFlush(new Resident("Nguyen Van A", "A1", "A1-101",
                "0901111111", "a@srp.local", "999900000001", "MALE", "ACTIVE",
                LocalDate.of(2024, 1, 1), null));

        assertThat(r.getFaceEnrolledCount()).isZero();
        assertThat(r.getFaceEnrolledAt()).isNull();
    }

    @Test
    void ghi_va_doc_lai_duoc_hai_co() {
        Resident r = residents.saveAndFlush(new Resident("Nguyen Van B", "A1", "A1-101",
                "0901111112", "b@srp.local", "999900000002", "MALE", "ACTIVE",
                LocalDate.of(2024, 1, 1), null));
        Instant luc = Instant.now();

        r.setFaceEnrolled(4, luc);
        residents.saveAndFlush(r);

        // PHAI clear persistence context truoc khi doc lai. Khong clear thi
        // findById tra ve dung object vua sua trong RAM (session cache) — test
        // se tu so lai gia tri minh vua gan, khong chung minh duoc gi ve viec
        // cot smallint/timestamptz that su luu va doc dung qua JDBC.
        em.flush();
        em.clear();

        Resident doc = residents.findById(r.getId()).orElseThrow();
        assertThat(doc).isNotSameAs(r);   // chot rang day la ban doc MOI
        assertThat(doc.getFaceEnrolledCount()).isEqualTo(4);
        assertThat(doc.getFaceEnrolledAt()).isCloseTo(luc, within(1, ChronoUnit.MILLIS));
    }
```

- [ ] **Step 3: Chạy test để xác nhận nó hỏng**

Chạy: `cd backend && ./mvnw -o -pl residence-service test -Dtest=FaceEnrollPersistenceTest`
Kết quả mong đợi: FAIL — `cannot find symbol: method getFaceEnrolledCount()`

- [ ] **Step 4: Thêm hai trường vào `Resident`**

Trong `Resident.java`, thêm sau khối `verifiedAt`:

```java
    // --- Dang ky khuon mat (V22) --------------------------------------------
    // Chi la co hien thi. Vector nam o schema `ai` do ai-service so huu.

    // short (khong phai int) de khop SMALLINT o V22. Duoi ddl-auto=validate,
    // Hibernate map int -> INTEGER va se tu choi khoi dong voi cot smallint.
    // Cung khuon voi Apartment.floor/bedrooms/bathrooms trong cung package.
    @Column(name = "face_enrolled_count", nullable = false)
    private short faceEnrolledCount = 0;

    @Column(name = "face_enrolled_at")
    private Instant faceEnrolledAt;
```

Thêm getter cạnh các getter khác:

```java
    /** Tra ve int cho goi y de dung: short lam moi cho goi phai ep kieu. */
    public int getFaceEnrolledCount() { return faceEnrolledCount; }
    public Instant getFaceEnrolledAt() { return faceEnrolledAt; }
```

Thêm một setter DUY NHẤT (hai trường luôn đi đôi, tách ra là mời gọi đặt lệch nhau):

```java
    /** Dat ca hai cung luc. Xoa dang ky thi goi setFaceEnrolled(0, null). */
    void setFaceEnrolled(int soLuong, Instant luc) {
        this.faceEnrolledCount = (short) soLuong;
        this.faceEnrolledAt = luc;
    }
```

- [ ] **Step 5: Chạy test để xác nhận nó pass**

Chạy: `cd backend && ./mvnw -o -pl residence-service test -Dtest=FaceEnrollPersistenceTest`
Kết quả mong đợi: PASS 2/2

- [ ] **Step 6: Commit**

```bash
git add backend/residence-service/src/main/resources/db/migration/V22__face_enrollment.sql \
        backend/residence-service/src/main/java/vn/edu/srp/residence/Resident.java \
        backend/residence-service/src/test/java/vn/edu/srp/residence/FaceEnrollPersistenceTest.java
git commit -m "feat:[BE][Residence] Hai co dang ky khuon mat tren ho so cu dan"
```

---

### Task 2: residence — ba endpoint `/residents/me/faces`

**Files:**
- Create: `backend/residence-service/src/main/java/vn/edu/srp/residence/FaceEnrollService.java`
- Create: `backend/residence-service/src/main/java/vn/edu/srp/residence/dto/FaceEnrollResult.java`
- Modify: `backend/residence-service/src/main/java/vn/edu/srp/residence/ResidentController.java`
- Modify: `backend/residence-service/src/main/resources/application.yml`
- Modify: `docker-compose.yml`
- Create: `backend/residence-service/src/test/java/vn/edu/srp/residence/FaceEnrollServiceTest.java`

**Interfaces:**
- Consumes: `Resident.setFaceEnrolled(int, Instant)`, `ResidentRepository.findByUserId(UUID)`
- Produces:
  - `FaceEnrollResult(int enrolled, List<Rejected> rejected, double qualityAvg, Instant enrolledAt)` với `record Rejected(int index, String reason)`
  - `FaceEnrollService.dangKy(UUID userId, List<MultipartFile> anh) -> FaceEnrollResult`
  - `FaceEnrollService.dem(UUID userId) -> FaceEnrollResult` (chỉ `enrolled` + `enrolledAt` có nghĩa)
  - `FaceEnrollService.xoa(UUID userId) -> int`

> **Điểm bảo mật quan trọng nhất của cả kế hoạch:** `resident_id` gửi sang `ai-service` phải lấy từ `residents.findByUserId(userId)` — tức từ header `X-User-Id` mà gateway đặt sau khi verify JWT. **Không bao giờ** nhận `resident_id` từ thân request. Nếu nhận, cư dân bất kỳ đăng ký được khuôn mặt mình vào hồ sơ người khác — đúng lỗ hổng mà luật `denyAll` ở gateway đang chặn.

- [ ] **Step 1: Thêm cấu hình URL**

Trong `residence-service/src/main/resources/application.yml`, cạnh khối `ai.service` sẵn có, thêm:

```yaml
    # Base URL cua nhom endpoint khuon mat tren ai-service. Tach khoi ai.service.url
    # (URL day du cua OCR) vi day la mot NHOM endpoint chu khong phai mot endpoint.
    face-url: ${AI_FACE_URL:http://localhost:8000/api/v1/ai/face}
```

Trong `docker-compose.yml`, khối `residence-service`, cạnh `AI_SERVICE_URL` sẵn có:

```yaml
      AI_FACE_URL: http://ai-service:8000/api/v1/ai/face
```

- [ ] **Step 2: Viết DTO**

Tạo `dto/FaceEnrollResult.java`:

```java
package vn.edu.srp.residence.dto;

import java.time.Instant;
import java.util.List;

/**
 * Ket qua dang ky khuon mat tra ve cho Frontend.
 *
 * <p>{@code rejected} giu nguyen chi so anh ma nguoi dung gui len (dem tu 0) de
 * giao dien danh dau dung tam anh bi loai, kem ly do cu the.
 */
public record FaceEnrollResult(int enrolled, List<Rejected> rejected,
                               double qualityAvg, Instant enrolledAt) {

    public record Rejected(int index, String reason) { }
}
```

- [ ] **Step 3: Viết test thất bại**

Tạo `FaceEnrollServiceTest.java`:

```java
package vn.edu.srp.residence;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FaceEnrollServiceTest {

    @Mock ResidentRepository residents;
    @InjectMocks FaceEnrollService service;

    private static Resident cuDan() {
        return new Resident("Nguyen Van A", "A1", "A1-101", "0901111111",
                "a@srp.local", "999900000001", "MALE", "ACTIVE",
                LocalDate.of(2024, 1, 1), null);
    }

    @Test
    void tai_khoan_chua_co_ho_so_cu_dan_thi_404() {
        UUID userId = UUID.randomUUID();
        when(residents.findByUserId(userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.dem(userId))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Chua co ho so cu dan");
    }

    @Test
    void dem_tra_ve_dung_hai_co_tren_ho_so() {
        UUID userId = UUID.randomUUID();
        Resident r = cuDan();
        r.setFaceEnrolled(4, java.time.Instant.parse("2026-09-18T03:00:00Z"));
        when(residents.findByUserId(userId)).thenReturn(Optional.of(r));

        FaceEnrollResult kq = service.dem(userId);

        assertThat(kq.enrolled()).isEqualTo(4);
        assertThat(kq.enrolledAt()).isEqualTo(java.time.Instant.parse("2026-09-18T03:00:00Z"));
    }
}
```

(Thêm `import vn.edu.srp.residence.dto.FaceEnrollResult;`)

- [ ] **Step 4: Chạy test để xác nhận nó hỏng**

Chạy: `cd backend && ./mvnw -o -pl residence-service test -Dtest=FaceEnrollServiceTest`
Kết quả mong đợi: FAIL — `cannot find symbol: class FaceEnrollService`

- [ ] **Step 5: Viết `FaceEnrollService`**

Tạo `FaceEnrollService.java`. Gọi `ai-service` bằng `RestClient` (mẫu đã dùng ở `AccessSecurityService`), gửi `multipart/form-data` với `resident_id` + nhiều phần `images`.

```java
package vn.edu.srp.residence;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.multipart.MultipartFile;
import vn.edu.srp.residence.dto.FaceEnrollResult;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Dang ky khuon mat cho cu dan.
 *
 * <p>residence-service so huu QUYEN dang ky, khong so huu du lieu sinh trac: vector
 * nam o schema `ai` do ai-service giu (spec muc 2). O day chi giu hai co hien thi.
 *
 * <p>BAT BIEN AN NINH: resident_id gui sang ai-service LUON lay tu
 * residents.findByUserId(userId), tuc tu header X-User-Id ma gateway dat sau khi
 * verify JWT. KHONG BAO GIO nhan resident_id tu than request — nhan la cu dan bat
 * ky dang ky duoc khuon mat minh vao ho so nguoi khac.
 */
@Service
public class FaceEnrollService {

    private static final Logger log = LoggerFactory.getLogger(FaceEnrollService.class);

    private final ResidentRepository residents;
    private final RestClient aiClient = RestClient.create();

    @Value("${ai.service.face-url:http://localhost:8000/api/v1/ai/face}")
    private String faceUrl;

    FaceEnrollService(ResidentRepository residents) {
        this.residents = residents;
    }

    private Resident hoSo(UUID userId) {
        return residents.findByUserId(userId).orElseThrow(() -> new ApiException(
                HttpStatus.NOT_FOUND, "Chua co ho so cu dan lien ket voi tai khoan nay"));
    }

    @Transactional(readOnly = true)
    public FaceEnrollResult dem(UUID userId) {
        Resident r = hoSo(userId);
        return new FaceEnrollResult(r.getFaceEnrolledCount(), List.of(), 0.0, r.getFaceEnrolledAt());
    }

    @Transactional
    public FaceEnrollResult dangKy(UUID userId, List<MultipartFile> anh) {
        Resident r = hoSo(userId);

        MultiValueMap<String, Object> than = new LinkedMultiValueMap<>();
        than.add("resident_id", r.getId().toString());
        for (MultipartFile f : anh) {
            than.add("images", phanAnh(f));
        }

        Map<String, Object> kq = goiAi(() -> aiClient.post()
                .uri(faceUrl + "/enroll")
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(than)
                .retrieve()
                .body(Map.class));

        int soLuong = ((Number) kq.getOrDefault("enrolled", 0)).intValue();
        double diem = ((Number) kq.getOrDefault("quality_avg", 0)).doubleValue();
        Instant luc = Instant.now();
        r.setFaceEnrolled(soLuong, luc);

        log.info("Cu dan {} dang ky {} anh khuon mat", r.getId(), soLuong);
        return new FaceEnrollResult(soLuong, docLoai(kq), diem, luc);
    }

    @Transactional
    public int xoa(UUID userId) {
        Resident r = hoSo(userId);

        Map<String, Object> kq = goiAi(() -> aiClient.delete()
                .uri(faceUrl + "/" + r.getId())
                .retrieve()
                .body(Map.class));

        r.setFaceEnrolled(0, null);
        return ((Number) kq.getOrDefault("deleted", 0)).intValue();
    }

    // --- phu tro ----------------------------------------------------------

    private ByteArrayResource phanAnh(MultipartFile f) {
        try {
            byte[] noiDung = f.getBytes();
            return new ByteArrayResource(noiDung) {
                @Override public String getFilename() {
                    return f.getOriginalFilename() == null ? "anh.jpg" : f.getOriginalFilename();
                }
            };
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "khong doc duoc anh gui len");
        }
    }

    @SuppressWarnings("unchecked")
    private List<FaceEnrollResult.Rejected> docLoai(Map<String, Object> kq) {
        Object tho = kq.get("rejected");
        if (!(tho instanceof List<?> ds)) return List.of();
        List<FaceEnrollResult.Rejected> ra = new ArrayList<>();
        for (Object o : ds) {
            if (o instanceof Map<?, ?> m) {
                ra.add(new FaceEnrollResult.Rejected(
                        ((Number) m.getOrDefault("index", 0)).intValue(),
                        String.valueOf(m.getOrDefault("reason", ""))));
            }
        }
        return ra;
    }

    /**
     * ai-service chet thi KHONG duoc nuot thanh 200 rong. Cu dan phai biet la
     * chua dang ky duoc, khong phai tuong da xong.
     */
    private <T> T goiAi(java.util.function.Supplier<T> viec) {
        try {
            return viec.get();
        } catch (RestClientException e) {
            log.error("Goi ai-service that bai: {}", e.getMessage());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Dich vu nhan dien khuon mat tam thoi khong dung duoc, thu lai sau");
        }
    }
}
```

- [ ] **Step 6: Chạy test để xác nhận nó pass**

Chạy: `cd backend && ./mvnw -o -pl residence-service test -Dtest=FaceEnrollServiceTest`
Kết quả mong đợi: PASS 2/2

- [ ] **Step 7: Nối vào controller**

Trong `ResidentController.java`, thêm `FaceEnrollService` vào constructor, rồi thêm ba endpoint cạnh `/me/confirm-cccd`:

```java
    /**
     * Dang ky khuon mat: 3-5 anh. resident_id KHONG nhan tu client — lay tu
     * X-User-Id qua FaceEnrollService (xem chu thich bat bien an ninh o do).
     */
    @PostMapping(value = "/me/faces", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    FaceEnrollResult dangKyKhuonMat(@RequestHeader("X-User-Id") UUID userId,
                                    @RequestPart("images") List<MultipartFile> images) {
        return faces.dangKy(userId, images);
    }

    @GetMapping("/me/faces")
    FaceEnrollResult demKhuonMat(@RequestHeader("X-User-Id") UUID userId) {
        return faces.dem(userId);
    }

    @DeleteMapping("/me/faces")
    Map<String, Integer> xoaKhuonMat(@RequestHeader("X-User-Id") UUID userId) {
        return Map.of("deleted", faces.xoa(userId));
    }
```

Gateway **không cần sửa**: luật `/api/v1/residence/residents/me/**` đã cho `RESIDENT` (xem `SecurityConfig` dòng ~107).

- [ ] **Step 8: Kiểm chứng thật đầu-cuối**

Dựng hệ thống và gọi thật:

```bash
cd /Users/mac/smart-apartment-platform
(cd ai-service && FACE_PRELOAD=1 ./venv/bin/python -m uvicorn main:app --port 8000 &)
.claude/skills/run-smart-apartment-platform/dev.sh up
```

Đăng nhập lấy token của một tài khoản RESIDENT, rồi:

```bash
curl -s -X GET http://localhost:8080/api/v1/residence/residents/me/faces \
     -H "Authorization: Bearer <token-cu-dan>"
```

Kết quả mong đợi: `{"enrolled":0,"rejected":[],"qualityAvg":0.0,"enrolledAt":null}`

Dán output thật vào báo cáo. Nếu trả 404 "Chua co ho so cu dan" thì tài khoản đó chưa liên kết cư dân — chọn tài khoản khác, đừng sửa code.

- [ ] **Step 9: Commit**

```bash
git add backend/residence-service/src/main/java/vn/edu/srp/residence/FaceEnrollService.java \
        backend/residence-service/src/main/java/vn/edu/srp/residence/dto/FaceEnrollResult.java \
        backend/residence-service/src/main/java/vn/edu/srp/residence/ResidentController.java \
        backend/residence-service/src/main/resources/application.yml \
        backend/residence-service/src/test/java/vn/edu/srp/residence/FaceEnrollServiceTest.java \
        docker-compose.yml
git commit -m "feat:[BE][Residence] Cu dan dang ky khuon mat qua /residents/me/faces"
```

---

### Task 3: access — cột `match_score` và hằng số `FACE_SCAN`

**Files:**
- Create: `backend/access-service/src/main/resources/db/migration/V6__face_scan_score.sql`
- Modify: `backend/access-service/src/main/java/vn/edu/srp/access/AccessEvent.java`
- Modify: `backend/access-service/src/test/java/vn/edu/srp/access/AccessSchemaPersistenceTest.java`

**Interfaces:**
- Consumes: `AccessEvent` (hằng `DECISION_ALLOWED`, `DECISION_DENIED`, `SUBJECT_NAME_UNKNOWN` đã có từ kế hoạch 1)
- Produces:
  - `AccessEvent.ACCESS_METHOD_FACE_SCAN = "FACE_SCAN"`, `AccessEvent.SUBJECT_TYPE_RESIDENT = "RESIDENT"`, `AccessEvent.SUBJECT_TYPE_UNKNOWN = "UNKNOWN"`, `AccessEvent.IDENTIFIER_UNKNOWN = "UNKNOWN"`
  - `AccessEvent.faceScan(String identifier, String subjectName, String apartmentCode, String direction, String decision, String note, Float matchScore, String gate, UUID operatorId)`
  - `AccessEvent.getMatchScore() -> Float`

- [ ] **Step 1: Viết migration**

Tạo `V6__face_scan_score.sql`:

```sql
-- Diem giong nhau cua lan quet mat. CHI dong access_method = 'FACE_SCAN' moi dien.
--
-- Day la du lieu de ve duong FAR/FRR cho chuong thuc nghiem cua khoa luan, lay
-- thang tu nhat ky that chu khong phai tu mot bo test roi. Vi vay phai ghi diem
-- THAT ke ca khi rat thap — dung ep ve 0 cho nguoi la, neu khong phan bo diem
-- nguoi la tren bieu do se don thanh mot cot tai 0.
ALTER TABLE access_event ADD COLUMN match_score REAL;
```

**Không** thêm CHECK constraint cho `FACE_SCAN`: ràng buộc `access_tu_choi_phai_co_ly_do` ở `V5` cố ý chỉ áp cho `access_method = 'GATE_SCAN'`, và `FACE_SCAN` cũng nằm ngoài hai partial unique index "một mã một lần" — cư dân đi qua cổng nhiều lần mỗi ngày.

- [ ] **Step 2: Viết test thất bại**

Thêm vào `AccessSchemaPersistenceTest.java`:

```java
    @Test
    void face_scan_ghi_duoc_match_score_va_khong_dinh_rang_buoc_cua_gate_scan() {
        // FACE_SCAN nam NGOAI access_tu_choi_phai_co_ly_do (chi ap cho GATE_SCAN),
        // nen mot dong DENIED khong co note van luu duoc.
        AccessEvent su = AccessEvent.faceScan("a1b2c3d4-0000-0000-0000-000000000001",
                KHACH, CAN_HO, "IN", "DENIED", null, 0.1234f, "CONG_CHINH", null);

        accessEvents.saveAndFlush(su);

        assertThat(su.getMatchScore()).isEqualTo(0.1234f);
    }

    @Test
    void face_scan_di_qua_cong_nhieu_lan_deu_ghi_duoc() {
        // Hai partial unique index "mot ma mot lan" chi ap cho GATE_SCAN. Cu dan
        // di qua cong nhieu lan moi ngay nen FACE_SCAN phai nam ngoai.
        String ma = "a1b2c3d4-0000-0000-0000-000000000002";
        accessEvents.saveAndFlush(AccessEvent.faceScan(ma, KHACH, CAN_HO, "IN",
                "ALLOWED", null, 0.91f, "CONG_CHINH", null));
        accessEvents.saveAndFlush(AccessEvent.faceScan(ma, KHACH, CAN_HO, "IN",
                "ALLOWED", null, 0.93f, "CONG_CHINH", null));

        assertThat(accessEvents.findByIdentifier(ma)).hasSize(2);
    }
```

- [ ] **Step 3: Chạy test để xác nhận nó hỏng**

Chạy: `cd backend && ./mvnw -o -pl access-service test -Dtest=AccessSchemaPersistenceTest`
Kết quả mong đợi: FAIL — `cannot find symbol: method faceScan(...)`

- [ ] **Step 4: Thêm cột và factory vào `AccessEvent`**

Thêm hằng cạnh các hằng sẵn có:

```java
    /** Danh dau hang do luong quet mat ghi — xem FaceScanService. */
    static final String ACCESS_METHOD_FACE_SCAN = "FACE_SCAN";
    static final String SUBJECT_TYPE_RESIDENT = "RESIDENT";
    static final String SUBJECT_TYPE_UNKNOWN = "UNKNOWN";

    /** identifier la NOT NULL, nhung mat khong nhan ra thi chua biet la ai. */
    static final String IDENTIFIER_UNKNOWN = "UNKNOWN";
```

Thêm trường cạnh `gate`:

```java
    /** Diem giong nhau cua lan quet — chi FACE_SCAN dien (V6). */
    @Column(name = "match_score") private Float matchScore;
```

Thêm factory và getter:

```java
    /**
     * Ban ghi mot lan quet mat. Nhan ra ai thi identifier la resident_id; khong
     * nhan ra thi dung IDENTIFIER_UNKNOWN va subject_type UNKNOWN.
     *
     * <p>matchScore luon la diem THAT, ke ca khi rat thap — do la du lieu FAR/FRR.
     */
    public static AccessEvent faceScan(String identifier, String subjectName, String apartmentCode,
                                       String direction, String decision, String note,
                                       Float matchScore, String gate, UUID operatorId) {
        boolean nhanRa = identifier != null && !IDENTIFIER_UNKNOWN.equals(identifier);
        AccessEvent su = new AccessEvent(
                nhanRa ? SUBJECT_TYPE_RESIDENT : SUBJECT_TYPE_UNKNOWN,
                subjectName == null ? SUBJECT_NAME_UNKNOWN : subjectName,
                nhanRa ? identifier : IDENTIFIER_UNKNOWN,
                apartmentCode, ACCESS_METHOD_FACE_SCAN, direction, decision, note, operatorId);
        su.gate = gate;
        su.matchScore = matchScore;
        return su;
    }

    public Float getMatchScore() { return matchScore; }
```

- [ ] **Step 5: Chạy test để xác nhận nó pass**

Chạy: `cd backend && ./mvnw -o -pl access-service test -Dtest=AccessSchemaPersistenceTest`
Kết quả mong đợi: PASS tất cả (5 test cũ + 2 mới)

- [ ] **Step 6: Commit**

```bash
git add backend/access-service/src/main/resources/db/migration/V6__face_scan_score.sql \
        backend/access-service/src/main/java/vn/edu/srp/access/AccessEvent.java \
        backend/access-service/src/test/java/vn/edu/srp/access/AccessSchemaPersistenceTest.java
git commit -m "feat:[BE][Access] Cot match_score va ban ghi FACE_SCAN cho lan quet mat"
```

---

### Task 4: access — hàm quyết định thuần

**Files:**
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/FaceDecision.java`
- Create: `backend/access-service/src/test/java/vn/edu/srp/access/FaceDecisionTest.java`

**Interfaces:**
- Consumes: không có (hàm thuần, không phụ thuộc Spring/DB/mạng)
- Produces:
  - `enum FaceDecision.KetQua { CHO_PHEP, HOI_BAO_VE, TU_CHOI }`
  - `record FaceDecision.Nguong(double tuDongChoPhep, double hoiBaoVe, double liveness)`
  - `record FaceDecision.KetLuan(KetQua ketQua, String lyDo)`
  - `static KetLuan quyetDinh(String residentId, double similarity, double liveness, Nguong nguong)`

- [ ] **Step 1: Viết test thất bại**

Tạo `FaceDecisionTest.java`:

```java
package vn.edu.srp.access;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Hàm quyết định là hàm THUẦN nên test được bằng bảng đầu vào/kết quả, không cần
 * Spring, DB hay mạng. Bảng này chính là spec mục 5 viết lại thành test.
 */
class FaceDecisionTest {

    private static final FaceDecision.Nguong NGUONG =
            new FaceDecision.Nguong(0.55, 0.40, 0.60);

    private static final String AI_DO = "a1b2c3d4-0000-0000-0000-000000000001";

    @ParameterizedTest(name = "similarity={0} liveness={1} -> {2}")
    @CsvSource({
            // liveness duoi nguong -> TU CHOI bat ke similarity cao den dau
            "0.99, 0.10, TU_CHOI",
            "0.99, 0.59, TU_CHOI",
            "0.55, 0.00, TU_CHOI",
            // liveness dat, xet similarity
            "0.99, 0.95, CHO_PHEP",
            "0.55, 0.95, CHO_PHEP",
            "0.54, 0.95, HOI_BAO_VE",
            "0.40, 0.95, HOI_BAO_VE",
            "0.39, 0.95, TU_CHOI",
            "0.00, 0.95, TU_CHOI",
    })
    void bang_quyet_dinh_theo_spec_muc_5(double similarity, double liveness, String mongDoi) {
        FaceDecision.KetLuan kl = FaceDecision.quyetDinh(AI_DO, similarity, liveness, NGUONG);

        assertThat(kl.ketQua()).isEqualTo(FaceDecision.KetQua.valueOf(mongDoi));
    }

    @Test
    @DisplayName("liveness kiem TRUOC similarity: anh in cua cu dan that cho similarity rat cao")
    void liveness_kiem_truoc_similarity() {
        FaceDecision.KetLuan kl = FaceDecision.quyetDinh(AI_DO, 0.99, 0.05, NGUONG);

        assertThat(kl.ketQua()).isEqualTo(FaceDecision.KetQua.TU_CHOI);
        assertThat(kl.lyDo()).contains("anh gia");
    }

    @Test
    void khong_nhan_ra_ai_thi_tu_choi_du_liveness_cao() {
        FaceDecision.KetLuan kl = FaceDecision.quyetDinh(null, 0.0, 0.99, NGUONG);

        assertThat(kl.ketQua()).isEqualTo(FaceDecision.KetQua.TU_CHOI);
        assertThat(kl.lyDo()).contains("khong nhan ra");
    }

    @Test
    void moi_ket_qua_tu_choi_deu_co_ly_do_cu_the() {
        assertThat(FaceDecision.quyetDinh(AI_DO, 0.99, 0.1, NGUONG).lyDo()).isNotBlank();
        assertThat(FaceDecision.quyetDinh(AI_DO, 0.10, 0.9, NGUONG).lyDo()).isNotBlank();
        assertThat(FaceDecision.quyetDinh(null, 0.0, 0.9, NGUONG).lyDo()).isNotBlank();
    }
}
```

- [ ] **Step 2: Chạy test để xác nhận nó hỏng**

Chạy: `cd backend && ./mvnw -o -pl access-service test -Dtest=FaceDecisionTest`
Kết quả mong đợi: FAIL — `cannot find symbol: class FaceDecision`

- [ ] **Step 3: Viết `FaceDecision`**

Tạo `FaceDecision.java`:

```java
package vn.edu.srp.access;

/**
 * Quyet dinh cho mot khuon mat quet duoc tai cong (spec muc 5).
 *
 * <p>HAM THUAN: khong Spring, khong DB, khong mang. Nho vay bang quyet dinh test
 * duoc bang bang dau vao/ket qua trong vai mili giay, va chuong thuc nghiem cua
 * khoa luan hieu chinh nguong chi phai dung dung mot file.
 *
 * <p>ai-service KHONG ra quyet dinh — no chi tra similarity va liveness tho. Moi
 * chinh sach nam o day.
 */
final class FaceDecision {

    enum KetQua { CHO_PHEP, HOI_BAO_VE, TU_CHOI }

    /** Ba nguong doc tu application.yml, khong hard-code. */
    record Nguong(double tuDongChoPhep, double hoiBaoVe, double liveness) { }

    record KetLuan(KetQua ketQua, String lyDo) { }

    private FaceDecision() { }

    static KetLuan quyetDinh(String residentId, double similarity, double liveness, Nguong nguong) {
        // Liveness kiem TRUOC similarity. Mot anh in cua cu dan that se cho
        // similarity rat cao, nen xet similarity truoc la lam buoc chong gia
        // thanh vo nghia.
        if (liveness < nguong.liveness()) {
            return new KetLuan(KetQua.TU_CHOI,
                    "nghi ngo anh gia (liveness " + lamTron(liveness) + ")");
        }
        if (residentId == null) {
            return new KetLuan(KetQua.TU_CHOI, "khong nhan ra khuon mat nay");
        }
        if (similarity >= nguong.tuDongChoPhep()) {
            return new KetLuan(KetQua.CHO_PHEP, null);
        }
        if (similarity >= nguong.hoiBaoVe()) {
            return new KetLuan(KetQua.HOI_BAO_VE,
                    "diem giong nhau chua du chac (" + lamTron(similarity) + ")");
        }
        return new KetLuan(KetQua.TU_CHOI,
                "diem giong nhau qua thap (" + lamTron(similarity) + ")");
    }

    private static String lamTron(double x) {
        return String.format(java.util.Locale.ROOT, "%.4f", x);
    }
}
```

- [ ] **Step 4: Chạy test để xác nhận nó pass**

Chạy: `cd backend && ./mvnw -o -pl access-service test -Dtest=FaceDecisionTest`
Kết quả mong đợi: PASS 13 test (9 dòng bảng + 4 test riêng)

- [ ] **Step 5: Chứng minh test có tác dụng**

Đảo thứ tự: đưa khối kiểm `liveness` xuống **sau** khối `similarity >= tuDongChoPhep`. Chạy lại.
Kết quả mong đợi: `liveness_kiem_truoc_similarity` và 3 dòng bảng liveness-thấp ĐỎ.

Khôi phục bằng `git checkout -- backend/access-service/src/main/java/vn/edu/srp/access/FaceDecision.java` rồi chạy lại cho xanh. Ghi cả hai kết quả vào báo cáo.

- [ ] **Step 6: Commit**

```bash
git add backend/access-service/src/main/java/vn/edu/srp/access/FaceDecision.java \
        backend/access-service/src/test/java/vn/edu/srp/access/FaceDecisionTest.java
git commit -m "feat:[BE][Access] Ham quyet dinh thuan cho lan quet mat, lien ness kiem truoc"
```

---

### Task 5: access — chống ghi lặp 30 giây

**Files:**
- Modify: `backend/access-service/src/main/java/vn/edu/srp/access/AccessEventRepository.java`
- Create: `backend/access-service/src/test/java/vn/edu/srp/access/FaceDedupePersistenceTest.java`

**Interfaces:**
- Consumes: `AccessEvent.faceScan(...)`
- Produces: `AccessEventRepository.daGhiGanDay(String identifier, String gate, String direction, String decision, Instant tu) -> boolean`

> **Vì sao cần:** kiosk gửi ~2 khung/giây. Một người đứng trước camera 10 giây sinh **khoảng 20 dòng giống hệt nhau**. Không xử lý thì mỗi buổi demo đẻ ra hàng nghìn dòng vô nghĩa.
>
> Áp cho **cả dòng TỪ CHỐI**. Lý lẽ "mọi lần từ chối đều phải ghi" của `ScanService` không chuyển sang đây được: ở đó mỗi lần quét là một *hành động của con người*, còn kiosk tự bắn. Đánh đổi: hai người lạ ở cùng cổng trong cùng 30 giây gộp thành một dòng — không tránh được nếu không có theo vết đa khung.

- [ ] **Step 1: Viết test thất bại**

Tạo `FaceDedupePersistenceTest.java` — copy khối `@DynamicPropertySource` từ `AccessSchemaPersistenceTest.java` trong cùng thư mục, rồi:

```java
    @Autowired
    private AccessEventRepository events;

    private static final String MA = "a1b2c3d4-0000-0000-0000-0000000000aa";

    private void ghi(String decision, Instant luc) {
        AccessEvent su = AccessEvent.faceScan(MA, "Nguyen Van A", "A1-101", "IN",
                decision, decision.equals("DENIED") ? "ly do" : null, 0.9f, "CONG_CHINH", null);
        events.saveAndFlush(su);
        // occurredAt dat trong constructor, chinh lai bang SQL de mo phong qua khu
        events.getEntityManager(); // khong dung — xem Step 3
    }

    @Test
    void trong_cua_so_30s_cung_ma_cung_cong_cung_chieu_cung_ket_qua_thi_bao_da_ghi() {
        events.saveAndFlush(AccessEvent.faceScan(MA, "A", "A1-101", "IN",
                "ALLOWED", null, 0.9f, "CONG_CHINH", null));

        boolean da = events.daGhiGanDay(MA, "CONG_CHINH", "IN", "ALLOWED",
                Instant.now().minusSeconds(30));

        assertThat(da).isTrue();
    }

    @Test
    void khac_chieu_thi_khong_tinh_la_trung() {
        events.saveAndFlush(AccessEvent.faceScan(MA, "A", "A1-101", "IN",
                "ALLOWED", null, 0.9f, "CONG_CHINH", null));

        assertThat(events.daGhiGanDay(MA, "CONG_CHINH", "OUT", "ALLOWED",
                Instant.now().minusSeconds(30))).isFalse();
    }

    @Test
    void khac_ket_qua_thi_khong_tinh_la_trung() {
        events.saveAndFlush(AccessEvent.faceScan(MA, "A", "A1-101", "IN",
                "ALLOWED", null, 0.9f, "CONG_CHINH", null));

        assertThat(events.daGhiGanDay(MA, "CONG_CHINH", "IN", "DENIED",
                Instant.now().minusSeconds(30))).isFalse();
    }

    @Test
    void ngoai_cua_so_thi_ghi_lai_binh_thuong() {
        events.saveAndFlush(AccessEvent.faceScan(MA, "A", "A1-101", "IN",
                "ALLOWED", null, 0.9f, "CONG_CHINH", null));

        // Cua so bat dau o TUONG LAI -> dong vua ghi nam ngoai
        assertThat(events.daGhiGanDay(MA, "CONG_CHINH", "IN", "ALLOWED",
                Instant.now().plusSeconds(5))).isFalse();
    }

    @Test
    void bang_rong_thi_khong_co_gi_trung() {
        assertThat(events.daGhiGanDay(MA, "CONG_CHINH", "IN", "ALLOWED",
                Instant.now().minusSeconds(30))).isFalse();
    }
```

Xoá hàm `ghi(...)` ở trên — nó chỉ là phác thảo, các test dùng `events.saveAndFlush` trực tiếp.

- [ ] **Step 2: Chạy test để xác nhận nó hỏng**

Chạy: `cd backend && ./mvnw -o -pl access-service test -Dtest=FaceDedupePersistenceTest`
Kết quả mong đợi: FAIL — `cannot find symbol: method daGhiGanDay(...)`

- [ ] **Step 3: Thêm truy vấn vào repository**

Trong `AccessEventRepository.java`:

```java
    /**
     * Da co dong FACE_SCAN giong het trong cua so chua?
     *
     * <p>Kiosk ban ~2 khung/giay nen mot nguoi dung 10 giay sinh khoang 20 dong
     * giong het nhau. Loc theo ca bon: ma, cong, chieu, va KET QUA — doi ket qua
     * (vd tu DENIED sang ALLOWED) la mot su kien that, phai ghi.
     *
     * <p>Chi dem dong FACE_SCAN: luong quet ma khach (GATE_SCAN) va luong verify
     * cua bao ve dung chung bang nay nhung co quy tac ghi rieng.
     */
    @Query("select count(e) > 0 from AccessEvent e "
         + "where e.accessMethod = 'FACE_SCAN' and e.identifier = :ma "
         + "and e.gate = :cong and e.direction = :chieu and e.decision = :ketQua "
         + "and e.occurredAt >= :tu")
    boolean daGhiGanDay(@Param("ma") String identifier, @Param("cong") String gate,
                        @Param("chieu") String direction, @Param("ketQua") String decision,
                        @Param("tu") Instant tu);
```

Thêm import `org.springframework.data.jpa.repository.Query`, `org.springframework.data.repository.query.Param`, `java.time.Instant`.

- [ ] **Step 4: Chạy test để xác nhận nó pass**

Chạy: `cd backend && ./mvnw -o -pl access-service test -Dtest=FaceDedupePersistenceTest`
Kết quả mong đợi: PASS 5/5

- [ ] **Step 5: Commit**

```bash
git add backend/access-service/src/main/java/vn/edu/srp/access/AccessEventRepository.java \
        backend/access-service/src/test/java/vn/edu/srp/access/FaceDedupePersistenceTest.java
git commit -m "feat:[BE][Access] Chong ghi lap 30s cho lan quet mat"
```

---

### Task 6: access — hai endpoint quét mặt

**Files:**
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/FaceScanService.java`
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/FaceScanController.java`
- Modify: `backend/access-service/src/main/java/vn/edu/srp/access/AccessDto.java`
- Modify: `backend/access-service/src/main/resources/application.yml`
- Modify: `docker-compose.yml`
- Create: `backend/access-service/src/test/java/vn/edu/srp/access/FaceScanServiceTest.java`

**Interfaces:**
- Consumes: `FaceDecision.quyetDinh(...)`, `AccessEvent.faceScan(...)`, `AccessEventRepository.daGhiGanDay(...)`
- Produces:
  - `AccessDto.FaceResult(int[] bbox, String residentId, double similarity, double liveness, String decision, String reason, String pendingId)`
  - `FaceScanService.MatNhanDuoc(int[] bbox, String residentId, double similarity, double liveness)`
  - `FaceScanService.nhanDang(byte[] anh, String tenFile, String gate, String direction) -> List<FaceResult>`
  - `FaceScanService.xacNhan(UUID pendingId, boolean choPhep, UUID operatorId) -> FaceResult`
  - `POST /security/face/identify` — multipart `image` + form `gate`, `direction`
  - `POST /security/face/confirm` — JSON `{pendingId, allow}`

> **`FaceResult` cố ý KHÔNG có `fullName`/`apartmentCode`.** `ai-service` chỉ trả `resident_id`; access-service muốn có tên thì phải gọi sang residence-service — **mỗi khung hình một lần, ở 2 khung/giây**. Không đáng. Kiosk (kế hoạch 3) tự tra tên một lần cho mỗi cư dân nhận ra được qua `/security/residents` sẵn có rồi nhớ lại.
>
> **Giới hạn đi kèm:** vì vậy dòng `access_event` của `FACE_SCAN` có `subject_name = 'KHONG XAC DINH'`, dù `identifier` là `resident_id` thật. Báo cáo muốn hiện tên thì join theo `identifier`. Ghi vào phần hạn chế của khóa luận; sửa được bằng một bản sao cục bộ `resident_read` ở access-service (cùng khuôn `visitor_read`) nếu sau này cần.

- [ ] **Step 1: Thêm cấu hình**

`access-service/src/main/resources/application.yml`, cạnh `services.residence-uri`:

```yaml
  ai-uri: ${AI_SERVICE_URI:http://localhost:8000}

face:
  threshold:
    auto-allow: 0.55
    ask-guard: 0.40
    liveness: 0.60
  dedupe-window-seconds: 30
  ai-timeout-ms: 2000
  pending-ttl-seconds: 120
```

`docker-compose.yml`, khối `access-service`:

```yaml
      AI_SERVICE_URI: http://ai-service:8000
```

- [ ] **Step 2: Viết test thất bại**

Tạo `FaceScanServiceTest.java`. Dùng `@Spy` để chặn đúng một chỗ — lời gọi mạng sang ai-service — còn toàn bộ logic quyết định, chống lặp và ghi log đều chạy thật:

```java
package vn.edu.srp.access;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FaceScanServiceTest {

    @Mock AccessEventRepository events;
    @Spy @InjectMocks FaceScanService service;

    private static final String MA_CU_DAN = "a1b2c3d4-0000-0000-0000-000000000001";
    private static final byte[] ANH = "khong-phai-anh-that".getBytes();

    @BeforeEach
    void datNguong() {
        // @Value khong chay trong test thuan Mockito nen phai dat tay.
        ReflectionTestUtils.setField(service, "nguongChoPhep", 0.55);
        ReflectionTestUtils.setField(service, "nguongHoiBaoVe", 0.40);
        ReflectionTestUtils.setField(service, "nguongLiveness", 0.60);
        ReflectionTestUtils.setField(service, "cuaSoChongLapGiay", 30L);
        ReflectionTestUtils.setField(service, "ttlChoXacNhanGiay", 120L);
    }

    /** Gia dung MOT cho: loi goi mang sang ai-service. Con lai chay that. */
    private void aiTraVe(FaceScanService.MatNhanDuoc... mat) {
        doReturn(List.of(mat)).when(service).goiAiNhanDang(any(), anyString());
    }

    private static FaceScanService.MatNhanDuoc mat(String residentId, double similarity,
                                                   double liveness) {
        return new FaceScanService.MatNhanDuoc(new int[]{10, 20, 100, 120},
                residentId, similarity, liveness);
    }

    private AccessEvent daGhi() {
        ArgumentCaptor<AccessEvent> bat = ArgumentCaptor.forClass(AccessEvent.class);
        verify(events).saveAndFlush(bat.capture());
        return bat.getValue();
    }

    // --- tren nguong ------------------------------------------------------

    @Test
    void tren_nguong_thi_ALLOWED_va_ghi_access_event() {
        aiTraVe(mat(MA_CU_DAN, 0.91, 0.99));
        when(events.daGhiGanDay(anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(false);

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        assertThat(kq).hasSize(1);
        assertThat(kq.get(0).decision()).isEqualTo("ALLOWED");
        assertThat(kq.get(0).pendingId()).isNull();
        AccessEvent su = daGhi();
        assertThat(su.getDecision()).isEqualTo("ALLOWED");
        assertThat(su.getIdentifier()).isEqualTo(MA_CU_DAN);
        assertThat(su.getAccessMethod()).isEqualTo("FACE_SCAN");
    }

    // --- vung giua --------------------------------------------------------

    @Test
    @DisplayName("vung giua thi PENDING va CHUA ghi access_event")
    void vung_giua_thi_PENDING_va_chua_ghi() {
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        assertThat(kq.get(0).decision()).isEqualTo("PENDING");
        assertThat(kq.get(0).pendingId()).isNotBlank();
        // Chua ai chot thi chua co su kien ra vao nao xay ra.
        verify(events, never()).saveAndFlush(any());
    }

    // --- duoi nguong ------------------------------------------------------

    @Test
    void duoi_nguong_thi_DENIED_kem_ly_do() {
        aiTraVe(mat(MA_CU_DAN, 0.12, 0.99));
        when(events.daGhiGanDay(anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(false);

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        assertThat(kq.get(0).decision()).isEqualTo("DENIED");
        assertThat(kq.get(0).reason()).isNotBlank();
        assertThat(daGhi().getNote()).isNotBlank();
    }

    @Test
    @DisplayName("liveness thap thi DENIED du similarity rat cao (anh in cua cu dan that)")
    void liveness_thap_thang_similarity() {
        aiTraVe(mat(MA_CU_DAN, 0.99, 0.05));
        when(events.daGhiGanDay(anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(false);

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        assertThat(kq.get(0).decision()).isEqualTo("DENIED");
        assertThat(kq.get(0).reason()).contains("anh gia");
    }

    @Test
    void khong_nhan_ra_ai_thi_ghi_UNKNOWN() {
        aiTraVe(mat(null, 0.0, 0.99));
        when(events.daGhiGanDay(anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(false);

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        assertThat(kq.get(0).decision()).isEqualTo("DENIED");
        assertThat(kq.get(0).residentId()).isNull();
        AccessEvent su = daGhi();
        assertThat(su.getIdentifier()).isEqualTo("UNKNOWN");
        assertThat(su.getSubjectType()).isEqualTo("UNKNOWN");
    }

    // --- chong lap --------------------------------------------------------

    @Test
    void trong_cua_so_chong_lap_thi_khong_ghi_them_nhung_van_tra_ket_qua() {
        aiTraVe(mat(MA_CU_DAN, 0.91, 0.99));
        when(events.daGhiGanDay(anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(true);

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        assertThat(kq.get(0).decision()).isEqualTo("ALLOWED");   // kiosk van thay ket qua
        verify(events, never()).saveAndFlush(any());             // nhung khong ghi them dong
    }

    // --- match_score ------------------------------------------------------

    @Test
    @DisplayName("match_score ghi diem THAT ke ca khi rat thap — du lieu FAR/FRR")
    void match_score_la_diem_that() {
        aiTraVe(mat(MA_CU_DAN, 0.0123, 0.99));
        when(events.daGhiGanDay(anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(false);

        service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        assertThat(daGhi().getMatchScore()).isEqualTo(0.0123f);
    }

    // --- nhieu mat trong mot khung ----------------------------------------

    @Test
    void nhieu_mat_trong_mot_khung_thi_moi_mat_mot_ket_qua() {
        aiTraVe(mat(MA_CU_DAN, 0.91, 0.99), mat(null, 0.0, 0.99));
        when(events.daGhiGanDay(anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(false);

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        assertThat(kq).hasSize(2);
        assertThat(kq.get(0).decision()).isEqualTo("ALLOWED");
        assertThat(kq.get(1).decision()).isEqualTo("DENIED");
    }

    // --- bao ve xac nhan --------------------------------------------------

    @Test
    void bao_ve_xac_nhan_cho_phep_thi_ghi_access_event_voi_operator_id() {
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));
        String pendingId = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN")
                .get(0).pendingId();
        UUID baoVe = UUID.randomUUID();

        var kq = service.xacNhan(UUID.fromString(pendingId), true, baoVe);

        assertThat(kq.decision()).isEqualTo("ALLOWED");
        AccessEvent su = daGhi();
        assertThat(su.getOperatorId()).isEqualTo(baoVe);
        assertThat(su.getMatchScore()).isEqualTo(0.47f);   // diem DA LUU phia may chu
    }

    @Test
    void bao_ve_tu_choi_thi_ghi_DENIED() {
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));
        String pendingId = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN")
                .get(0).pendingId();

        var kq = service.xacNhan(UUID.fromString(pendingId), false, UUID.randomUUID());

        assertThat(kq.decision()).isEqualTo("DENIED");
        assertThat(daGhi().getNote()).isNotBlank();
    }

    @Test
    void pendingId_khong_ton_tai_thi_404() {
        assertThatThrownBy(() -> service.xacNhan(UUID.randomUUID(), true, UUID.randomUUID()))
                .isInstanceOf(AccessApiException.class)
                .hasMessageContaining("khong con hieu luc");
    }

    @Test
    @DisplayName("mot pendingId chi dung duoc MOT lan")
    void pendingId_dung_mot_lan() {
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));
        UUID pendingId = UUID.fromString(service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN")
                .get(0).pendingId());
        service.xacNhan(pendingId, true, UUID.randomUUID());

        assertThatThrownBy(() -> service.xacNhan(pendingId, true, UUID.randomUUID()))
                .isInstanceOf(AccessApiException.class);
    }
}
```

> **Test quan trọng nhất về an ninh là `bao_ve_xac_nhan_...`:** `xacNhan` chỉ nhận `pendingId` và `allow`, **không** nhận similarity/liveness. Điểm ghi vào nhật ký đọc từ trạng thái đã lưu phía máy chủ. Kiosk là một trang web chạy trên máy ở sảnh — không tin được.

- [ ] **Step 3: Chạy test để xác nhận nó hỏng**

Chạy: `cd backend && ./mvnw -o -pl access-service test -Dtest=FaceScanServiceTest`
Kết quả mong đợi: FAIL — `cannot find symbol: class FaceScanService`

- [ ] **Step 4: Viết `FaceScanService`**

Tạo `FaceScanService.java`:

```java
package vn.edu.srp.access;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Quet mat tai cong: nhan dang, ra quyet dinh, ghi nhat ky.
 *
 * <p>Day la NOI DUY NHAT ra quyet dinh cho vao hay chan. ai-service chi tra
 * similarity va liveness tho; moi nguong nam o day va deu cau hinh duoc.
 *
 * <p>Kiosk KHONG duoc tu quyet: no gui khung hinh len va nhan ket qua ve. Khi roi
 * vao vung giua, diem duoc luu PHIA MAY CHU va bao ve chi gui lai mot pendingId —
 * kiosk khong the tu bao "toi duoc 0.99 diem".
 */
@Service
public class FaceScanService {

    private static final Logger log = LoggerFactory.getLogger(FaceScanService.class);

    /** Mot khuon mat ai-service nhan duoc trong khung hinh. */
    public record MatNhanDuoc(int[] bbox, String residentId, double similarity, double liveness) { }

    /** Trang thai cho bao ve chot, giu trong bo nho. */
    private record ChoXacNhan(String residentId, String gate, String direction,
                              double similarity, double liveness, Instant taoLuc) { }

    private final AccessEventRepository events;
    private final RestClient aiClient = RestClient.create();
    private final Map<UUID, ChoXacNhan> dangCho = new ConcurrentHashMap<>();

    @Value("${services.ai-uri:http://localhost:8000}")
    private String aiUri;
    @Value("${face.threshold.auto-allow:0.55}")
    private double nguongChoPhep;
    @Value("${face.threshold.ask-guard:0.40}")
    private double nguongHoiBaoVe;
    @Value("${face.threshold.liveness:0.60}")
    private double nguongLiveness;
    @Value("${face.dedupe-window-seconds:30}")
    private long cuaSoChongLapGiay;
    @Value("${face.pending-ttl-seconds:120}")
    private long ttlChoXacNhanGiay;

    FaceScanService(AccessEventRepository events) {
        this.events = events;
    }

    // --- nhan dang --------------------------------------------------------

    public List<AccessDto.FaceResult> nhanDang(byte[] anh, String tenFile,
                                               String gate, String direction) {
        FaceDecision.Nguong nguong =
                new FaceDecision.Nguong(nguongChoPhep, nguongHoiBaoVe, nguongLiveness);

        List<AccessDto.FaceResult> ra = new ArrayList<>();
        for (MatNhanDuoc m : goiAiNhanDang(anh, tenFile)) {
            FaceDecision.KetLuan kl =
                    FaceDecision.quyetDinh(m.residentId(), m.similarity(), m.liveness(), nguong);

            String pendingId = null;
            String decision;
            if (kl.ketQua() == FaceDecision.KetQua.HOI_BAO_VE) {
                // CHUA ghi access_event: chua ai chot thi chua co su kien ra vao nao.
                UUID khoa = UUID.randomUUID();
                dangCho.put(khoa, new ChoXacNhan(m.residentId(), gate, direction,
                        m.similarity(), m.liveness(), Instant.now()));
                donChoXacNhanHetHan();
                pendingId = khoa.toString();
                decision = "PENDING";
            } else {
                decision = kl.ketQua() == FaceDecision.KetQua.CHO_PHEP ? "ALLOWED" : "DENIED";
                ghiNeuChuaTrung(m.residentId(), gate, direction, decision, kl.lyDo(),
                        (float) m.similarity(), null);
            }

            ra.add(new AccessDto.FaceResult(m.bbox(), m.residentId(),
                    lamTron(m.similarity()), lamTron(m.liveness()),
                    decision, kl.lyDo(), pendingId));
        }
        return ra;
    }

    // --- bao ve chot ------------------------------------------------------

    public AccessDto.FaceResult xacNhan(UUID pendingId, boolean choPhep, UUID operatorId) {
        ChoXacNhan cho = dangCho.remove(pendingId);   // dung MOT lan
        if (cho == null || hetHan(cho)) {
            throw new AccessApiException(HttpStatus.NOT_FOUND,
                    "Luot quet nay khong con hieu luc, moi quet lai");
        }

        String decision = choPhep ? "ALLOWED" : "DENIED";
        String lyDo = choPhep ? null : "bao ve tu choi sau khi doi chieu";
        // Diem lay tu trang thai DA LUU phia may chu, khong phai tu kiosk gui len.
        ghiNeuChuaTrung(cho.residentId(), cho.gate(), cho.direction(), decision, lyDo,
                (float) cho.similarity(), operatorId);

        return new AccessDto.FaceResult(null, cho.residentId(),
                lamTron(cho.similarity()), lamTron(cho.liveness()), decision, lyDo, null);
    }

    // --- phu tro ----------------------------------------------------------

    /**
     * Ghi mot dong nhat ky, tru khi da co dong giong het trong cua so chong lap.
     *
     * <p>Kiosk ban ~2 khung/giay nen mot nguoi dung 10 giay sinh khoang 20 dong
     * giong het. Ap cho CA dong tu choi — ly le "moi lan tu choi deu phai ghi" cua
     * ScanService khong chuyen sang day duoc, vi o do moi lan quet la mot hanh
     * dong cua con nguoi con o day kiosk tu ban.
     */
    private void ghiNeuChuaTrung(String residentId, String gate, String direction,
                                 String decision, String lyDo, Float diem, UUID operatorId) {
        String ma = residentId == null ? AccessEvent.IDENTIFIER_UNKNOWN : residentId;
        Instant tu = Instant.now().minusSeconds(cuaSoChongLapGiay);
        if (events.daGhiGanDay(ma, gate, direction, decision, tu)) {
            return;
        }
        events.saveAndFlush(AccessEvent.faceScan(ma, null, null, direction,
                decision, lyDo, diem, gate, operatorId));
    }

    private boolean hetHan(ChoXacNhan cho) {
        return cho.taoLuc().isBefore(Instant.now().minusSeconds(ttlChoXacNhanGiay));
    }

    /** Don rac ngay trong luong ghi, khoi can mot job nen rieng. */
    private void donChoXacNhanHetHan() {
        dangCho.entrySet().removeIf(e -> hetHan(e.getValue()));
    }

    private static double lamTron(double x) {
        return Math.round(x * 10000d) / 10000d;
    }

    /**
     * Goi ai-service. Tach thanh phuong thuc rieng de test @Spy chan dung MOT cho
     * nay, con toan bo logic quyet dinh, chong lap va ghi log deu chay that.
     *
     * <p>ai-service chet -> FAIL-CLOSED: nem loi, KHONG tu cho qua va KHONG ghi
     * access_event (khong co danh tinh thi khong co gi de ghi). Kiosk hien loi de
     * bao ve chuyen sang quy trinh tay.
     */
    @SuppressWarnings("unchecked")
    List<MatNhanDuoc> goiAiNhanDang(byte[] anh, String tenFile) {
        MultiValueMap<String, Object> than = new LinkedMultiValueMap<>();
        than.add("image", new ByteArrayResource(anh) {
            @Override public String getFilename() { return tenFile; }
        });

        Map<String, Object> kq;
        try {
            kq = aiClient.post()
                    .uri(aiUri + "/api/v1/ai/face/identify")
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(than)
                    .retrieve()
                    .body(Map.class);
        } catch (RestClientException e) {
            log.error("Goi ai-service nhan dang that bai: {}", e.getMessage());
            throw new AccessApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Dich vu nhan dien khuon mat khong phan hoi — chuyen sang kiem tra tay");
        }

        List<MatNhanDuoc> ra = new ArrayList<>();
        Object tho = kq == null ? null : kq.get("faces");
        if (!(tho instanceof List<?> ds)) return ra;
        for (Object o : ds) {
            if (!(o instanceof Map<?, ?> m)) continue;
            List<?> box = m.get("bbox") instanceof List<?> b ? b : List.of(0, 0, 0, 0);
            int[] bbox = new int[4];
            for (int i = 0; i < 4 && i < box.size(); i++) {
                bbox[i] = ((Number) box.get(i)).intValue();
            }
            Object rid = m.get("resident_id");
            ra.add(new MatNhanDuoc(bbox,
                    rid == null ? null : String.valueOf(rid),
                    ((Number) m.getOrDefault("similarity", 0)).doubleValue(),
                    ((Number) m.getOrDefault("liveness", 0)).doubleValue()));
        }
        return ra;
    }
}
```

Thêm vào `AccessDto.java`:

```java
    /** Mot khuon mat trong khung hinh kiosk gui len. pendingId chi co khi PENDING. */
    public record FaceResult(int[] bbox, String residentId, double similarity, double liveness,
                             String decision, String reason, String pendingId) { }
```

- [ ] **Step 5: Viết controller**

Tạo `FaceScanController.java`, `@RequestMapping("/security/face")`, hai endpoint như mục Interfaces. Lấy `operatorId` từ header `X-User-Id`.

Gateway **không cần sửa**: `/api/v1/access/**` đã yêu cầu `hasRole("SECURITY")`.

- [ ] **Step 6: Chạy test để xác nhận nó pass**

Chạy: `cd backend && ./mvnw -o -pl access-service test`
Kết quả mong đợi: toàn bộ module PASS, không test cũ nào hỏng.

- [ ] **Step 7: Commit**

```bash
git add backend/access-service/src/main/java/vn/edu/srp/access/FaceScanService.java \
        backend/access-service/src/main/java/vn/edu/srp/access/FaceScanController.java \
        backend/access-service/src/main/java/vn/edu/srp/access/AccessDto.java \
        backend/access-service/src/main/resources/application.yml \
        backend/access-service/src/test/java/vn/edu/srp/access/FaceScanServiceTest.java \
        docker-compose.yml
git commit -m "feat:[BE][Access] Hai endpoint quet mat: nhan dang va bao ve xac nhan"
```

---

### Task 7: gateway — khoá phân quyền đường mới

**Files:**
- Modify: `backend/api-gateway/src/test/java/vn/edu/srp/gateway/GatewayErrorTest.java`

**Interfaces:**
- Consumes: luật `SecurityConfig` sẵn có
- Produces: không có mã sản xuất mới — task này **chỉ thêm test**

> Cả hai nhóm endpoint mới đều đã được luật sẵn có phủ: `/residents/me/**` cho `RESIDENT`, `/api/v1/access/**` cho `SECURITY`. Nhưng không có test nào khoá điều đó lại, nên một lần dọn dẹp `SecurityConfig` sau này có thể mở toang mà không ai biết.

- [ ] **Step 1: Thêm test**

Trong `GatewayErrorTest.java`, theo đúng khuôn các test sẵn có:

```java
    @Test
    @DisplayName("cu dan goi duoc /residents/me/faces cua chinh minh")
    void residentReachesOwnFaces() { /* Bearer hop-le-cudan -> KHONG phai 403 */ }

    @Test
    @DisplayName("cu dan KHONG goi duoc /security/face/identify -> 403")
    void residentCannotReachFaceScan() { /* Bearer hop-le-cudan -> 403 */ }

    @Test
    @DisplayName("bao ve goi duoc /security/face/identify")
    void guardReachesFaceScan() { /* Bearer hop-le-baove -> KHONG phai 403 */ }
```

Kiểm token nào có sẵn trong file (`hop-le-cudan`, `hop-le-admin`, …); thiếu vai trò SECURITY thì thêm theo đúng cách file đang sinh token.

- [ ] **Step 2: Chạy và chứng minh test có tác dụng**

Chạy: `cd backend && ./mvnw -o -pl api-gateway test`
Kết quả mong đợi: PASS.

Rồi xoá tạm luật `/api/v1/residence/residents/me` khỏi `SecurityConfig`, chạy lại, xác nhận `residentReachesOwnFaces` ĐỎ. Khôi phục bằng `git checkout --`. Ghi cả hai kết quả vào báo cáo.

- [ ] **Step 3: Commit**

```bash
git add backend/api-gateway/src/test/java/vn/edu/srp/gateway/GatewayErrorTest.java
git commit -m "test:[Gateway] Khoa phan quyen hai nhom endpoint khuon mat"
```

---

### Task 8: chạy thật đầu-cuối

**Files:** không sửa mã. Task này chứng minh cả chuỗi sống.

- [ ] **Step 1: Dựng đủ**

```bash
cd /Users/mac/smart-apartment-platform
(cd ai-service && FACE_PRELOAD=1 ./venv/bin/python -m uvicorn main:app --port 8000 &)
.claude/skills/run-smart-apartment-platform/dev.sh up
.claude/skills/run-smart-apartment-platform/dev.sh smoke
```

Kết quả mong đợi: `SMOKE PASS`.

- [ ] **Step 2: Đăng ký khuôn mặt qua gateway bằng ảnh thật**

Dùng ảnh mẫu có sẵn ở `ai-service/tests/fixtures/nguoi_a_1.jpg` và `nguoi_a_2.jpg` (nếu chưa có thì chụp thêm — xem `tests/fixtures/README.md`). Lấy token RESIDENT rồi:

```bash
curl -s -X POST http://localhost:8080/api/v1/residence/residents/me/faces \
  -H "Authorization: Bearer <token-cu-dan>" \
  -F "images=@ai-service/tests/fixtures/nguoi_a_1.jpg" \
  -F "images=@ai-service/tests/fixtures/nguoi_a_2.jpg" \
  -F "images=@ai-service/tests/fixtures/nguoi_a_1.jpg"
```

Dán output thật. Rồi `GET` lại để xác nhận `enrolled` khớp.

- [ ] **Step 3: Quét mặt qua gateway**

Lấy token SECURITY:

```bash
curl -s -X POST http://localhost:8080/api/v1/access/security/face/identify \
  -H "Authorization: Bearer <token-bao-ve>" \
  -F "image=@ai-service/tests/fixtures/nguoi_a_1.jpg" \
  -F "gate=CONG_CHINH" -F "direction=IN"
```

Kết quả mong đợi: một khuôn mặt, `residentId` khớp cư dân vừa đăng ký, `decision` là `ALLOWED`.

- [ ] **Step 4: Xác nhận nhật ký đã ghi**

```bash
docker exec srp-postgres psql -U srp_admin -d srp -c \
  "select subject_type, identifier, direction, decision, round(match_score::numeric,4) as diem, gate, occurred_at from access.access_event where access_method='FACE_SCAN' order by occurred_at desc limit 5;"
```

Dán bảng thật vào báo cáo.

- [ ] **Step 5: Chứng minh chống ghi lặp hoạt động**

Gọi lại Step 3 **ba lần liên tiếp trong vòng 30 giây**, rồi đếm lại:

```bash
docker exec srp-postgres psql -U srp_admin -d srp -tAc \
  "select count(*) from access.access_event where access_method='FACE_SCAN';"
```

Kết quả mong đợi: số dòng **không tăng** sau ba lần gọi thêm. Dán số trước/sau.

- [ ] **Step 6: Chứng minh chống giả mạo chặn được ảnh in**

Dùng `ai-service/tests/fixtures/anh_in_a.jpg` nếu đã có. Gọi `identify` với ảnh đó.
Kết quả mong đợi: `decision` là `DENIED`, `reason` chứa `anh gia`.

Nếu chưa có ảnh đó thì ghi rõ vào báo cáo là **chưa kiểm chứng được**, đừng bỏ qua im lặng.

- [ ] **Step 7: Commit báo cáo (nếu có sửa gì)**

Task này thường không sinh commit. Nếu phải sửa gì để chạy được, commit riêng và ghi rõ lý do.

---

## Xong kế hoạch 2 thì có gì

Cư dân đăng ký khuôn mặt qua cổng cư dân (API), bảo vệ quét mặt tại cổng và hệ thống tự quyết định, mọi lượt đều vào `access_event` kèm `match_score` để vẽ FAR/FRR.

Chưa có: **giao diện**. Màn đăng ký trong trang hồ sơ cư dân và màn kiosk cho bảo vệ là kế hoạch 3.
