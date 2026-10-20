# Tuần tra — Sprint 2: Checklist tuần tra & báo cáo Excel — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Bảo vệ trong ca thấy checklist điểm kiểm tra của khu vực mình, đánh dấu OK hoặc Có vấn đề (bắt buộc ghi chú + ảnh); hệ thống tổng hợp báo cáo theo ca và xuất Excel.

**Architecture:** Thêm vào package `vn.edu.srp.access.patrol`: bảng `ket_qua_kiem_tra` (V13), `PatrolGuardService` + `PatrolGuardController` (`/security/patrol/me/**`, người gọi lấy từ header `X-User-Id` do gateway đặt), `PatrolReportService` + `PatrolExcelExporter` + `PatrolReportController` (`/security/patrol/reports/**`, phạm vi lọc theo `X-Roles`). `CaTrucClock` thành bean (khoảng dư `patrol.grace-minutes`). Gateway mở `GET /reports/**` cho ADMIN/MANAGER/SECURITY. Frontend: tab bảo vệ `/security/tuan-tra`, trang `/patrol-reports`, trang `/xem-anh` (mở ảnh kèm token, đích của link trong Excel).

**Tech Stack:** Spring Boot 3.5 / JDK 21, JPA, Flyway, Apache POI 5.5.1 (`poi-ooxml`, có sẵn trong `~/.m2`); React + TypeScript + Vite.

Spec: `docs/superpowers/specs/2026-10-20-tuan-tra-ca-truc-design.md` (mục 3, 4 Q1–Q3, 5, 6, 7, 9 Sprint 2). Sprint 1: `docs/superpowers/plans/2026-10-20-tuan-tra-sprint-1.md`.

## Global Constraints

- Worktree backend: `/Users/mac/smart-apartment-platform/.claude/worktrees/feat+tuan-tra`; frontend: `/Users/mac/smart-apartment-platform/.claude/worktrees/fe-tuan-tra`. Nhánh `feat/tuan-tra` ở cả hai repo. Mọi lệnh chạy trong worktree, KHÔNG `cd` về checkout chính.
- Migration sprint này là **`V13__tuan_tra_ket_qua.sql`** (V12 là sprint 1).
- **KHÔNG chạy test hay service của worktree trên DB chung `srp`.** Mọi test access-service: `TEST_DB_URL=jdbc:postgresql://localhost:55432/srp_tuantra_test JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service ...` (từ `backend/`). Sau mỗi task chạm DB, kiểm `docker exec srp-postgres psql -U srp_admin -d srp -tAc "select max(version::int) from access.flyway_schema_history"` vẫn in `11`.
- Múi giờ nghiệp vụ: `Asia/Ho_Chi_Minh` (`CaTrucClock.VN`).
- **Q1 — Đang trong ca:** `now` (giờ VN) nằm trong `[bắt đầu − dư, kết thúc + dư]`, dư = `patrol.grace-minutes`, mặc định **15**. `ngay` của phân công là ngày BẮT ĐẦU ca.
- **Q2 — Đánh dấu điểm:** chỉ khi người gọi là `p.bao_ve_id`, đang trong ca (Q1), điểm thuộc `p.khu_vuc_id` và đang dùng. `VAN_DE` thiếu ghi chú hoặc ảnh → `400`. Ghi lại cùng điểm trong cùng phân công = cập nhật (một dòng).
- **Q3 — Báo cáo:** một dòng mỗi (phân công × điểm kiểm tra của khu vực): điểm đang dùng, cộng điểm đã tắt nhưng có kết quả trong phân công đó. Điểm chưa kiểm tra có trạng thái `CHUA_KIEM_TRA`.
- Ảnh: upload qua `POST /api/v1/residence/files/upload` (sẵn có), trả `{"url":"/api/v1/residence/files/<uuid>.<ext>"}`. Backend tuần tra CHỈ nhận `anhUrl` bắt đầu bằng `/api/v1/residence/files/`.
- Excel: một sheet `Tuan tra` (cột `Ngày | Ca | Khu vực | Bảo vệ | Điểm kiểm tra | Trạng thái | Ghi chú | Ảnh | Giờ kiểm tra`), sheet `Tong hop` (mỗi phân công một dòng: số điểm, đã kiểm tra, OK, có vấn đề, chưa kiểm tra). Tên file `bao-cao-tuan-tra_<from>_<to>.xlsx`. Link ảnh trỏ `<patrol.public-base-url>/xem-anh?u=<anhUrl đã encode>`.
- Quyền báo cáo: ADMIN/MANAGER thấy mọi ca; SECURITY chỉ thấy phân công của chính mình.
- Quyết định chốt trong sprint này (giải quyết minor của review sprint 1): **không xóa được phân công đã có kết quả kiểm tra** (409); **không đổi giờ của ca đã có phân công** (409, đổi tên vẫn được).
- Tên cột/bảng/field tiếng Việt không dấu; thông báo lỗi tiếng Việt không dấu, chữ thường. Giao diện tiếng Việt có dấu.
- Commit: `feat:[BE][Patrol] ...`, `feat:[BE][Gateway] ...`, `feat:[FE][Patrol] ...`; KHÔNG thêm Co-Authored-By hay "Generated with Claude Code".

---

## File Structure

Backend (`backend/access-service/src/main/java/vn/edu/srp/access/patrol/`):

| File | Trách nhiệm |
|---|---|
| `KetQuaKiemTra.java`, `KetQuaKiemTraRepository.java` | Kết quả một điểm trong một phân công |
| `PatrolConfig.java` | Bean `CaTrucClock` theo `patrol.grace-minutes` |
| `PatrolTen.java` | Tiện ích gói: map tên khu vực/ca, dựng `PhanCongResponse`, kiểm khoảng ngày |
| `TuanTraDto.java` | Record của API bảo vệ + báo cáo |
| `PatrolGuardService.java`, `PatrolGuardController.java` | Ca hiện tại, lịch của tôi, đánh dấu điểm |
| `PatrolReportService.java` | Dựng báo cáo (Q3) |
| `PatrolExcelExporter.java` | Báo cáo → `.xlsx` |
| `PatrolReportController.java` | `/security/patrol/reports` JSON + Excel |

Sửa: `CaTrucClock.java` (thêm `homNay()`, `bayGio()`), `PhanCongRepository.java`, `DiemKiemTraRepository.java`, `PatrolAdminService.java` (khóa xóa/đổi giờ), `backend/access-service/pom.xml` (POI), `application.yml` (`patrol.*`).

Migration: `backend/access-service/src/main/resources/db/migration/V13__tuan_tra_ket_qua.sql`.

Test (`backend/access-service/src/test/java/vn/edu/srp/access/patrol/`): sửa `PatrolPersistenceTest`, `CaTrucClockTest`, `PatrolAdminServiceTest`; tạo `PatrolGuardServiceTest`, `PatrolGuardControllerTest`, `PatrolReportServiceTest`, `PatrolExcelExporterTest`, `PatrolReportControllerTest`.

Gateway: `SecurityConfig.java` + `GatewayErrorTest.java`.

Frontend (`fe-tuan-tra/src/`):

| File | Trách nhiệm |
|---|---|
| `api/patrol.ts` (sửa) | Thêm kiểu + `patrolGuardApi`, `patrolReportApi`, `taiBaoCaoExcel` |
| `pages/XemAnhPage.tsx` | Mở một ảnh đã upload, kèm token |
| `pages/security/TuanTraTab.tsx` | Checklist của bảo vệ |
| `pages/patrol/BaoCaoPanel.tsx` | Bộ lọc + bảng tổng hợp/chi tiết + nút Xuất Excel (dùng chung) |
| `pages/patrol/PatrolReportsPage.tsx` | Trang báo cáo của ADMIN/MANAGER |
| `auth/permissions.ts`, `App.tsx`, `components/Layout.tsx` (sửa) | Quyền, route, menu |

---

### Task 1: V13 + entity kết quả kiểm tra + truy vấn mới

**Files:**
- Create: `backend/access-service/src/main/resources/db/migration/V13__tuan_tra_ket_qua.sql`
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/KetQuaKiemTra.java`
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/KetQuaKiemTraRepository.java`
- Modify: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/PhanCongRepository.java`
- Modify: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/DiemKiemTraRepository.java`
- Modify (test): `backend/access-service/src/test/java/vn/edu/srp/access/patrol/PatrolPersistenceTest.java`

**Interfaces:**
- Produces: `KetQuaKiemTra(UUID phanCongId, UUID diemKiemTraId, String trangThai, String ghiChu, String anhUrl)`, `capNhat(String trangThai, String ghiChu, String anhUrl)`, getters `getId()`, `getPhanCongId()`, `getDiemKiemTraId()`, `getTrangThai()`, `getGhiChu()`, `getAnhUrl()`, `getKiemTraLuc()` (Instant); hằng `KetQuaKiemTra.OK = "OK"`, `KetQuaKiemTra.VAN_DE = "VAN_DE"`, `KetQuaKiemTra.CHUA_KIEM_TRA = "CHUA_KIEM_TRA"` (chỉ dùng trong báo cáo, không lưu DB). Repository: `findByPhanCongId(UUID)`, `findByPhanCongIdAndDiemKiemTraId(UUID, UUID)`, `existsByPhanCongId(UUID)`, `findByPhanCongIdIn(Collection<UUID>)`. `PhanCongRepository.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(UUID, LocalDate, LocalDate)`, `PhanCongRepository.existsByCaTrucId(UUID)`. `DiemKiemTraRepository.findByKhuVucIdIn(Collection<UUID>)`.

- [ ] **Step 1: Sửa dọn dữ liệu và thêm test** — trong `PatrolPersistenceTest`:

Thêm field cạnh các repository khác:

```java
    @Autowired KetQuaKiemTraRepository ketQua;
```

Thay thân `sach()` bằng (xóa bảng con trước vì có FK):

```java
    @BeforeEach
    void sach() {
        ketQua.deleteAllInBatch();
        phanCong.deleteAllInBatch();
        diem.deleteAllInBatch();
        ca.deleteAllInBatch();
        khuVuc.deleteAllInBatch();
    }
```

Thêm import `java.util.List;` và các test sau vào cuối lớp:

```java
    private PhanCong phanCongMau(KhuVuc kv) {
        CaTruc sang = ca.saveAndFlush(new CaTruc("Sang " + UUID.randomUUID(), LocalTime.of(6, 0), LocalTime.of(14, 0)));
        return phanCong.saveAndFlush(new PhanCong(LocalDate.of(2026, 10, 20), sang.getId(), kv.getId(),
                UUID.randomUUID(), "Test Bao Ve"));
    }

    @Test
    void luuKetQuaVaTimTheoPhanCong() {
        KhuVuc kv = khuVuc.saveAndFlush(new KhuVuc("Ham B2", null));
        DiemKiemTra d = diem.saveAndFlush(new DiemKiemTra(kv.getId(), "Cua thoat hiem", null, 0));
        PhanCong p = phanCongMau(kv);
        ketQua.saveAndFlush(new KetQuaKiemTra(p.getId(), d.getId(), KetQuaKiemTra.VAN_DE,
                "cua bi chan", "/api/v1/residence/files/a.jpg"));

        assertThat(ketQua.findByPhanCongIdAndDiemKiemTraId(p.getId(), d.getId())).isPresent();
        assertThat(ketQua.existsByPhanCongId(p.getId())).isTrue();
        assertThat(ketQua.findByPhanCongIdIn(List.of(p.getId()))).hasSize(1);
        assertThat(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(p.getBaoVeId(),
                LocalDate.of(2026, 10, 19), LocalDate.of(2026, 10, 21))).hasSize(1);
        assertThat(phanCong.existsByCaTrucId(p.getCaTrucId())).isTrue();
        assertThat(diem.findByKhuVucIdIn(List.of(kv.getId()))).hasSize(1);
    }

    @Test
    void vanDeThieuAnhBiChanOTangDb() {
        KhuVuc kv = khuVuc.saveAndFlush(new KhuVuc("Ham B3", null));
        DiemKiemTra d = diem.saveAndFlush(new DiemKiemTra(kv.getId(), "Den su co", null, 0));
        PhanCong p = phanCongMau(kv);
        assertThatThrownBy(() -> ketQua.saveAndFlush(new KetQuaKiemTra(p.getId(), d.getId(),
                KetQuaKiemTra.VAN_DE, "den chay", null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void moiDiemMotKetQuaTrongMotPhanCong() {
        KhuVuc kv = khuVuc.saveAndFlush(new KhuVuc("Ham B4", null));
        DiemKiemTra d = diem.saveAndFlush(new DiemKiemTra(kv.getId(), "Binh cuu hoa", null, 0));
        PhanCong p = phanCongMau(kv);
        ketQua.saveAndFlush(new KetQuaKiemTra(p.getId(), d.getId(), KetQuaKiemTra.OK, null, null));
        assertThatThrownBy(() -> ketQua.saveAndFlush(new KetQuaKiemTra(p.getId(), d.getId(),
                KetQuaKiemTra.OK, null, null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
```

- [ ] **Step 2: Chạy, xác nhận fail biên dịch**

Run (từ `backend/`): `TEST_DB_URL=jdbc:postgresql://localhost:55432/srp_tuantra_test JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service -Dtest=PatrolPersistenceTest`
Expected: FAIL — `cannot find symbol: class KetQuaKiemTraRepository`.

- [ ] **Step 3: Viết migration V13**

```sql
-- Tuan tra sprint 2 (spec 2026-10-20 muc 3): ket qua kiem tra tung diem trong mot phan cong.
-- Ghi lai cung diem trong cung phan cong = cap nhat (unique).
CREATE TABLE ket_qua_kiem_tra (
    id                UUID PRIMARY KEY,
    phan_cong_id      UUID          NOT NULL REFERENCES phan_cong (id),
    diem_kiem_tra_id  UUID          NOT NULL REFERENCES diem_kiem_tra (id),
    trang_thai        VARCHAR(10)   NOT NULL,
    ghi_chu           VARCHAR(1000),
    anh_url           VARCHAR(300),
    kiem_tra_luc      TIMESTAMPTZ   NOT NULL,
    CONSTRAINT ket_qua_kiem_tra_unique UNIQUE (phan_cong_id, diem_kiem_tra_id),
    CONSTRAINT ket_qua_kiem_tra_trang_thai CHECK (trang_thai IN ('OK', 'VAN_DE')),
    -- Co van de thi bat buoc ghi chu va anh (Q2) — chot o DB, khong chi o service.
    CONSTRAINT ket_qua_kiem_tra_van_de_du CHECK (
        trang_thai = 'OK' OR (ghi_chu IS NOT NULL AND btrim(ghi_chu) <> '' AND anh_url IS NOT NULL))
);

CREATE INDEX idx_ket_qua_kiem_tra_phan_cong ON ket_qua_kiem_tra (phan_cong_id);
```

- [ ] **Step 4: Viết entity + repository**

`KetQuaKiemTra.java`:

```java
package vn.edu.srp.access.patrol;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Ket qua bao ve kiem tra mot diem trong mot phan cong (bang access.ket_qua_kiem_tra — V13). */
@Entity
@Table(name = "ket_qua_kiem_tra")
public class KetQuaKiemTra {

    public static final String OK = "OK";
    public static final String VAN_DE = "VAN_DE";
    /** Chi dung trong bao cao cho diem chua co dong nao — khong bao gio luu DB. */
    public static final String CHUA_KIEM_TRA = "CHUA_KIEM_TRA";

    @Id private UUID id;
    @Column(name = "phan_cong_id", nullable = false) private UUID phanCongId;
    @Column(name = "diem_kiem_tra_id", nullable = false) private UUID diemKiemTraId;
    @Column(name = "trang_thai", nullable = false) private String trangThai;
    @Column(name = "ghi_chu") private String ghiChu;
    @Column(name = "anh_url") private String anhUrl;
    @Column(name = "kiem_tra_luc", nullable = false) private Instant kiemTraLuc;

    protected KetQuaKiemTra() { }

    public KetQuaKiemTra(UUID phanCongId, UUID diemKiemTraId, String trangThai, String ghiChu, String anhUrl) {
        this.id = UUID.randomUUID();
        this.phanCongId = phanCongId;
        this.diemKiemTraId = diemKiemTraId;
        capNhat(trangThai, ghiChu, anhUrl);
    }

    public void capNhat(String trangThai, String ghiChu, String anhUrl) {
        this.trangThai = trangThai;
        this.ghiChu = ghiChu;
        this.anhUrl = anhUrl;
        this.kiemTraLuc = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getPhanCongId() { return phanCongId; }
    public UUID getDiemKiemTraId() { return diemKiemTraId; }
    public String getTrangThai() { return trangThai; }
    public String getGhiChu() { return ghiChu; }
    public String getAnhUrl() { return anhUrl; }
    public Instant getKiemTraLuc() { return kiemTraLuc; }
}
```

`KetQuaKiemTraRepository.java`:

```java
package vn.edu.srp.access.patrol;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface KetQuaKiemTraRepository extends JpaRepository<KetQuaKiemTra, UUID> {
    List<KetQuaKiemTra> findByPhanCongId(UUID phanCongId);
    Optional<KetQuaKiemTra> findByPhanCongIdAndDiemKiemTraId(UUID phanCongId, UUID diemKiemTraId);
    boolean existsByPhanCongId(UUID phanCongId);
    List<KetQuaKiemTra> findByPhanCongIdIn(Collection<UUID> phanCongIds);
}
```

`PhanCongRepository.java` — thêm hai method vào interface:

```java
    List<PhanCong> findByBaoVeIdAndNgayBetweenOrderByNgayAsc(UUID baoVeId, LocalDate from, LocalDate to);
    boolean existsByCaTrucId(UUID caTrucId);
```

`DiemKiemTraRepository.java` — thêm `import java.util.Collection;` và:

```java
    List<DiemKiemTra> findByKhuVucIdIn(Collection<UUID> khuVucIds);
```

- [ ] **Step 5: Chạy, xác nhận pass**

Run: như Step 2. Expected: PASS (các test cũ + 3 test mới). Kiểm DB chung vẫn `11`.

- [ ] **Step 6: Commit**

```bash
git add backend/access-service/src/main/resources/db/migration/V13__tuan_tra_ket_qua.sql \
        backend/access-service/src/main/java/vn/edu/srp/access/patrol/KetQuaKiemTra.java \
        backend/access-service/src/main/java/vn/edu/srp/access/patrol/KetQuaKiemTraRepository.java \
        backend/access-service/src/main/java/vn/edu/srp/access/patrol/PhanCongRepository.java \
        backend/access-service/src/main/java/vn/edu/srp/access/patrol/DiemKiemTraRepository.java \
        backend/access-service/src/test/java/vn/edu/srp/access/patrol/PatrolPersistenceTest.java
git commit -m "feat:[BE][Patrol] V13 ket qua kiem tra va truy van cho tuan tra"
```

---

### Task 2: CaTrucClock thành bean + `homNay()` / `bayGio()`

**Files:**
- Modify: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/CaTrucClock.java`
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolConfig.java`
- Modify: `backend/access-service/src/main/resources/application.yml`
- Modify (test): `backend/access-service/src/test/java/vn/edu/srp/access/patrol/CaTrucClockTest.java`

**Interfaces:**
- Produces: `CaTrucClock.homNay(): LocalDate` (ngày hiện tại theo giờ VN), `CaTrucClock.bayGio(): ZonedDateTime` (giờ VN); bean `CaTrucClock` trong Spring context; property `patrol.grace-minutes` (mặc định 15) và `patrol.public-base-url` (mặc định `http://localhost:5173`, dùng ở Task 6).

- [ ] **Step 1: Thêm test** vào `CaTrucClockTest`:

```java
    @Test
    void homNayTheoGioVietNamKhongTheoUtc() {
        // 01:30 ngay 21 gio VN = 18:30 ngay 20 UTC — homNay phai la 21.
        CaTrucClock c = luc(21, 1, 30);
        assertThat(c.homNay()).isEqualTo(LocalDate.of(2026, 10, 21));
        assertThat(c.bayGio().getHour()).isEqualTo(1);
    }

    @Test
    void caDemTinhCaToiNgayBatDau() {
        assertThat(luc(20, 23, 0).dangTrongCa(NGAY, DEM_BD, DEM_KT)).isTrue();
        assertThat(luc(20, 21, 44).dangTrongCa(NGAY, DEM_BD, DEM_KT)).isFalse();
        assertThat(luc(20, 21, 45).dangTrongCa(NGAY, DEM_BD, DEM_KT)).isTrue();
    }
```

- [ ] **Step 2: Chạy, xác nhận fail**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service -Dtest=CaTrucClockTest`
Expected: FAIL — `cannot find symbol: method homNay()`.

- [ ] **Step 3: Thêm method vào `CaTrucClock`** (đặt sau constructor):

```java
    /** Ngay hien tai theo gio Viet Nam — 0h-7h sang VN van la "hom qua" cua UTC. */
    public LocalDate homNay() {
        return bayGio().toLocalDate();
    }

    public ZonedDateTime bayGio() {
        return ZonedDateTime.now(clock.withZone(VN));
    }
```

và trong `dangTrongCa` thay dòng `ZonedDateTime now = ZonedDateTime.now(clock.withZone(VN));` bằng `ZonedDateTime now = bayGio();`.

- [ ] **Step 4: Viết `PatrolConfig.java`**

```java
package vn.edu.srp.access.patrol;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.Duration;

@Configuration
class PatrolConfig {

    /** Khoang du truoc/sau ca de ban giao (spec Q1) — mac dinh 15 phut. */
    @Bean
    CaTrucClock caTrucClock(@Value("${patrol.grace-minutes:15}") long graceMinutes) {
        return new CaTrucClock(Clock.system(CaTrucClock.VN), Duration.ofMinutes(graceMinutes));
    }
}
```

- [ ] **Step 5: Thêm cấu hình vào `application.yml`** (cuối file, mức gốc):

```yaml
# Tuan tra (spec 2026-10-20): khoang du ban giao ca va dia chi web dung trong link anh cua file Excel.
patrol:
  grace-minutes: ${PATROL_GRACE_MINUTES:15}
  public-base-url: ${PUBLIC_BASE_URL:http://localhost:5173}
```

- [ ] **Step 6: Chạy test patrol, xác nhận pass**

Run: `TEST_DB_URL=jdbc:postgresql://localhost:55432/srp_tuantra_test JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service -Dtest='vn.edu.srp.access.patrol.*Test'`
Expected: PASS (CaTrucClockTest 7 test).

- [ ] **Step 7: Commit**

```bash
git add backend/access-service/src/main/java/vn/edu/srp/access/patrol/CaTrucClock.java \
        backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolConfig.java \
        backend/access-service/src/main/resources/application.yml \
        backend/access-service/src/test/java/vn/edu/srp/access/patrol/CaTrucClockTest.java
git commit -m "feat:[BE][Patrol] CaTrucClock thanh bean, ngay hien tai theo gio Viet Nam"
```

---

### Task 3: PatrolGuardService — ca hiện tại, lịch của tôi, đánh dấu điểm

**Files:**
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolTen.java`
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/TuanTraDto.java`
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolGuardService.java`
- Modify: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolAdminService.java` (dùng `PatrolTen.kiemKhoangNgay`)
- Test: `backend/access-service/src/test/java/vn/edu/srp/access/patrol/PatrolGuardServiceTest.java`

**Interfaces:**
- Consumes: Task 1 (entity/repo), Task 2 (`CaTrucClock.homNay()`, `bayGio()`, `dangTrongCa`, `batDau`, `ketThuc`).
- Produces:
  - `PatrolTen` (package-private, static): `Map<UUID,String> tenKhuVuc(KhuVucRepository)`, `Map<UUID,String> tenCa(CaTrucRepository)`, `PatrolDto.PhanCongResponse tra(PhanCong, Map<UUID,String> tenCa, Map<UUID,String> tenKhuVuc)`, `void kiemKhoangNgay(LocalDate from, LocalDate to)` (400 khi `to < from` hoặc ≥ 62 ngày), hằng `LICH_TOI_DA_NGAY = 62`.
  - `TuanTraDto` records: `DiemChecklist(UUID diemId, String ten, String huongDan, int thuTu, boolean dangDung, String trangThai, String ghiChu, String anhUrl, Instant kiemTraLuc)`, `CaHienTai(PatrolDto.PhanCongResponse phanCong, boolean dangTrongCa, OffsetDateTime batDau, OffsetDateTime ketThuc, int tongDiem, int daKiemTra, List<DiemChecklist> diem)`, `DanhDauRequest(String trangThai, String ghiChu, String anhUrl)` (validation: `@NotNull @Pattern(regexp = "OK|VAN_DE")` trangThai, `@Size(max = 1000)` ghiChu, `@Size(max = 300)` anhUrl), `DongBaoCao`, `TongHop`, `BaoCao` (Task 5 dùng — định nghĩa ngay ở task này, xem code).
  - `PatrolGuardService`: `CaHienTai hienTai(UUID baoVeId)`, `List<PatrolDto.PhanCongResponse> lichCuaToi(UUID baoVeId, LocalDate from, LocalDate to)`, `DiemChecklist danhDau(UUID baoVeId, UUID phanCongId, UUID diemId, TuanTraDto.DanhDauRequest req)`; hằng `TIEN_TO_ANH = "/api/v1/residence/files/"`.

- [ ] **Step 1: Viết `PatrolTen.java` và `TuanTraDto.java`** (cần trước để test biên dịch được):

```java
package vn.edu.srp.access.patrol;

import org.springframework.http.HttpStatus;
import vn.edu.srp.access.AccessApiException;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** Tien ich dung chung trong goi tuan tra: ten theo id va kiem khoang ngay. */
final class PatrolTen {
    private PatrolTen() { }

    /** Mot lan xem lich/bao cao toi da ~2 thang. */
    static final long LICH_TOI_DA_NGAY = 62;

    static Map<UUID, String> tenKhuVuc(KhuVucRepository khuVuc) {
        return khuVuc.findAll().stream().collect(Collectors.toMap(KhuVuc::getId, KhuVuc::getTen));
    }

    static Map<UUID, String> tenCa(CaTrucRepository ca) {
        return ca.findAll().stream().collect(Collectors.toMap(CaTruc::getId, CaTruc::getTen));
    }

    static PatrolDto.PhanCongResponse tra(PhanCong p, Map<UUID, String> tenCa, Map<UUID, String> tenKhuVuc) {
        return new PatrolDto.PhanCongResponse(p.getId(), p.getNgay(), p.getCaTrucId(), tenCa.get(p.getCaTrucId()),
                p.getKhuVucId(), tenKhuVuc.get(p.getKhuVucId()), p.getBaoVeId(), p.getBaoVeTen());
    }

    static void kiemKhoangNgay(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "ngay ket thuc truoc ngay bat dau");
        }
        if (ChronoUnit.DAYS.between(from, to) >= LICH_TOI_DA_NGAY) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "chi xem toi da " + LICH_TOI_DA_NGAY + " ngay mot lan");
        }
    }
}
```

```java
package vn.edu.srp.access.patrol;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Record cua API bao ve (/security/patrol/me) va bao cao (/security/patrol/reports). */
public final class TuanTraDto {
    private TuanTraDto() { }

    /** Mot diem trong checklist; trangThai null = chua kiem tra trong phan cong nay. */
    public record DiemChecklist(UUID diemId, String ten, String huongDan, int thuTu, boolean dangDung,
                                String trangThai, String ghiChu, String anhUrl, Instant kiemTraLuc) { }

    /** phanCong null = khong co ca nao dang truc hoac sap toi trong 7 ngay. */
    public record CaHienTai(PatrolDto.PhanCongResponse phanCong, boolean dangTrongCa,
                            OffsetDateTime batDau, OffsetDateTime ketThuc,
                            int tongDiem, int daKiemTra, List<DiemChecklist> diem) { }

    public record DanhDauRequest(@NotNull @Pattern(regexp = "OK|VAN_DE") String trangThai,
                                 @Size(max = 1000) String ghiChu,
                                 @Size(max = 300) String anhUrl) { }

    public record DongBaoCao(UUID phanCongId, LocalDate ngay, String caTruc, String khuVuc, String baoVe,
                             String diem, String trangThai, String ghiChu, String anhUrl, Instant kiemTraLuc) { }

    public record TongHop(UUID phanCongId, LocalDate ngay, String caTruc, String khuVuc, String baoVe,
                          int tongDiem, int daKiemTra, int ok, int vanDe, int chuaKiemTra) { }

    public record BaoCao(LocalDate from, LocalDate to, List<TongHop> tongHop, List<DongBaoCao> chiTiet) { }
}
```

Trong `PatrolAdminService.lichPhanCong`, thay hai khối `if (to.isBefore(from)) {...}` và `if (ChronoUnit.DAYS.between(...)) {...}` bằng một dòng `PatrolTen.kiemKhoangNgay(from, to);`, đổi `LICH_TOI_DA_NGAY` của lớp này thành tham chiếu `PatrolTen.LICH_TOI_DA_NGAY` (xóa hằng cũ và import `ChronoUnit` nếu thừa).

- [ ] **Step 2: Viết test service**

```java
package vn.edu.srp.access.patrol;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import vn.edu.srp.access.AccessApiException;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PatrolGuardServiceTest {

    PhanCongRepository phanCong = mock(PhanCongRepository.class);
    KhuVucRepository khuVuc = mock(KhuVucRepository.class);
    CaTrucRepository ca = mock(CaTrucRepository.class);
    DiemKiemTraRepository diem = mock(DiemKiemTraRepository.class);
    KetQuaKiemTraRepository ketQua = mock(KetQuaKiemTraRepository.class);

    static final UUID BAO_VE = UUID.randomUUID();
    static final LocalDate NGAY = LocalDate.of(2026, 10, 20);
    KhuVuc ham = new KhuVuc("Tang ham B1", null);
    CaTruc sang = new CaTruc("Sang", LocalTime.of(6, 0), LocalTime.of(14, 0));
    PhanCong p = new PhanCong(NGAY, sang.getId(), ham.getId(), BAO_VE, "Test Bao Ve");
    DiemKiemTra binh = new DiemKiemTra(ham.getId(), "Binh chua chay", "xem dong ho", 0);
    DiemKiemTra cua = new DiemKiemTra(ham.getId(), "Cua thoat hiem", null, 1);

    /** Service voi dong ho co dinh tai gio VN cua ngay 20. */
    PatrolGuardService luc(int gio, int phut) {
        ZonedDateTime t = ZonedDateTime.of(2026, 10, 20, gio, phut, 0, 0, CaTrucClock.VN);
        CaTrucClock clock = new CaTrucClock(Clock.fixed(t.toInstant(), CaTrucClock.VN), Duration.ofMinutes(15));
        return new PatrolGuardService(phanCong, khuVuc, ca, diem, ketQua, clock);
    }

    @BeforeEach
    void dung() {
        when(khuVuc.findAll()).thenReturn(List.of(ham));
        when(ca.findAll()).thenReturn(List.of(sang));
        when(ca.findById(sang.getId())).thenReturn(Optional.of(sang));
        when(phanCong.findById(p.getId())).thenReturn(Optional.of(p));
        when(diem.findById(binh.getId())).thenReturn(Optional.of(binh));
        when(diem.findByKhuVucIdOrderByThuTuAscTenAsc(ham.getId())).thenReturn(List.of(binh, cua));
        when(ketQua.save(any(KetQuaKiemTra.class))).thenAnswer(i -> i.getArgument(0));
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE, NGAY.minusDays(1), NGAY.plusDays(7)))
                .thenReturn(List.of(p));
    }

    @Test
    void trongCaTraChecklistVaTienDo() {
        when(ketQua.findByPhanCongId(p.getId()))
                .thenReturn(List.of(new KetQuaKiemTra(p.getId(), binh.getId(), KetQuaKiemTra.OK, null, null)));

        var kq = luc(10, 0).hienTai(BAO_VE);

        assertThat(kq.dangTrongCa()).isTrue();
        assertThat(kq.phanCong().khuVucTen()).isEqualTo("Tang ham B1");
        assertThat(kq.tongDiem()).isEqualTo(2);
        assertThat(kq.daKiemTra()).isEqualTo(1);
        assertThat(kq.diem()).extracting(TuanTraDto.DiemChecklist::trangThai).containsExactly("OK", null);
    }

    @Test
    void ngoaiCaTraCaSapToiChiXem() {
        when(ketQua.findByPhanCongId(p.getId())).thenReturn(List.of());
        var kq = luc(4, 0).hienTai(BAO_VE);   // 04:00 — ca sang 06:00 chua toi, ngoai khoang du
        assertThat(kq.dangTrongCa()).isFalse();
        assertThat(kq.phanCong()).isNotNull();
    }

    @Test
    void khongCoPhanCongNaoTraRong() {
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE, NGAY.minusDays(1), NGAY.plusDays(7)))
                .thenReturn(List.of());
        var kq = luc(10, 0).hienTai(BAO_VE);
        assertThat(kq.phanCong()).isNull();
        assertThat(kq.diem()).isEmpty();
    }

    @Test
    void danhDauOkTrongCaGhiMoi() {
        when(ketQua.findByPhanCongIdAndDiemKiemTraId(p.getId(), binh.getId())).thenReturn(Optional.empty());
        var kq = luc(10, 0).danhDau(BAO_VE, p.getId(), binh.getId(), new TuanTraDto.DanhDauRequest("OK", null, null));
        assertThat(kq.trangThai()).isEqualTo("OK");
        verify(ketQua).save(any(KetQuaKiemTra.class));
    }

    @Test
    void danhDauLaiLaCapNhatKhongTaoDongMoi() {
        KetQuaKiemTra cu = new KetQuaKiemTra(p.getId(), binh.getId(), KetQuaKiemTra.OK, null, null);
        when(ketQua.findByPhanCongIdAndDiemKiemTraId(p.getId(), binh.getId())).thenReturn(Optional.of(cu));
        luc(10, 0).danhDau(BAO_VE, p.getId(), binh.getId(),
                new TuanTraDto.DanhDauRequest("VAN_DE", "ap suat thap", "/api/v1/residence/files/a.jpg"));
        assertThat(cu.getTrangThai()).isEqualTo("VAN_DE");
        verify(ketQua).save(cu);
    }

    private static HttpStatus status(Throwable t) { return ((AccessApiException) t).getStatus(); }

    @Test
    void nguoiKhacKhongDanhDauDuoc() {
        assertThatThrownBy(() -> luc(10, 0).danhDau(UUID.randomUUID(), p.getId(), binh.getId(),
                new TuanTraDto.DanhDauRequest("OK", null, null)))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.FORBIDDEN));
        verify(ketQua, never()).save(any());
    }

    @Test
    void ngoaiCaKhongDanhDauDuoc() {
        assertThatThrownBy(() -> luc(15, 0).danhDau(BAO_VE, p.getId(), binh.getId(),
                new TuanTraDto.DanhDauRequest("OK", null, null)))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void diemKhuVucKhacTra400() {
        DiemKiemTra la = new DiemKiemTra(UUID.randomUUID(), "Sanh", null, 0);
        when(diem.findById(la.getId())).thenReturn(Optional.of(la));
        assertThatThrownBy(() -> luc(10, 0).danhDau(BAO_VE, p.getId(), la.getId(),
                new TuanTraDto.DanhDauRequest("OK", null, null)))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void vanDeThieuAnhTra400() {
        assertThatThrownBy(() -> luc(10, 0).danhDau(BAO_VE, p.getId(), binh.getId(),
                new TuanTraDto.DanhDauRequest("VAN_DE", "ap suat thap", null)))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void anhNgoaiHeThongTra400() {
        assertThatThrownBy(() -> luc(10, 0).danhDau(BAO_VE, p.getId(), binh.getId(),
                new TuanTraDto.DanhDauRequest("VAN_DE", "ap suat thap", "https://evil.example/a.jpg")))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.BAD_REQUEST));
    }
}
```

- [ ] **Step 3: Chạy, xác nhận fail**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service -Dtest=PatrolGuardServiceTest`
Expected: FAIL — `cannot find symbol: class PatrolGuardService`.

- [ ] **Step 4: Viết `PatrolGuardService.java`**

```java
package vn.edu.srp.access.patrol;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.access.AccessApiException;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Nghiep vu cua bao ve (spec 2026-10-20 Q1-Q2). Nguoi goi luon la X-User-Id do gateway dat —
 * KHONG bao gio lay bao ve tu body.
 */
@Service
public class PatrolGuardService {

    /** Chi nhan anh da tai len qua FileController cua residence-service. */
    static final String TIEN_TO_ANH = "/api/v1/residence/files/";

    private final PhanCongRepository phanCong;
    private final KhuVucRepository khuVuc;
    private final CaTrucRepository ca;
    private final DiemKiemTraRepository diem;
    private final KetQuaKiemTraRepository ketQua;
    private final CaTrucClock clock;

    PatrolGuardService(PhanCongRepository phanCong, KhuVucRepository khuVuc, CaTrucRepository ca,
                       DiemKiemTraRepository diem, KetQuaKiemTraRepository ketQua, CaTrucClock clock) {
        this.phanCong = phanCong;
        this.khuVuc = khuVuc;
        this.ca = ca;
        this.diem = diem;
        this.ketQua = ketQua;
        this.clock = clock;
    }

    /**
     * Phan cong dang trong ca (Q1) cua bao ve; khong co thi phan cong sap toi gan nhat trong 7
     * ngay (chi xem). Xet tu HOM QUA vi ca dem bat dau hom qua van co the dang chay.
     */
    @Transactional(readOnly = true)
    public TuanTraDto.CaHienTai hienTai(UUID baoVeId) {
        LocalDate homNay = clock.homNay();
        List<PhanCong> ds = phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(baoVeId, homNay.minusDays(1), homNay.plusDays(7));
        Map<UUID, CaTruc> caTheoId = ca.findAll().stream().collect(Collectors.toMap(CaTruc::getId, Function.identity()));

        PhanCong dangTruc = null;
        PhanCong sapToi = null;
        for (PhanCong p : ds) {
            CaTruc c = caTheoId.get(p.getCaTrucId());
            if (clock.dangTrongCa(p.getNgay(), c.getGioBatDau(), c.getGioKetThuc())) {
                dangTruc = p;
                break;
            }
            if (sapToi == null && clock.batDau(p.getNgay(), c.getGioBatDau()).isAfter(clock.bayGio())) {
                sapToi = p;
            }
        }
        PhanCong chon = dangTruc != null ? dangTruc : sapToi;
        if (chon == null) {
            return new TuanTraDto.CaHienTai(null, false, null, null, 0, 0, List.of());
        }
        CaTruc c = caTheoId.get(chon.getCaTrucId());
        List<TuanTraDto.DiemChecklist> checklist = checklist(chon);
        int tong = (int) checklist.stream().filter(TuanTraDto.DiemChecklist::dangDung).count();
        int daKiemTra = (int) checklist.stream().filter(d -> d.dangDung() && d.trangThai() != null).count();
        return new TuanTraDto.CaHienTai(
                PatrolTen.tra(chon, PatrolTen.tenCa(ca), PatrolTen.tenKhuVuc(khuVuc)),
                dangTruc != null,
                clock.batDau(chon.getNgay(), c.getGioBatDau()).toOffsetDateTime(),
                clock.ketThuc(chon.getNgay(), c.getGioBatDau(), c.getGioKetThuc()).toOffsetDateTime(),
                tong, daKiemTra, checklist);
    }

    @Transactional(readOnly = true)
    public List<PatrolDto.PhanCongResponse> lichCuaToi(UUID baoVeId, LocalDate from, LocalDate to) {
        PatrolTen.kiemKhoangNgay(from, to);
        Map<UUID, String> tenCa = PatrolTen.tenCa(ca);
        Map<UUID, String> tenKhuVuc = PatrolTen.tenKhuVuc(khuVuc);
        return phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(baoVeId, from, to).stream()
                .map(p -> PatrolTen.tra(p, tenCa, tenKhuVuc)).toList();
    }

    @Transactional
    public TuanTraDto.DiemChecklist danhDau(UUID baoVeId, UUID phanCongId, UUID diemId, TuanTraDto.DanhDauRequest req) {
        PhanCong p = phanCong.findById(phanCongId)
                .orElseThrow(() -> new AccessApiException(HttpStatus.NOT_FOUND, "khong tim thay phan cong"));
        if (!p.getBaoVeId().equals(baoVeId)) {
            throw new AccessApiException(HttpStatus.FORBIDDEN, "phan cong nay khong phai cua ban");
        }
        CaTruc c = ca.findById(p.getCaTrucId())
                .orElseThrow(() -> new AccessApiException(HttpStatus.NOT_FOUND, "khong tim thay ca truc"));
        if (!clock.dangTrongCa(p.getNgay(), c.getGioBatDau(), c.getGioKetThuc())) {
            throw new AccessApiException(HttpStatus.FORBIDDEN, "ngoai gio ca truc, chi xem duoc");
        }
        DiemKiemTra d = diem.findById(diemId)
                .orElseThrow(() -> new AccessApiException(HttpStatus.NOT_FOUND, "khong tim thay diem kiem tra"));
        if (!d.getKhuVucId().equals(p.getKhuVucId()) || !d.isDangDung()) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "diem kiem tra khong thuoc khu vuc cua ca nay");
        }
        String ghiChu = rongThanhNull(req.ghiChu());
        String anh = rongThanhNull(req.anhUrl());
        if (KetQuaKiemTra.VAN_DE.equals(req.trangThai()) && (ghiChu == null || anh == null)) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "co van de thi phai ghi chu va chup anh");
        }
        if (anh != null && !anh.startsWith(TIEN_TO_ANH)) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "anh phai duoc tai len qua he thong");
        }
        KetQuaKiemTra kq = ketQua.findByPhanCongIdAndDiemKiemTraId(p.getId(), d.getId())
                .map(cu -> { cu.capNhat(req.trangThai(), ghiChu, anh); return cu; })
                .orElseGet(() -> new KetQuaKiemTra(p.getId(), d.getId(), req.trangThai(), ghiChu, anh));
        return traDiem(d, ketQua.save(kq));
    }

    /** Diem dang dung cua khu vuc, cong diem da tat nhung da co ket qua trong phan cong nay. */
    private List<TuanTraDto.DiemChecklist> checklist(PhanCong p) {
        Map<UUID, KetQuaKiemTra> kqTheoDiem = ketQua.findByPhanCongId(p.getId()).stream()
                .collect(Collectors.toMap(KetQuaKiemTra::getDiemKiemTraId, Function.identity()));
        return diem.findByKhuVucIdOrderByThuTuAscTenAsc(p.getKhuVucId()).stream()
                .filter(d -> d.isDangDung() || kqTheoDiem.containsKey(d.getId()))
                .map(d -> traDiem(d, kqTheoDiem.get(d.getId())))
                .toList();
    }

    private static TuanTraDto.DiemChecklist traDiem(DiemKiemTra d, KetQuaKiemTra kq) {
        return new TuanTraDto.DiemChecklist(d.getId(), d.getTen(), d.getHuongDan(), d.getThuTu(), d.isDangDung(),
                kq == null ? null : kq.getTrangThai(),
                kq == null ? null : kq.getGhiChu(),
                kq == null ? null : kq.getAnhUrl(),
                kq == null ? null : kq.getKiemTraLuc());
    }

    private static String rongThanhNull(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
```

- [ ] **Step 5: Chạy, xác nhận pass**

Run: `TEST_DB_URL=jdbc:postgresql://localhost:55432/srp_tuantra_test JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service -Dtest='vn.edu.srp.access.patrol.*Test'`
Expected: PASS (PatrolGuardServiceTest 10 test; PatrolAdminServiceTest vẫn xanh sau khi đổi sang `PatrolTen.kiemKhoangNgay`).

- [ ] **Step 6: Commit**

```bash
git add backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolTen.java \
        backend/access-service/src/main/java/vn/edu/srp/access/patrol/TuanTraDto.java \
        backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolGuardService.java \
        backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolAdminService.java \
        backend/access-service/src/test/java/vn/edu/srp/access/patrol/PatrolGuardServiceTest.java
git commit -m "feat:[BE][Patrol] Service bao ve: ca hien tai, lich cua toi, danh dau diem"
```

---

### Task 4: PatrolGuardController — `/security/patrol/me`

**Files:**
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolGuardController.java`
- Test: `backend/access-service/src/test/java/vn/edu/srp/access/patrol/PatrolGuardControllerTest.java`

**Interfaces:**
- Consumes: `PatrolGuardService` (Task 3).
- Produces: `GET /security/patrol/me/current`, `GET /security/patrol/me/assignments?from&to`, `PUT /security/patrol/me/assignments/{id}/checkpoints/{cpId}` (body `DanhDauRequest`); người gọi = header `X-User-Id`. Qua gateway: `/api/v1/access/security/patrol/me/**` (rơi vào luật SECURITY sẵn có).

- [ ] **Step 1: Viết test**

```java
package vn.edu.srp.access.patrol;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import vn.edu.srp.access.AccessExceptionHandler;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PatrolGuardControllerTest {

    PatrolGuardService service = mock(PatrolGuardService.class);
    MockMvc mvc;
    static final UUID USER = UUID.randomUUID();

    @BeforeEach
    void dung() {
        mvc = MockMvcBuilders.standaloneSetup(new PatrolGuardController(service))
                .setControllerAdvice(new AccessExceptionHandler()).build();
    }

    @Test
    void caHienTaiLayNguoiGoiTuHeader() throws Exception {
        when(service.hienTai(USER)).thenReturn(new TuanTraDto.CaHienTai(null, false, null, null, 0, 0, List.of()));
        mvc.perform(get("/security/patrol/me/current").header("X-User-Id", USER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dangTrongCa").value(false));
    }

    @Test
    void lichCuaToiDocKhoangNgay() throws Exception {
        when(service.lichCuaToi(USER, LocalDate.of(2026, 10, 19), LocalDate.of(2026, 10, 25))).thenReturn(List.of());
        mvc.perform(get("/security/patrol/me/assignments").header("X-User-Id", USER)
                        .param("from", "2026-10-19").param("to", "2026-10-25"))
                .andExpect(status().isOk());
    }

    @Test
    void danhDauTruyenDungNguoiPhanCongDiem() throws Exception {
        UUID pc = UUID.randomUUID();
        UUID cp = UUID.randomUUID();
        when(service.danhDau(eq(USER), eq(pc), eq(cp), any())).thenReturn(new TuanTraDto.DiemChecklist(
                cp, "Binh chua chay", null, 0, true, "OK", null, null, null));
        mvc.perform(put("/security/patrol/me/assignments/{id}/checkpoints/{cpId}", pc, cp).header("X-User-Id", USER)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"trangThai\":\"OK\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trangThai").value("OK"));
        verify(service).danhDau(eq(USER), eq(pc), eq(cp), any());
    }

    @Test
    void trangThaiLaTra400() throws Exception {
        mvc.perform(put("/security/patrol/me/assignments/{id}/checkpoints/{cpId}", UUID.randomUUID(), UUID.randomUUID())
                        .header("X-User-Id", USER)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"trangThai\":\"BAY_BA\"}"))
                .andExpect(status().isBadRequest());
    }
}
```

- [ ] **Step 2: Chạy, xác nhận fail**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service -Dtest=PatrolGuardControllerTest`
Expected: FAIL — `cannot find symbol: class PatrolGuardController`.

- [ ] **Step 3: Viết controller**

```java
package vn.edu.srp.access.patrol;

import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Tuan tra cua bao ve. Qua gateway la /api/v1/access/security/patrol/me/** — chi SECURITY
 * (luat /api/v1/access/** san co). Bao ve LUON la X-User-Id, khong lay tu body.
 */
@RestController
@RequestMapping("/security/patrol/me")
public class PatrolGuardController {

    private final PatrolGuardService service;

    PatrolGuardController(PatrolGuardService service) {
        this.service = service;
    }

    @GetMapping("/current")
    TuanTraDto.CaHienTai current(@RequestHeader("X-User-Id") UUID userId) {
        return service.hienTai(userId);
    }

    @GetMapping("/assignments")
    List<PatrolDto.PhanCongResponse> myAssignments(
            @RequestHeader("X-User-Id") UUID userId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.lichCuaToi(userId, from, to);
    }

    @PutMapping("/assignments/{id}/checkpoints/{cpId}")
    TuanTraDto.DiemChecklist mark(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID id,
                                  @PathVariable UUID cpId, @Valid @RequestBody TuanTraDto.DanhDauRequest req) {
        return service.danhDau(userId, id, cpId, req);
    }
}
```

- [ ] **Step 4: Chạy, xác nhận pass**

Run: như Step 2. Expected: PASS (4 test).

- [ ] **Step 5: Commit**

```bash
git add backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolGuardController.java \
        backend/access-service/src/test/java/vn/edu/srp/access/patrol/PatrolGuardControllerTest.java
git commit -m "feat:[BE][Patrol] API /security/patrol/me cho bao ve"
```

---

### Task 5: PatrolReportService — dựng báo cáo (Q3)

**Files:**
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolReportService.java`
- Test: `backend/access-service/src/test/java/vn/edu/srp/access/patrol/PatrolReportServiceTest.java`

**Interfaces:**
- Consumes: `TuanTraDto.BaoCao/TongHop/DongBaoCao` (Task 3), `PatrolTen` (Task 3), repositories (Task 1).
- Produces: `TuanTraDto.BaoCao baoCao(LocalDate from, LocalDate to, UUID caTrucId, UUID khuVucId, UUID chiBaoVe)` — `caTrucId`/`khuVucId`/`chiBaoVe` null = không lọc. Thứ tự: theo ngày, rồi giờ bắt đầu ca, rồi tên khu vực, rồi tên bảo vệ; trong một phân công, điểm theo `thuTu` rồi tên.

- [ ] **Step 1: Viết test**

```java
package vn.edu.srp.access.patrol;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PatrolReportServiceTest {

    PhanCongRepository phanCong = mock(PhanCongRepository.class);
    KhuVucRepository khuVuc = mock(KhuVucRepository.class);
    CaTrucRepository ca = mock(CaTrucRepository.class);
    DiemKiemTraRepository diem = mock(DiemKiemTraRepository.class);
    KetQuaKiemTraRepository ketQua = mock(KetQuaKiemTraRepository.class);
    PatrolReportService service = new PatrolReportService(phanCong, khuVuc, ca, diem, ketQua);

    static final LocalDate NGAY = LocalDate.of(2026, 10, 20);
    KhuVuc ham = new KhuVuc("Tang ham B1", null);
    CaTruc sang = new CaTruc("Sang", LocalTime.of(6, 0), LocalTime.of(14, 0));
    UUID baoVeA = UUID.randomUUID();
    UUID baoVeB = UUID.randomUUID();
    PhanCong pA = new PhanCong(NGAY, sang.getId(), ham.getId(), baoVeA, "Bao Ve A");
    PhanCong pB = new PhanCong(NGAY, sang.getId(), ham.getId(), baoVeB, "Bao Ve B");
    DiemKiemTra binh = new DiemKiemTra(ham.getId(), "Binh chua chay", null, 0);
    DiemKiemTra cua = new DiemKiemTra(ham.getId(), "Cua thoat hiem", null, 1);
    DiemKiemTra cu = new DiemKiemTra(ham.getId(), "Diem cu", null, 2);

    @BeforeEach
    void dung() {
        cu.sua("Diem cu", null, 2, false);   // da tat
        when(khuVuc.findAll()).thenReturn(List.of(ham));
        when(ca.findAll()).thenReturn(List.of(sang));
        when(phanCong.findByNgayBetweenOrderByNgayAsc(NGAY, NGAY)).thenReturn(List.of(pA, pB));
        when(diem.findByKhuVucIdIn(any())).thenReturn(List.of(cu, cua, binh));
        when(ketQua.findByPhanCongIdIn(any())).thenReturn(List.of(
                new KetQuaKiemTra(pA.getId(), binh.getId(), KetQuaKiemTra.OK, null, null),
                new KetQuaKiemTra(pA.getId(), cua.getId(), KetQuaKiemTra.VAN_DE, "bi chan", "/api/v1/residence/files/a.jpg"),
                new KetQuaKiemTra(pB.getId(), cu.getId(), KetQuaKiemTra.OK, null, null)));
    }

    @Test
    void diemChuaKiemTraVanCoDong() {
        var bc = service.baoCao(NGAY, NGAY, null, null, null);
        assertThat(bc.chiTiet()).filteredOn(d -> d.phanCongId().equals(pB.getId()))
                .extracting(TuanTraDto.DongBaoCao::diem, TuanTraDto.DongBaoCao::trangThai)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("Binh chua chay", "CHUA_KIEM_TRA"),
                        org.assertj.core.groups.Tuple.tuple("Cua thoat hiem", "CHUA_KIEM_TRA"),
                        org.assertj.core.groups.Tuple.tuple("Diem cu", "OK"));
    }

    @Test
    void diemDaTatKhongCoKetQuaThiBoQua() {
        var bc = service.baoCao(NGAY, NGAY, null, null, null);
        assertThat(bc.chiTiet()).filteredOn(d -> d.phanCongId().equals(pA.getId()))
                .extracting(TuanTraDto.DongBaoCao::diem).containsExactly("Binh chua chay", "Cua thoat hiem");
    }

    @Test
    void tongHopDemDung() {
        var bc = service.baoCao(NGAY, NGAY, null, null, null);
        var a = bc.tongHop().stream().filter(t -> t.phanCongId().equals(pA.getId())).findFirst().orElseThrow();
        assertThat(a.tongDiem()).isEqualTo(2);
        assertThat(a.daKiemTra()).isEqualTo(2);
        assertThat(a.ok()).isEqualTo(1);
        assertThat(a.vanDe()).isEqualTo(1);
        assertThat(a.chuaKiemTra()).isZero();
    }

    @Test
    void baoVeChiThayPhanCongCuaMinh() {
        var bc = service.baoCao(NGAY, NGAY, null, null, baoVeA);
        assertThat(bc.tongHop()).extracting(TuanTraDto.TongHop::baoVe).containsExactly("Bao Ve A");
        assertThat(bc.chiTiet()).allMatch(d -> d.phanCongId().equals(pA.getId()));
    }

    @Test
    void khongCoPhanCongTraRongKhongTruyVanThem() {
        when(phanCong.findByNgayBetweenOrderByNgayAsc(NGAY, NGAY)).thenReturn(List.of());
        var bc = service.baoCao(NGAY, NGAY, null, null, null);
        assertThat(bc.tongHop()).isEmpty();
        assertThat(bc.chiTiet()).isEmpty();
    }
}
```

- [ ] **Step 2: Chạy, xác nhận fail**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service -Dtest=PatrolReportServiceTest`
Expected: FAIL — `cannot find symbol: class PatrolReportService`.

- [ ] **Step 3: Viết service**

```java
package vn.edu.srp.access.patrol;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Bao cao tuan tra (spec Q3): moi phan cong x moi diem — diem dang dung, cong diem da tat
 * nhung co ket qua. Diem chua kiem tra van co dong (CHUA_KIEM_TRA): "sot diem nao" la thong
 * tin chinh cua bao cao.
 */
@Service
public class PatrolReportService {

    private final PhanCongRepository phanCong;
    private final KhuVucRepository khuVuc;
    private final CaTrucRepository ca;
    private final DiemKiemTraRepository diem;
    private final KetQuaKiemTraRepository ketQua;

    PatrolReportService(PhanCongRepository phanCong, KhuVucRepository khuVuc, CaTrucRepository ca,
                        DiemKiemTraRepository diem, KetQuaKiemTraRepository ketQua) {
        this.phanCong = phanCong;
        this.khuVuc = khuVuc;
        this.ca = ca;
        this.diem = diem;
        this.ketQua = ketQua;
    }

    @Transactional(readOnly = true)
    public TuanTraDto.BaoCao baoCao(LocalDate from, LocalDate to, UUID caTrucId, UUID khuVucId, UUID chiBaoVe) {
        PatrolTen.kiemKhoangNgay(from, to);
        Map<UUID, CaTruc> caTheoId = ca.findAll().stream().collect(Collectors.toMap(CaTruc::getId, Function.identity()));
        Map<UUID, String> tenKhuVuc = PatrolTen.tenKhuVuc(khuVuc);

        List<PhanCong> ds = phanCong.findByNgayBetweenOrderByNgayAsc(from, to).stream()
                .filter(p -> caTrucId == null || p.getCaTrucId().equals(caTrucId))
                .filter(p -> khuVucId == null || p.getKhuVucId().equals(khuVucId))
                .filter(p -> chiBaoVe == null || p.getBaoVeId().equals(chiBaoVe))
                .sorted(Comparator.comparing(PhanCong::getNgay)
                        .thenComparing(p -> caTheoId.get(p.getCaTrucId()).getGioBatDau())
                        .thenComparing(p -> tenKhuVuc.getOrDefault(p.getKhuVucId(), ""))
                        .thenComparing(PhanCong::getBaoVeTen))
                .toList();
        if (ds.isEmpty()) {
            return new TuanTraDto.BaoCao(from, to, List.of(), List.of());
        }

        Map<UUID, List<DiemKiemTra>> diemTheoKhuVuc = diem.findByKhuVucIdIn(
                        ds.stream().map(PhanCong::getKhuVucId).collect(Collectors.toSet())).stream()
                .sorted(Comparator.comparingInt(DiemKiemTra::getThuTu).thenComparing(DiemKiemTra::getTen))
                .collect(Collectors.groupingBy(DiemKiemTra::getKhuVucId));
        Map<UUID, Map<UUID, KetQuaKiemTra>> kqTheoPhanCong = ketQua.findByPhanCongIdIn(
                        ds.stream().map(PhanCong::getId).toList()).stream()
                .collect(Collectors.groupingBy(KetQuaKiemTra::getPhanCongId,
                        Collectors.toMap(KetQuaKiemTra::getDiemKiemTraId, Function.identity())));

        List<TuanTraDto.TongHop> tongHop = new ArrayList<>();
        List<TuanTraDto.DongBaoCao> chiTiet = new ArrayList<>();
        for (PhanCong p : ds) {
            String tenCa = caTheoId.get(p.getCaTrucId()).getTen();
            String kv = tenKhuVuc.get(p.getKhuVucId());
            Map<UUID, KetQuaKiemTra> kqs = kqTheoPhanCong.getOrDefault(p.getId(), Map.of());
            int tong = 0, ok = 0, vanDe = 0;
            for (DiemKiemTra d : diemTheoKhuVuc.getOrDefault(p.getKhuVucId(), List.of())) {
                KetQuaKiemTra kq = kqs.get(d.getId());
                if (!d.isDangDung() && kq == null) continue;
                tong++;
                String trangThai = kq == null ? KetQuaKiemTra.CHUA_KIEM_TRA : kq.getTrangThai();
                if (KetQuaKiemTra.OK.equals(trangThai)) ok++;
                if (KetQuaKiemTra.VAN_DE.equals(trangThai)) vanDe++;
                chiTiet.add(new TuanTraDto.DongBaoCao(p.getId(), p.getNgay(), tenCa, kv, p.getBaoVeTen(),
                        d.getTen(), trangThai,
                        kq == null ? null : kq.getGhiChu(),
                        kq == null ? null : kq.getAnhUrl(),
                        kq == null ? null : kq.getKiemTraLuc()));
            }
            tongHop.add(new TuanTraDto.TongHop(p.getId(), p.getNgay(), tenCa, kv, p.getBaoVeTen(),
                    tong, ok + vanDe, ok, vanDe, tong - ok - vanDe));
        }
        return new TuanTraDto.BaoCao(from, to, tongHop, chiTiet);
    }
}
```

- [ ] **Step 4: Chạy, xác nhận pass**

Run: như Step 2. Expected: PASS (5 test).

- [ ] **Step 5: Commit**

```bash
git add backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolReportService.java \
        backend/access-service/src/test/java/vn/edu/srp/access/patrol/PatrolReportServiceTest.java
git commit -m "feat:[BE][Patrol] Bao cao tuan tra theo phan cong, gom diem chua kiem tra"
```

---

### Task 6: Xuất Excel + PatrolReportController

**Files:**
- Modify: `backend/access-service/pom.xml` (thêm `poi-ooxml`)
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolExcelExporter.java`
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolReportController.java`
- Test: `backend/access-service/src/test/java/vn/edu/srp/access/patrol/PatrolExcelExporterTest.java`, `PatrolReportControllerTest.java`

**Interfaces:**
- Consumes: `PatrolReportService.baoCao` (Task 5), property `patrol.public-base-url` (Task 2).
- Produces: `PatrolExcelExporter.xuat(TuanTraDto.BaoCao): byte[]`; `GET /security/patrol/reports?from&to&caTrucId&khuVucId` (JSON `BaoCao`) và `GET /security/patrol/reports/export.xlsx?...` (file). Header `X-User-Id` + `X-Roles`: có `ADMIN` hoặc `MANAGER` → mọi ca; ngược lại → chỉ phân công của `X-User-Id`.

- [ ] **Step 1: Thêm phụ thuộc POI** — trong `backend/access-service/pom.xml`, thêm vào `<dependencies>` (cạnh các dependency khác):

```xml
        <!-- Xuat bao cao tuan tra ra Excel (spec 2026-10-20 muc 7). Ban co san trong ~/.m2. -->
        <dependency>
            <groupId>org.apache.poi</groupId>
            <artifactId>poi-ooxml</artifactId>
            <version>5.5.1</version>
        </dependency>
```

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q -pl access-service dependency:resolve`
Expected: không lỗi. Nếu báo thiếu artifact khi offline, chạy lại KHÔNG có `-o` một lần (cần mạng) rồi quay lại `-o`.

- [ ] **Step 2: Viết test exporter**

```java
package vn.edu.srp.access.patrol;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PatrolExcelExporterTest {

    PatrolExcelExporter exporter = new PatrolExcelExporter("http://localhost:5173/");

    @Test
    void haiSheetDungCotVaLinkAnhQuaTrangXemAnh() throws Exception {
        UUID pc = UUID.randomUUID();
        LocalDate ngay = LocalDate.of(2026, 10, 20);
        var bc = new TuanTraDto.BaoCao(ngay, ngay,
                List.of(new TuanTraDto.TongHop(pc, ngay, "Sang", "Tang ham B1", "Bao Ve A", 2, 1, 0, 1, 1)),
                List.of(
                        new TuanTraDto.DongBaoCao(pc, ngay, "Sang", "Tang ham B1", "Bao Ve A", "Cua thoat hiem",
                                "VAN_DE", "bi chan", "/api/v1/residence/files/a b.jpg", Instant.parse("2026-10-20T01:30:00Z")),
                        new TuanTraDto.DongBaoCao(pc, ngay, "Sang", "Tang ham B1", "Bao Ve A", "Binh chua chay",
                                "CHUA_KIEM_TRA", null, null, null)));

        byte[] file = exporter.xuat(bc);

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(file))) {
            Sheet s = wb.getSheet("Tuan tra");
            assertThat(s.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Ngày");
            assertThat(s.getRow(0).getCell(8).getStringCellValue()).isEqualTo("Giờ kiểm tra");
            assertThat(s.getLastRowNum()).isEqualTo(2);
            assertThat(s.getRow(1).getCell(5).getStringCellValue()).isEqualTo("Có vấn đề");
            assertThat(s.getRow(1).getCell(7).getHyperlink().getAddress())
                    .isEqualTo("http://localhost:5173/xem-anh?u=%2Fapi%2Fv1%2Fresidence%2Ffiles%2Fa+b.jpg");
            assertThat(s.getRow(1).getCell(8).getStringCellValue()).isEqualTo("20/10/2026 08:30");
            assertThat(s.getRow(2).getCell(5).getStringCellValue()).isEqualTo("Chưa kiểm tra");

            Sheet t = wb.getSheet("Tong hop");
            assertThat(t.getRow(1).getCell(3).getStringCellValue()).isEqualTo("Bao Ve A");
            assertThat(t.getRow(1).getCell(8).getNumericCellValue()).isEqualTo(1.0);
        }
    }
}
```

- [ ] **Step 3: Chạy, xác nhận fail**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service -Dtest=PatrolExcelExporterTest`
Expected: FAIL — `cannot find symbol: class PatrolExcelExporter`.

- [ ] **Step 4: Viết exporter**

```java
package vn.edu.srp.access.patrol;

import org.apache.poi.common.usermodel.HyperlinkType;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Hyperlink;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/**
 * Bao cao tuan tra -> .xlsx (spec muc 7). SXSSF de bao cao dai khong an het RAM. Link anh tro
 * ve trang /xem-anh cua web (trang do tai anh kem token) — anh qua gateway can dang nhap.
 */
@Component
public class PatrolExcelExporter {

    private static final DateTimeFormatter NGAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter GIO = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(CaTrucClock.VN);
    private static final Map<String, String> NHAN = Map.of(
            KetQuaKiemTra.OK, "OK",
            KetQuaKiemTra.VAN_DE, "Có vấn đề",
            KetQuaKiemTra.CHUA_KIEM_TRA, "Chưa kiểm tra");
    private static final String[] COT_CHI_TIET = {
            "Ngày", "Ca", "Khu vực", "Bảo vệ", "Điểm kiểm tra", "Trạng thái", "Ghi chú", "Ảnh", "Giờ kiểm tra"};
    private static final String[] COT_TONG_HOP = {
            "Ngày", "Ca", "Khu vực", "Bảo vệ", "Tổng điểm", "Đã kiểm tra", "OK", "Có vấn đề", "Chưa kiểm tra"};

    private final String publicBaseUrl;

    PatrolExcelExporter(@Value("${patrol.public-base-url:http://localhost:5173}") String publicBaseUrl) {
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    public byte[] xuat(TuanTraDto.BaoCao bc) {
        try (SXSSFWorkbook wb = new SXSSFWorkbook(100); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle dam = wb.createCellStyle();
            Font font = wb.createFont();
            font.setBold(true);
            dam.setFont(font);

            Sheet s = wb.createSheet("Tuan tra");
            tieuDe(s, COT_CHI_TIET, dam, new int[]{12, 10, 18, 20, 26, 14, 40, 12, 18});
            int r = 1;
            for (TuanTraDto.DongBaoCao d : bc.chiTiet()) {
                Row row = s.createRow(r++);
                row.createCell(0).setCellValue(d.ngay().format(NGAY));
                row.createCell(1).setCellValue(d.caTruc());
                row.createCell(2).setCellValue(d.khuVuc());
                row.createCell(3).setCellValue(d.baoVe());
                row.createCell(4).setCellValue(d.diem());
                row.createCell(5).setCellValue(NHAN.getOrDefault(d.trangThai(), d.trangThai()));
                row.createCell(6).setCellValue(d.ghiChu() == null ? "" : d.ghiChu());
                Cell anh = row.createCell(7);
                if (d.anhUrl() != null) {
                    anh.setCellValue("Xem ảnh");
                    Hyperlink link = wb.getCreationHelper().createHyperlink(HyperlinkType.URL);
                    link.setAddress(publicBaseUrl + "/xem-anh?u=" + URLEncoder.encode(d.anhUrl(), StandardCharsets.UTF_8));
                    anh.setHyperlink(link);
                }
                row.createCell(8).setCellValue(d.kiemTraLuc() == null ? "" : GIO.format(d.kiemTraLuc()));
            }

            Sheet t = wb.createSheet("Tong hop");
            tieuDe(t, COT_TONG_HOP, dam, new int[]{12, 10, 18, 20, 11, 12, 8, 11, 13});
            r = 1;
            for (TuanTraDto.TongHop h : bc.tongHop()) {
                Row row = t.createRow(r++);
                row.createCell(0).setCellValue(h.ngay().format(NGAY));
                row.createCell(1).setCellValue(h.caTruc());
                row.createCell(2).setCellValue(h.khuVuc());
                row.createCell(3).setCellValue(h.baoVe());
                row.createCell(4).setCellValue(h.tongDiem());
                row.createCell(5).setCellValue(h.daKiemTra());
                row.createCell(6).setCellValue(h.ok());
                row.createCell(7).setCellValue(h.vanDe());
                row.createCell(8).setCellValue(h.chuaKiemTra());
            }

            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void tieuDe(Sheet sheet, String[] cot, CellStyle dam, int[] doRongKyTu) {
        Row row = sheet.createRow(0);
        for (int i = 0; i < cot.length; i++) {
            Cell c = row.createCell(i);
            c.setCellValue(cot[i]);
            c.setCellStyle(dam);
            sheet.setColumnWidth(i, doRongKyTu[i] * 256);
        }
    }
}
```

- [ ] **Step 5: Chạy, xác nhận pass**

Run: như Step 3. Expected: PASS.

- [ ] **Step 6: Viết test controller**

```java
package vn.edu.srp.access.patrol;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import vn.edu.srp.access.AccessExceptionHandler;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PatrolReportControllerTest {

    PatrolReportService service = mock(PatrolReportService.class);
    PatrolExcelExporter exporter = mock(PatrolExcelExporter.class);
    MockMvc mvc;
    static final UUID USER = UUID.randomUUID();
    static final LocalDate NGAY = LocalDate.of(2026, 10, 20);

    @BeforeEach
    void dung() {
        mvc = MockMvcBuilders.standaloneSetup(new PatrolReportController(service, exporter))
                .setControllerAdvice(new AccessExceptionHandler()).build();
        when(service.baoCao(any(), any(), any(), any(), any()))
                .thenReturn(new TuanTraDto.BaoCao(NGAY, NGAY, List.of(), List.of()));
    }

    @Test
    void quanLyXemMoiCa() throws Exception {
        mvc.perform(get("/security/patrol/reports").header("X-User-Id", USER).header("X-Roles", "MANAGER")
                        .param("from", "2026-10-20").param("to", "2026-10-20"))
                .andExpect(status().isOk());
        verify(service).baoCao(NGAY, NGAY, null, null, null);
    }

    @Test
    void baoVeChiXemCuaMinh() throws Exception {
        mvc.perform(get("/security/patrol/reports").header("X-User-Id", USER).header("X-Roles", "SECURITY")
                        .param("from", "2026-10-20").param("to", "2026-10-20"))
                .andExpect(status().isOk());
        verify(service).baoCao(NGAY, NGAY, null, null, USER);
    }

    @Test
    void xuatExcelTraFileDinhKem() throws Exception {
        when(exporter.xuat(any())).thenReturn(new byte[]{1, 2, 3});
        mvc.perform(get("/security/patrol/reports/export.xlsx").header("X-User-Id", USER).header("X-Roles", "ADMIN")
                        .param("from", "2026-10-20").param("to", "2026-10-20"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"bao-cao-tuan-tra_2026-10-20_2026-10-20.xlsx\""));
        verify(service).baoCao(any(), any(), isNull(), isNull(), isNull());
    }
}
```

- [ ] **Step 7: Chạy, xác nhận fail**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service -Dtest=PatrolReportControllerTest`
Expected: FAIL — `cannot find symbol: class PatrolReportController`.

- [ ] **Step 8: Viết controller**

```java
package vn.edu.srp.access.patrol;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Bao cao tuan tra. Qua gateway la /api/v1/access/security/patrol/reports/** — GET cho ADMIN,
 * MANAGER, SECURITY. Pham vi theo X-Roles: ADMIN/MANAGER xem moi ca, con lai chi phan cong cua
 * chinh X-User-Id.
 */
@RestController
@RequestMapping("/security/patrol/reports")
public class PatrolReportController {

    static final MediaType XLSX = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final PatrolReportService service;
    private final PatrolExcelExporter exporter;

    PatrolReportController(PatrolReportService service, PatrolExcelExporter exporter) {
        this.service = service;
        this.exporter = exporter;
    }

    @GetMapping
    TuanTraDto.BaoCao report(@RequestHeader("X-User-Id") UUID userId, @RequestHeader("X-Roles") String roles,
                             @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                             @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                             @RequestParam(required = false) UUID caTrucId,
                             @RequestParam(required = false) UUID khuVucId) {
        return service.baoCao(from, to, caTrucId, khuVucId, chiCuaToi(userId, roles));
    }

    @GetMapping("/export.xlsx")
    ResponseEntity<byte[]> export(@RequestHeader("X-User-Id") UUID userId, @RequestHeader("X-Roles") String roles,
                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                  @RequestParam(required = false) UUID caTrucId,
                                  @RequestParam(required = false) UUID khuVucId) {
        byte[] file = exporter.xuat(service.baoCao(from, to, caTrucId, khuVucId, chiCuaToi(userId, roles)));
        String ten = "bao-cao-tuan-tra_" + from + "_" + to + ".xlsx";
        return ResponseEntity.ok()
                .contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(ten).build().toString())
                .body(file);
    }

    /** null = khong loc theo bao ve (ADMIN/MANAGER). */
    static UUID chiCuaToi(UUID userId, String roles) {
        Set<String> r = Arrays.stream(roles.split(",")).map(String::trim).collect(Collectors.toSet());
        return r.contains("ADMIN") || r.contains("MANAGER") ? null : userId;
    }
}
```

- [ ] **Step 9: Chạy, xác nhận pass; chạy toàn bộ access-service**

Run: `TEST_DB_URL=jdbc:postgresql://localhost:55432/srp_tuantra_test JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service`
Expected: BUILD SUCCESS, 0 failure. Kiểm DB chung vẫn `11`.

- [ ] **Step 10: Commit**

```bash
git add backend/access-service/pom.xml \
        backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolExcelExporter.java \
        backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolReportController.java \
        backend/access-service/src/test/java/vn/edu/srp/access/patrol/PatrolExcelExporterTest.java \
        backend/access-service/src/test/java/vn/edu/srp/access/patrol/PatrolReportControllerTest.java
git commit -m "feat:[BE][Patrol] API bao cao tuan tra va xuat Excel"
```

---

### Task 7: Khóa xóa phân công có kết quả và đổi giờ ca đã có lịch

**Files:**
- Modify: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolAdminService.java`
- Modify (test): `backend/access-service/src/test/java/vn/edu/srp/access/patrol/PatrolAdminServiceTest.java`

**Interfaces:**
- Consumes: `KetQuaKiemTraRepository.existsByPhanCongId`, `PhanCongRepository.existsByCaTrucId` (Task 1).
- Produces: constructor `PatrolAdminService(KhuVucRepository, DiemKiemTraRepository, CaTrucRepository, PhanCongRepository, KetQuaKiemTraRepository)`.

- [ ] **Step 1: Sửa test** — trong `PatrolAdminServiceTest`: thêm field `KetQuaKiemTraRepository ketQua = mock(KetQuaKiemTraRepository.class);`, đổi dòng dựng service thành `service = new PatrolAdminService(khuVuc, diem, ca, phanCong, ketQua);`, và thêm:

```java
    @Test
    void khongXoaPhanCongDaCoKetQua() {
        UUID id = UUID.randomUUID();
        when(phanCong.existsById(id)).thenReturn(true);
        when(ketQua.existsByPhanCongId(id)).thenReturn(true);
        assertThatThrownBy(() -> service.xoaPhanCong(id))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.CONFLICT));
        verify(phanCong, never()).deleteById(any());
    }

    @Test
    void khongDoiGioCaDaCoLich() {
        CaTruc sang = new CaTruc("Sang", LocalTime.of(6, 0), LocalTime.of(14, 0));
        when(ca.findById(sang.getId())).thenReturn(Optional.of(sang));
        when(phanCong.existsByCaTrucId(sang.getId())).thenReturn(true);
        assertThatThrownBy(() -> service.suaCa(sang.getId(),
                new PatrolDto.CaTrucRequest("Sang", LocalTime.of(7, 0), LocalTime.of(15, 0), null)))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void caDaCoLichVanDoiTenDuoc() {
        CaTruc sang = new CaTruc("Sang", LocalTime.of(6, 0), LocalTime.of(14, 0));
        when(ca.findById(sang.getId())).thenReturn(Optional.of(sang));
        when(phanCong.existsByCaTrucId(sang.getId())).thenReturn(true);
        var kq = service.suaCa(sang.getId(),
                new PatrolDto.CaTrucRequest("Ca sang", LocalTime.of(6, 0), LocalTime.of(14, 0), null));
        assertThat(kq.ten()).isEqualTo("Ca sang");
    }
```

- [ ] **Step 2: Chạy, xác nhận fail**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service -Dtest=PatrolAdminServiceTest`
Expected: FAIL — constructor không khớp.

- [ ] **Step 3: Sửa service** — trong `PatrolAdminService`:
  - Thêm field `private final KetQuaKiemTraRepository ketQua;`, thêm tham số cuối vào constructor và gán.
  - Trong `suaCa`, ngay sau dòng `CaTruc c = timCa(id);` thêm:

```java
        boolean doiGio = !c.getGioBatDau().equals(req.gioBatDau()) || !c.getGioKetThuc().equals(req.gioKetThuc());
        if (doiGio && phanCong.existsByCaTrucId(id)) {
            // Doi gio ca da co lich la viet lai lich su: bao cao/ban giao cu se sai gio.
            throw new AccessApiException(HttpStatus.CONFLICT, "ca da co lich truc, tao ca moi thay vi doi gio");
        }
```
  - Trong `xoaPhanCong`, sau khối kiểm `existsById` thêm:

```java
        if (ketQua.existsByPhanCongId(id)) {
            throw new AccessApiException(HttpStatus.CONFLICT, "phan cong da co ket qua tuan tra, khong xoa duoc");
        }
```

- [ ] **Step 4: Chạy, xác nhận pass**

Run: `TEST_DB_URL=jdbc:postgresql://localhost:55432/srp_tuantra_test JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service -Dtest='vn.edu.srp.access.patrol.*Test'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolAdminService.java \
        backend/access-service/src/test/java/vn/edu/srp/access/patrol/PatrolAdminServiceTest.java
git commit -m "feat:[BE][Patrol] Khoa xoa phan cong da co ket qua va doi gio ca da co lich"
```

---

### Task 8: Gateway — mở GET báo cáo cho ADMIN/MANAGER/SECURITY

**Files:**
- Modify: `backend/api-gateway/src/main/java/vn/edu/srp/gateway/config/SecurityConfig.java`
- Test: `backend/api-gateway/src/test/java/vn/edu/srp/gateway/GatewayErrorTest.java`

- [ ] **Step 1: Thêm test** ngay sau `patrolAdminStaysNarrow()`:

```java
    @Test
    @DisplayName("bao cao tuan tra: admin, quan ly, bao ve doc duoc; cu dan bi chan")
    void patrolReportsReadable() {
        for (String token : List.of("hop-le-admin", "hop-le-quanly", "hop-le-baove")) {
            client.get().uri("/api/v1/access/security/patrol/reports?from=2026-10-20&to=2026-10-20")
                    .header("Authorization", "Bearer " + token)
                    .exchange()
                    .expectStatus().value(status -> org.assertj.core.api.Assertions.assertThat(status).isNotIn(401, 403));
        }
        client.get().uri("/api/v1/access/security/patrol/reports/export.xlsx?from=2026-10-20&to=2026-10-20")
                .header("Authorization", "Bearer hop-le-cudan")
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    @DisplayName("mo bao cao KHONG mo /patrol/me cho quan ly")
    void patrolMeStaysGuardOnly() {
        client.get().uri("/api/v1/access/security/patrol/me/current")
                .header("Authorization", "Bearer hop-le-quanly")
                .exchange()
                .expectStatus().isForbidden();
    }
```

- [ ] **Step 2: Chạy, xác nhận fail**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl api-gateway -Dtest=GatewayErrorTest`
Expected: FAIL — admin/quản lý nhận 403 ở `/reports`.

- [ ] **Step 3: Thêm luật** — trong `SecurityConfig.java`, ngay SAU hai luật `patrol/admin` và TRƯỚC `.pathMatchers("/api/v1/access/**").hasRole("SECURITY")`:

```java
                        // Bao cao tuan tra: chi DOC; bao ve bi loc ve phan cong cua minh o service.
                        .pathMatchers(HttpMethod.GET, "/api/v1/access/security/patrol/reports/**")
                                .hasAnyRole("ADMIN", "MANAGER", "SECURITY")
```

- [ ] **Step 4: Chạy toàn bộ api-gateway, xác nhận pass**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl api-gateway`
Expected: BUILD SUCCESS.

- [ ] **Step 5: Commit**

```bash
git add backend/api-gateway/src/main/java/vn/edu/srp/gateway/config/SecurityConfig.java \
        backend/api-gateway/src/test/java/vn/edu/srp/gateway/GatewayErrorTest.java
git commit -m "feat:[BE][Gateway] Mo GET bao cao tuan tra cho ADMIN, MANAGER, SECURITY"
```

---

### Task 9: Frontend — API, trang xem ảnh, quyền, route, menu

**Files (trong `fe-tuan-tra`):**
- Modify: `src/api/patrol.ts`
- Create: `src/pages/XemAnhPage.tsx`
- Create (khung tạm, Task 10/11 thay): `src/pages/security/TuanTraTab.tsx`, `src/pages/patrol/PatrolReportsPage.tsx`
- Modify: `src/auth/permissions.ts`, `src/App.tsx`, `src/components/Layout.tsx`

**Interfaces:**
- Produces trong `api/patrol.ts`: kiểu `DiemChecklist`, `CaHienTai`, `TrangThaiDiem = 'OK' | 'VAN_DE'`, `DanhDauInput`, `DongBaoCao`, `TongHop`, `BaoCao`, `BaoCaoQuery`; `patrolGuardApi.current()`, `patrolGuardApi.myAssignments(from, to)`, `patrolGuardApi.mark(phanCongId, diemId, input)`; `patrolReportApi.report(q)`; `taiBaoCaoExcel(q): Promise<void>`. Component `XemAnhPage`, `TuanTraTab`, `PatrolReportsPage`.

- [ ] **Step 1: Thêm vào cuối `src/api/patrol.ts`**

```ts
import { ApiError } from './client';
import { tokens } from './tokens';

export type TrangThaiDiem = 'OK' | 'VAN_DE';

/** Nguyên văn `TuanTraDto.DiemChecklist`. `trangThai` null = chưa kiểm tra trong ca này. */
export interface DiemChecklist {
  diemId: string;
  ten: string;
  huongDan: string | null;
  thuTu: number;
  dangDung: boolean;
  trangThai: TrangThaiDiem | null;
  ghiChu: string | null;
  anhUrl: string | null;
  kiemTraLuc: string | null;
}

/** `phanCong` null = không có ca đang trực hay sắp tới trong 7 ngày. */
export interface CaHienTai {
  phanCong: PhanCong | null;
  dangTrongCa: boolean;
  batDau: string | null;
  ketThuc: string | null;
  tongDiem: number;
  daKiemTra: number;
  diem: DiemChecklist[];
}

export interface DanhDauInput { trangThai: TrangThaiDiem; ghiChu: string | null; anhUrl: string | null }

export interface DongBaoCao {
  phanCongId: string;
  ngay: string;
  caTruc: string;
  khuVuc: string;
  baoVe: string;
  diem: string;
  trangThai: TrangThaiDiem | 'CHUA_KIEM_TRA';
  ghiChu: string | null;
  anhUrl: string | null;
  kiemTraLuc: string | null;
}

export interface TongHop {
  phanCongId: string;
  ngay: string;
  caTruc: string;
  khuVuc: string;
  baoVe: string;
  tongDiem: number;
  daKiemTra: number;
  ok: number;
  vanDe: number;
  chuaKiemTra: number;
}

export interface BaoCao { from: string; to: string; tongHop: TongHop[]; chiTiet: DongBaoCao[] }

export interface BaoCaoQuery { from: string; to: string; caTrucId?: string; khuVucId?: string }

const ME = '/access/security/patrol/me';
const R = '/access/security/patrol/reports';

function chuoiTruyVan(q: BaoCaoQuery): string {
  const p = new URLSearchParams({ from: q.from, to: q.to });
  if (q.caTrucId) p.set('caTrucId', q.caTrucId);
  if (q.khuVucId) p.set('khuVucId', q.khuVucId);
  return p.toString();
}

export const patrolGuardApi = {
  current: () => apiFetch<CaHienTai>(`${ME}/current`),
  myAssignments: (from: string, to: string) => apiFetch<PhanCong[]>(`${ME}/assignments?from=${from}&to=${to}`),
  mark: (phanCongId: string, diemId: string, i: DanhDauInput) =>
    apiFetch<DiemChecklist>(`${ME}/assignments/${phanCongId}/checkpoints/${diemId}`, { method: 'PUT', body: i }),
};

export const patrolReportApi = {
  report: (q: BaoCaoQuery) => apiFetch<BaoCao>(`${R}?${chuoiTruyVan(q)}`),
};

/** Tải file Excel kèm token rồi lưu xuống máy (link thẳng không mang được Authorization). */
export async function taiBaoCaoExcel(q: BaoCaoQuery): Promise<void> {
  const headers: Record<string, string> = {};
  const token = tokens.access();
  if (token) headers.Authorization = `Bearer ${token}`;
  const res = await fetch(`/api/v1${R}/export.xlsx?${chuoiTruyVan(q)}`, { headers });
  if (!res.ok) {
    const data = await res.json().catch(() => ({}));
    throw new ApiError(res.status, data.detail || 'Không xuất được báo cáo');
  }
  const url = URL.createObjectURL(await res.blob());
  const a = document.createElement('a');
  a.href = url;
  a.download = `bao-cao-tuan-tra_${q.from}_${q.to}.xlsx`;
  a.click();
  URL.revokeObjectURL(url);
}
```

Gộp hai dòng `import` mới vào đầu file cạnh `import { apiFetch } from './client';` (thành `import { apiFetch, ApiError } from './client';` và thêm `import { tokens } from './tokens';`) — không để import giữa file.

- [ ] **Step 2: Viết `src/pages/XemAnhPage.tsx`**

```tsx
import { useSearchParams } from 'react-router-dom';
import { AuthenticatedImage } from '../components/AuthenticatedImage';

/** Đích của link "Xem ảnh" trong file Excel: ảnh qua gateway cần token nên phải mở trong app. */
export function XemAnhPage() {
  const [params] = useSearchParams();
  const u = params.get('u') ?? '';
  // Chỉ mở ảnh đã tải lên hệ thống — không cho trang này thành công cụ tải URL bất kỳ kèm token.
  const hopLe = u.startsWith('/api/v1/residence/files/');
  return (
    <div className="fade-in" style={{ display: 'flex', justifyContent: 'center', padding: '1rem' }}>
      {hopLe
        ? <AuthenticatedImage src={u} alt="Ảnh tuần tra" style={{ maxWidth: '100%', maxHeight: '80vh', borderRadius: 'var(--radius-md)' }} />
        : <p style={{ color: 'var(--text-muted)' }}>Đường dẫn ảnh không hợp lệ.</p>}
    </div>
  );
}
```

- [ ] **Step 3: Viết khung tạm**

`src/pages/security/TuanTraTab.tsx`:

```tsx
export function TuanTraTab() {
  return <section className="glass-panel" style={{ padding: '1.25rem' }}>Tuần tra</section>;
}
```

`src/pages/patrol/PatrolReportsPage.tsx`:

```tsx
export function PatrolReportsPage() {
  return <section className="glass-panel" style={{ padding: '1.25rem' }}>Báo cáo tuần tra</section>;
}
```

- [ ] **Step 4: Quyền, route, menu**

`src/auth/permissions.ts` — thêm ngay sau dòng `'/patrol-admin': ...`:

```ts
  '/patrol-reports': ['ADMIN', 'MANAGER'],
  // Đích của link ảnh trong file Excel báo cáo tuần tra.
  '/xem-anh': ['ADMIN', 'MANAGER', 'SECURITY'],
```

(`/security/tuan-tra` kế thừa quyền `/security` = SECURITY.)

`src/App.tsx` — thêm import:

```tsx
import { TuanTraTab } from './pages/security/TuanTraTab';
import { PatrolReportsPage } from './pages/patrol/PatrolReportsPage';
import { XemAnhPage } from './pages/XemAnhPage';
```

thêm route con trong khối `security`, ngay sau `<Route path="cua" element={<CuaTab />} />`:

```tsx
          <Route path="tuan-tra" element={<TuanTraTab />} />
```

và ngay sau route `patrol-admin`:

```tsx
        <Route path="patrol-reports" element={<RequireRole><PatrolReportsPage /></RequireRole>} />
        <Route path="xem-anh" element={<RequireRole><XemAnhPage /></RequireRole>} />
```

`src/components/Layout.tsx` — thêm `Footprints, FileSpreadsheet` vào danh sách import `lucide-react` (dòng 2); trong `securityChildren` thêm ngay sau mục `/security/cua`:

```tsx
    { path: '/security/tuan-tra', label: 'Tuần tra', icon: Footprints },
```

và trong `navItems` ngay sau mục `/patrol-admin`:

```tsx
    { path: '/patrol-reports', icon: FileSpreadsheet, label: 'Báo cáo tuần tra' },
```

- [ ] **Step 5: Kiểm kiểu**

Run: `npx tsc -b` (trong `fe-tuan-tra`). Expected: không `error TS`.

- [ ] **Step 6: Commit**

```bash
git add src/api/patrol.ts src/pages/XemAnhPage.tsx src/pages/security/TuanTraTab.tsx \
        src/pages/patrol/PatrolReportsPage.tsx src/auth/permissions.ts src/App.tsx src/components/Layout.tsx
git commit -m "feat:[FE][Patrol] API bao ve va bao cao, trang xem anh, route tuan tra"
```

---

### Task 10: Frontend — tab Tuần tra của bảo vệ

**Files (trong `fe-tuan-tra`):**
- Modify: `src/pages/security/TuanTraTab.tsx` (thay toàn bộ khung tạm)

**Interfaces:**
- Consumes: `patrolGuardApi`, kiểu `CaHienTai`, `DiemChecklist` (Task 9); `filesApi.upload(file): Promise<string>` (`src/api/files.ts`); `AuthenticatedImage` (`src/components/AuthenticatedImage.tsx`); `ApiError` (`src/api/client.ts`).
- Produces: `TuanTraTab` (Task 11 gắn thêm `BaoCaoPanel` vào cuối trang).

- [ ] **Step 1: Viết `TuanTraTab.tsx`**

```tsx
import { useCallback, useEffect, useState } from 'react';
import { AlertTriangle, Camera, CheckCircle2, Footprints, Lock } from 'lucide-react';
import { patrolGuardApi, type CaHienTai, type DiemChecklist } from '../../api/patrol';
import { filesApi } from '../../api/files';
import { ApiError } from '../../api/client';
import { AuthenticatedImage } from '../../components/AuthenticatedImage';

const loiCua = (e: unknown) => (e instanceof ApiError ? e.detail : 'Không gọi được máy chủ');
const gio = (iso: string | null) => (iso ? new Date(iso).toLocaleString('vi-VN', { hour: '2-digit', minute: '2-digit', day: '2-digit', month: '2-digit' }) : '');

/** Checklist tuần tra của ca hiện tại. Ngoài ca: chỉ xem (backend cũng chặn ghi — Q2). */
export function TuanTraTab() {
  const [ca, setCa] = useState<CaHienTai | null>(null);
  const [loi, setLoi] = useState<string | null>(null);
  const [moVanDe, setMoVanDe] = useState<string | null>(null);
  const [ghiChu, setGhiChu] = useState('');
  const [anh, setAnh] = useState<File | null>(null);
  const [dangGui, setDangGui] = useState(false);

  const tai = useCallback(async () => {
    try { setCa(await patrolGuardApi.current()); } catch (e) { setLoi(loiCua(e)); }
  }, []);
  useEffect(() => { void tai(); }, [tai]);

  const danhDau = async (d: DiemChecklist, trangThai: 'OK' | 'VAN_DE') => {
    if (!ca?.phanCong) return;
    setLoi(null);
    setDangGui(true);
    try {
      let anhUrl: string | null = null;
      if (trangThai === 'VAN_DE') {
        if (!ghiChu.trim() || !anh) { setLoi('Có vấn đề thì phải ghi chú và chụp ảnh.'); return; }
        anhUrl = await filesApi.upload(anh);
      }
      await patrolGuardApi.mark(ca.phanCong.id, d.diemId, { trangThai, ghiChu: trangThai === 'VAN_DE' ? ghiChu.trim() : null, anhUrl });
      setMoVanDe(null); setGhiChu(''); setAnh(null);
      await tai();
    } catch (e) { setLoi(loiCua(e)); } finally { setDangGui(false); }
  };

  if (!ca) return <section className="glass-panel" style={{ padding: '1.25rem' }}>{loi ?? 'Đang tải…'}</section>;
  const pc = ca.phanCong;
  const chiXem = !ca.dangTrongCa;
  const phanTram = ca.tongDiem ? Math.round((ca.daKiemTra / ca.tongDiem) * 100) : 0;

  return (
    <section className="glass-panel" style={{ padding: '1.25rem', display: 'flex', flexDirection: 'column', gap: '1rem' }}>
      <h2 style={{ display: 'flex', alignItems: 'center', gap: '.55rem', fontSize: '1.05rem' }}><Footprints className="w-4 h-4" /> Tuần tra</h2>
      {loi && <div className="badge badge-warning" style={{ display: 'block' }}>{loi}</div>}
      {!pc ? (
        <p style={{ color: 'var(--text-muted)' }}>Bạn không có ca trực nào hôm nay hoặc trong 7 ngày tới.</p>
      ) : (
        <>
          <div style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: '.5rem' }}>
            <div>
              <b>{pc.khuVucTen}</b> · Ca {pc.caTrucTen} · {gio(ca.batDau)} – {gio(ca.ketThuc)}
              {chiXem && <span className="badge badge-warning" style={{ marginLeft: '.5rem' }}><Lock className="w-3 h-3" /> {ca.batDau && new Date(ca.batDau) > new Date() ? 'Ca sắp tới — chỉ xem' : 'Ngoài ca trực — chỉ xem'}</span>}
            </div>
            <b>{ca.daKiemTra}/{ca.tongDiem} điểm</b>
          </div>
          <div style={{ height: 8, background: 'var(--surface-solid)', borderRadius: 4, overflow: 'hidden' }}>
            <div style={{ width: `${phanTram}%`, height: '100%', background: 'var(--success-color)' }} />
          </div>
          {ca.diem.length === 0 && <p style={{ color: 'var(--text-muted)' }}>Khu vực chưa có điểm kiểm tra.</p>}
          {ca.diem.map(d => (
            <div key={d.diemId} className="glass-panel" style={{ padding: '.85rem', opacity: d.dangDung ? 1 : 0.55 }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', gap: '.5rem', flexWrap: 'wrap', alignItems: 'center' }}>
                <div>
                  <b>{d.thuTu + 1}. {d.ten}</b>
                  {d.huongDan && <small style={{ display: 'block', color: 'var(--text-muted)' }}>{d.huongDan}</small>}
                </div>
                <div style={{ display: 'flex', gap: '.4rem', alignItems: 'center' }}>
                  {d.trangThai === 'OK' && <span className="badge badge-success"><CheckCircle2 className="w-3 h-3" /> OK · {gio(d.kiemTraLuc)}</span>}
                  {d.trangThai === 'VAN_DE' && <span className="badge badge-warning"><AlertTriangle className="w-3 h-3" /> Có vấn đề · {gio(d.kiemTraLuc)}</span>}
                  {!chiXem && d.dangDung && <>
                    <button type="button" className="btn btn-primary" disabled={dangGui} onClick={() => void danhDau(d, 'OK')}>OK</button>
                    <button type="button" className="btn btn-secondary" disabled={dangGui}
                      onClick={() => { setMoVanDe(moVanDe === d.diemId ? null : d.diemId); setGhiChu(''); setAnh(null); }}>Có vấn đề</button>
                  </>}
                </div>
              </div>
              {d.trangThai === 'VAN_DE' && (
                <div style={{ marginTop: '.5rem', display: 'flex', gap: '.75rem', alignItems: 'flex-start' }}>
                  {d.anhUrl && <AuthenticatedImage src={d.anhUrl} alt={`Ảnh ${d.ten}`} style={{ width: 96, height: 72, objectFit: 'cover', borderRadius: 'var(--radius-md)' }} />}
                  <span>{d.ghiChu}</span>
                </div>
              )}
              {moVanDe === d.diemId && !chiXem && (
                <div style={{ marginTop: '.75rem', display: 'flex', flexDirection: 'column', gap: '.5rem' }}>
                  <textarea className="form-input" rows={2} placeholder="Mô tả vấn đề (bắt buộc)" value={ghiChu} onChange={e => setGhiChu(e.target.value)} />
                  <label className="btn btn-secondary" style={{ alignSelf: 'flex-start' }}>
                    <Camera className="w-4 h-4" /> {anh ? anh.name : 'Chụp / chọn ảnh (bắt buộc)'}
                    <input type="file" accept="image/*" capture="environment" hidden onChange={e => setAnh(e.target.files?.[0] ?? null)} />
                  </label>
                  <button type="button" className="btn btn-primary" style={{ alignSelf: 'flex-start' }}
                    disabled={dangGui || !ghiChu.trim() || !anh} onClick={() => void danhDau(d, 'VAN_DE')}>
                    {dangGui ? 'Đang gửi…' : 'Gửi báo cáo vấn đề'}
                  </button>
                </div>
              )}
            </div>
          ))}
        </>
      )}
    </section>
  );
}
```

- [ ] **Step 2: Kiểm kiểu + build**

Run: `npx tsc -b && npx vite build`. Expected: không `error TS`, build xong.

- [ ] **Step 3: Commit**

```bash
git add src/pages/security/TuanTraTab.tsx
git commit -m "feat:[FE][Patrol] Tab tuan tra: checklist, OK hoac co van de kem anh"
```

---

### Task 11: Frontend — bảng báo cáo + xuất Excel

**Files (trong `fe-tuan-tra`):**
- Create: `src/pages/patrol/BaoCaoPanel.tsx`
- Modify: `src/pages/patrol/PatrolReportsPage.tsx` (thay khung tạm)
- Modify: `src/pages/security/TuanTraTab.tsx` (gắn "Báo cáo của tôi")

**Interfaces:**
- Consumes: `patrolReportApi.report`, `taiBaoCaoExcel`, kiểu `BaoCao`, `BaoCaoQuery`, `patrolAdminApi.zones/shifts` (MANAGER GET được), `tuan.ts` (`dauTuan`, `congNgay`, `isoNgay`), `AuthenticatedImage`.
- Produces: `BaoCaoPanel({ coLoc }: { coLoc: boolean })` — `coLoc` = hiện bộ lọc ca/khu vực (ADMIN/MANAGER); bảo vệ dùng `coLoc={false}` vì không gọi được API admin.

- [ ] **Step 1: Viết `BaoCaoPanel.tsx`**

```tsx
import { useCallback, useEffect, useState } from 'react';
import { Download, Search } from 'lucide-react';
import { patrolAdminApi, patrolReportApi, taiBaoCaoExcel, type BaoCao, type BaoCaoQuery, type CaTruc, type KhuVuc } from '../../api/patrol';
import { ApiError } from '../../api/client';
import { AuthenticatedImage } from '../../components/AuthenticatedImage';
import { congNgay, dauTuan, isoNgay } from './tuan';

const loiCua = (e: unknown) => (e instanceof ApiError ? e.detail : 'Không gọi được máy chủ');
const NHAN: Record<string, { text: string; cls: string }> = {
  OK: { text: 'OK', cls: 'badge-success' },
  VAN_DE: { text: 'Có vấn đề', cls: 'badge-warning' },
  CHUA_KIEM_TRA: { text: 'Chưa kiểm tra', cls: 'badge-warning' },
};

/** Báo cáo tuần tra: lọc ngày (+ ca, khu vực nếu coLoc), bảng tổng hợp/chi tiết, xuất Excel. */
export function BaoCaoPanel({ coLoc }: { coLoc: boolean }) {
  const homNay = new Date();
  const [q, setQ] = useState<BaoCaoQuery>({ from: isoNgay(dauTuan(homNay)), to: isoNgay(congNgay(dauTuan(homNay), 6)) });
  const [bc, setBc] = useState<BaoCao | null>(null);
  const [khuVuc, setKhuVuc] = useState<KhuVuc[]>([]);
  const [ca, setCa] = useState<CaTruc[]>([]);
  const [loi, setLoi] = useState<string | null>(null);
  const [dangTai, setDangTai] = useState(false);

  const xem = useCallback(async (truyVan: BaoCaoQuery) => {
    setLoi(null); setDangTai(true);
    try { setBc(await patrolReportApi.report(truyVan)); } catch (e) { setLoi(loiCua(e)); } finally { setDangTai(false); }
  }, []);

  useEffect(() => {
    void xem(q);
    if (coLoc) {
      void Promise.all([patrolAdminApi.zones(), patrolAdminApi.shifts()])
        .then(([kv, c]) => { setKhuVuc(kv); setCa(c); })
        .catch(e => setLoi(loiCua(e)));
    }
    // Chỉ tải lần đầu; sau đó người dùng bấm "Xem".
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const xuat = async () => {
    setLoi(null);
    try { await taiBaoCaoExcel(q); } catch (e) { setLoi(loiCua(e)); }
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '1rem' }}>
      <form style={{ display: 'flex', gap: '.5rem', flexWrap: 'wrap', alignItems: 'center' }} onSubmit={e => { e.preventDefault(); void xem(q); }}>
        <label>Từ <input className="form-input" type="date" value={q.from} onChange={e => setQ({ ...q, from: e.target.value })} required /></label>
        <label>Đến <input className="form-input" type="date" value={q.to} onChange={e => setQ({ ...q, to: e.target.value })} required /></label>
        {coLoc && <>
          <select className="form-input" value={q.caTrucId ?? ''} onChange={e => setQ({ ...q, caTrucId: e.target.value || undefined })}>
            <option value="">Mọi ca</option>
            {ca.map(c => <option key={c.id} value={c.id}>{c.ten}</option>)}
          </select>
          <select className="form-input" value={q.khuVucId ?? ''} onChange={e => setQ({ ...q, khuVucId: e.target.value || undefined })}>
            <option value="">Mọi khu vực</option>
            {khuVuc.map(k => <option key={k.id} value={k.id}>{k.ten}</option>)}
          </select>
        </>}
        <button className="btn btn-secondary" type="submit" disabled={dangTai}><Search className="w-4 h-4" /> Xem</button>
        <button className="btn btn-primary" type="button" onClick={() => void xuat()} disabled={!bc || bc.tongHop.length === 0}><Download className="w-4 h-4" /> Xuất Excel</button>
      </form>
      {loi && <div className="badge badge-warning" style={{ display: 'block' }}>{loi}</div>}
      {bc && bc.tongHop.length === 0 && <p style={{ color: 'var(--text-muted)' }}>Không có ca trực nào trong khoảng này.</p>}
      {bc && bc.tongHop.length > 0 && <>
        <div className="table-container"><table>
          <thead><tr><th>Ngày</th><th>Ca</th><th>Khu vực</th><th>Bảo vệ</th><th>Đã kiểm tra</th><th>OK</th><th>Có vấn đề</th><th>Chưa kiểm tra</th></tr></thead>
          <tbody>{bc.tongHop.map(t => (
            <tr key={t.phanCongId}>
              <td>{t.ngay}</td><td>{t.caTruc}</td><td>{t.khuVuc}</td><td>{t.baoVe}</td>
              <td>{t.daKiemTra}/{t.tongDiem}</td><td>{t.ok}</td>
              <td style={{ color: t.vanDe ? 'var(--warning-color)' : undefined }}>{t.vanDe}</td>
              <td style={{ color: t.chuaKiemTra ? 'var(--danger-color)' : undefined }}>{t.chuaKiemTra}</td>
            </tr>))}</tbody>
        </table></div>
        <div className="table-container"><table>
          <thead><tr><th>Ngày</th><th>Ca</th><th>Khu vực</th><th>Bảo vệ</th><th>Điểm</th><th>Trạng thái</th><th>Ghi chú</th><th>Ảnh</th></tr></thead>
          <tbody>{bc.chiTiet.map((d, i) => (
            <tr key={`${d.phanCongId}-${i}`}>
              <td>{d.ngay}</td><td>{d.caTruc}</td><td>{d.khuVuc}</td><td>{d.baoVe}</td><td>{d.diem}</td>
              <td><span className={`badge ${NHAN[d.trangThai].cls}`}>{NHAN[d.trangThai].text}</span></td>
              <td>{d.ghiChu || '—'}</td>
              <td>{d.anhUrl ? <AuthenticatedImage src={d.anhUrl} alt={`Ảnh ${d.diem}`} style={{ width: 64, height: 48, objectFit: 'cover', borderRadius: 4 }} /> : '—'}</td>
            </tr>))}</tbody>
        </table></div>
      </>}
    </div>
  );
}
```

- [ ] **Step 2: Thay `PatrolReportsPage.tsx`**

```tsx
import { FileSpreadsheet } from 'lucide-react';
import { BaoCaoPanel } from './BaoCaoPanel';

/** ADMIN/MANAGER xem báo cáo tuần tra mọi ca. */
export function PatrolReportsPage() {
  return (
    <div className="fade-in" style={{ display: 'flex', flexDirection: 'column', gap: '1rem' }}>
      <h1 style={{ display: 'flex', alignItems: 'center', gap: '.6rem', fontSize: '1.4rem' }}>
        <FileSpreadsheet className="w-5 h-5" /> Báo cáo tuần tra
      </h1>
      <section className="glass-panel" style={{ padding: '1.25rem' }}><BaoCaoPanel coLoc /></section>
    </div>
  );
}
```

- [ ] **Step 3: Gắn "Báo cáo của tôi" vào `TuanTraTab.tsx`** — thêm import `import { BaoCaoPanel } from '../patrol/BaoCaoPanel';` và ngay trước thẻ đóng `</section>` cuối cùng của component:

```tsx
      <h3 style={{ fontSize: '.95rem', marginTop: '.5rem' }}>Báo cáo của tôi</h3>
      <BaoCaoPanel coLoc={false} />
```

- [ ] **Step 4: Kiểm kiểu + build**

Run: `npx tsc -b && npx vite build`. Expected: không `error TS`, build xong. Nếu `var(--warning-color)` / `var(--danger-color)` không tồn tại trong `src/index.css`, thay bằng biến màu sẵn có (`grep -n -- '--.*-color' src/index.css`).

- [ ] **Step 5: Commit**

```bash
git add src/pages/patrol/BaoCaoPanel.tsx src/pages/patrol/PatrolReportsPage.tsx src/pages/security/TuanTraTab.tsx
git commit -m "feat:[FE][Patrol] Bao cao tuan tra va xuat Excel cho quan ly va bao ve"
```

---

### Task 12: Kiểm chứng đầu-cuối trên DB nháp

Worktree đã có `.claude/skills/run-smart-apartment-platform` (bản có `CLICK_TEXT`), `.env`, symlink `frontend` từ sprint 1.

- [ ] **Step 1: Dừng bộ chạy chính, chạy access-service của worktree trên DB nháp, dựng phần còn lại**

```bash
/Users/mac/smart-apartment-platform/.claude/skills/run-smart-apartment-platform/dev.sh down
cd /Users/mac/smart-apartment-platform/.claude/worktrees/feat+tuan-tra
DEV=.claude/skills/run-smart-apartment-platform/dev.sh
set -a; . ./.env; set +a
export DB_PORT="${POSTGRES_HOST_PORT:-5432}" DB_NAME=srp_tuantra_test \
       REDIS_PORT="${REDIS_HOST_PORT:-6379}" MONGO_URI="mongodb://localhost:${MONGO_HOST_PORT:-27017}/srp_logs" \
       KAFKA_BOOTSTRAP_SERVERS="localhost:${KAFKA_HOST_PORT:-29092}" SPRING_KAFKA_LISTENER_AUTO_STARTUP=false \
       JAVA_HOME=$(/usr/libexec/java_home -v 21)
(cd backend && ./mvnw -o -q install -DskipTests)
mkdir -p /tmp/srp-dev/logs /tmp/srp-dev/pids
(cd backend && perl -MPOSIX -e 'POSIX::setsid(); exec @ARGV' ./mvnw -o -pl access-service spring-boot:run \
   </dev/null >/tmp/srp-dev/logs/access-service.log 2>&1 & echo $! > /tmp/srp-dev/pids/access-service)
until curl -sf localhost:8083/actuator/health >/dev/null; do sleep 2; done
$DEV up && $DEV smoke
```
Expected: `SMOKE PASS`; `srp` vẫn `11`; `srp_tuantra_test` ở `13`.

- [ ] **Step 2: Tạo ca phủ giờ hiện tại và phân công cho `test.security`**

```bash
G=localhost:8080/api/v1/access/security/patrol
login(){ curl -s -X POST localhost:8080/api/v1/identity/auth/login -H 'Content-Type: application/json' -d "{\"username\":\"$1\",\"password\":\"$2\"}" | jq -r .accessToken; }
A="Authorization: Bearer $(login admin admin123)"; J='Content-Type: application/json'
BD=$(date -v-1H +%H:00); KT=$(date -v+3H +%H:00)
KV=$(curl -s $G/admin/zones -H "$A" | jq -r '.[] | select(.ten=="Tang ham B1") | .id')
[ -z "$KV" ] && KV=$(curl -s -X POST $G/admin/zones -H "$A" -H "$J" -d '{"ten":"Tang ham B1"}' | jq -r .id)
curl -s -X POST $G/admin/zones/$KV/checkpoints -H "$A" -H "$J" -d '{"ten":"Cua thoat hiem","thuTu":1}' >/dev/null
CA=$(curl -s -X POST $G/admin/shifts -H "$A" -H "$J" -d "{\"ten\":\"E2E $BD\",\"gioBatDau\":\"$BD\",\"gioKetThuc\":\"$KT\"}" | jq -r .id)
BV=$(docker exec srp-postgres psql -U srp_admin -d srp -tAc "select id from identity.app_user where username='test.security'")
curl -s -X POST $G/admin/assignments -H "$A" -H "$J" -d "{\"ngay\":\"$(date +%F)\",\"caTrucId\":\"$CA\",\"khuVucId\":\"$KV\",\"baoVeId\":\"$BV\",\"baoVeTen\":\"Test Bao Ve\"}" | jq -c .
```
(Nếu `$KT` < `$BD` do qua nửa đêm thì ca thành ca qua đêm — vẫn hợp lệ.)

- [ ] **Step 3: Bảo vệ đi tuần qua API**

```bash
S="Authorization: Bearer $(login test.security TestSrp@2026)"
CUR=$(curl -s $G/me/current -H "$S"); echo "$CUR" | jq '{dangTrongCa, tongDiem, daKiemTra}'
PC=$(echo "$CUR" | jq -r .phanCong.id); D1=$(echo "$CUR" | jq -r '.diem[0].diemId'); D2=$(echo "$CUR" | jq -r '.diem[1].diemId')
curl -s -X PUT $G/me/assignments/$PC/checkpoints/$D1 -H "$S" -H "$J" -d '{"trangThai":"OK"}' | jq -c .
printf '\xff\xd8\xff\xe0' > /tmp/srp-dev/anh.jpg
URL=$(curl -s -X POST localhost:8080/api/v1/residence/files/upload -H "$S" -F "file=@/tmp/srp-dev/anh.jpg;type=image/jpeg" | jq -r .url)
curl -s -o /dev/null -w 'van de thieu anh -> %{http_code}\n' -X PUT $G/me/assignments/$PC/checkpoints/$D2 -H "$S" -H "$J" -d '{"trangThai":"VAN_DE","ghiChu":"cua bi chan"}'
curl -s -X PUT $G/me/assignments/$PC/checkpoints/$D2 -H "$S" -H "$J" -d "{\"trangThai\":\"VAN_DE\",\"ghiChu\":\"cua bi chan\",\"anhUrl\":\"$URL\"}" | jq -c .
curl -s $G/me/current -H "$S" | jq '{daKiemTra, tongDiem}'
```
Expected: `dangTrongCa: true`; `van de thieu anh -> 400`; lần cuối `daKiemTra` bằng số điểm đã đánh dấu.

- [ ] **Step 4: Báo cáo + Excel + phân quyền**

```bash
M="Authorization: Bearer $(login test.manager TestSrp@2026)"; T=$(date +%F)
curl -s "$G/reports?from=$T&to=$T" -H "$M" | jq '.tongHop'
curl -s -o /tmp/srp-dev/bao-cao.xlsx -w 'excel %{http_code} %{content_type}\n' "$G/reports/export.xlsx?from=$T&to=$T" -H "$M"
unzip -p /tmp/srp-dev/bao-cao.xlsx xl/sharedStrings.xml | grep -o 'Có vấn đề\|Chưa kiểm tra\|cua bi chan' | sort -u
curl -s "$G/reports?from=$T&to=$T" -H "$S" | jq '[.tongHop[].baoVe] | unique'
curl -s -o /dev/null -w 'xoa phan cong da co ket qua -> %{http_code}\n' -X DELETE $G/admin/assignments/$PC -H "$A"
```
Expected: tổng hợp có dòng của `Test Bao Ve`; `excel 200 application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`; sharedStrings có các chuỗi trên; báo cáo của bảo vệ chỉ `["Test Bao Ve"]`; xóa phân công → `409`.

- [ ] **Step 5: Chụp giao diện và nhìn ảnh**

```bash
SRP_USER=test.security SRP_PASS=TestSrp@2026 node .claude/skills/run-smart-apartment-platform/ui.mjs /security/tuan-tra /tmp/srp-dev/shots/tuan-tra.png
SRP_USER=test.manager SRP_PASS=TestSrp@2026 node .claude/skills/run-smart-apartment-platform/ui.mjs /patrol-reports /tmp/srp-dev/shots/bao-cao.png
```
Mở hai ảnh: tab tuần tra phải có ca, khu vực, thanh tiến độ, điểm OK và điểm "Có vấn đề" kèm ghi chú; trang báo cáo phải có bảng tổng hợp và chi tiết.

- [ ] **Step 6: Trả lại bộ chạy chính**

```bash
.claude/skills/run-smart-apartment-platform/dev.sh down
/Users/mac/smart-apartment-platform/.claude/skills/run-smart-apartment-platform/dev.sh up
/Users/mac/smart-apartment-platform/.claude/skills/run-smart-apartment-platform/dev.sh smoke
```
Expected: `SMOKE PASS`.

- [ ] **Step 7: Push**

```bash
cd /Users/mac/smart-apartment-platform/.claude/worktrees/feat+tuan-tra && git status --porcelain && git push
cd /Users/mac/smart-apartment-platform/.claude/worktrees/fe-tuan-tra && git status --porcelain && git push
```
Expected: `git status --porcelain` rỗng trước khi push.
