# Tuần tra — Sprint 1: Ca trực & phân công — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Admin cấu hình khu vực, điểm kiểm tra, ca trực và phân công bảo vệ theo ngày × ca × khu vực; MANAGER xem được.

**Architecture:** Package mới `vn.edu.srp.access.patrol` trong access-service (entity + repository + service + controller dưới `/security/patrol/admin`), migration V12 trong schema `access`. Gateway mở riêng `/api/v1/access/security/patrol/admin/**` cho ADMIN (ghi) và MANAGER (chỉ GET), đặt TRƯỚC luật `/api/v1/access/**`. Frontend thêm trang `/patrol-admin` 3 tab.

**Tech Stack:** Spring Boot 3.5 / JDK 21, Spring Data JPA, Flyway, Postgres; React + TypeScript + Vite.

Spec: `docs/superpowers/specs/2026-10-20-tuan-tra-ca-truc-design.md` (mục 3, 5, 6, 9 — Sprint 1).

## Global Constraints

- Worktree backend: `/Users/mac/smart-apartment-platform/.claude/worktrees/feat+tuan-tra`; frontend: `/Users/mac/smart-apartment-platform/.claude/worktrees/fe-tuan-tra`. Nhánh `feat/tuan-tra` ở cả hai repo. Mọi lệnh chạy trong worktree, KHÔNG `cd` về checkout chính.
- Migration sprint này là **`V12__tuan_tra_ca_truc.sql`**. Worktree tạo từ `main` (V1–V9); V10–V11 nằm ở `feat/cong-ra-vao`, nhánh đó merge trước.
- **KHÔNG chạy test hay service của worktree trên DB chung `srp`**: `srp` đã có V10–V11 mà worktree không có → Flyway báo lỗi, và chạy lên là ghi V12 vào DB chung. Mọi test access-service chạy với `TEST_DB_URL=jdbc:postgresql://localhost:55432/srp_tuantra_test` (tạo ở Task 1).
- Lệnh Maven (từ `backend/` của worktree): `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q ...`.
- Múi giờ nghiệp vụ: `Asia/Ho_Chi_Minh`.
- Tên cột/bảng/field tiếng Việt không dấu (theo `security_alert`); thông báo lỗi tiếng Việt không dấu, chữ thường (theo `AccessApiException` hiện có).
- Xóa khu vực / điểm / ca = **tắt** (`dang_dung = false`), không xóa cứng. Xóa phân công = xóa cứng (sprint 2 sẽ chặn khi đã có kết quả kiểm tra).
- Commit message: `feat:[BE][Patrol] ...` / `feat:[FE][Patrol] ...`; KHÔNG thêm dòng Co-Authored-By hay "Generated with Claude Code".

---

## File Structure

Backend (`backend/access-service/src/main/java/vn/edu/srp/access/patrol/`):

| File | Trách nhiệm |
|---|---|
| `KhuVuc.java`, `DiemKiemTra.java`, `CaTruc.java`, `PhanCong.java` | Entity JPA, một bảng mỗi file |
| `KhuVucRepository.java`, `DiemKiemTraRepository.java`, `CaTrucRepository.java`, `PhanCongRepository.java` | Truy vấn |
| `PatrolDto.java` | Record request/response của API admin |
| `PatrolAdminService.java` | Nghiệp vụ CRUD + kiểm tra hợp lệ |
| `PatrolAdminController.java` | `/security/patrol/admin/**` |
| `CaTrucClock.java` | Thuần: mốc bắt đầu/kết thúc ca, "đang trong ca" (sprint 2 dùng) |

Migration: `backend/access-service/src/main/resources/db/migration/V12__tuan_tra_ca_truc.sql`.

Test (`backend/access-service/src/test/java/vn/edu/srp/access/patrol/`): `PatrolPersistenceTest.java`, `CaTrucClockTest.java`, `PatrolAdminServiceTest.java`, `PatrolAdminControllerTest.java`.

Gateway: `backend/api-gateway/src/main/java/vn/edu/srp/gateway/config/SecurityConfig.java`, test `backend/api-gateway/src/test/java/vn/edu/srp/gateway/GatewayErrorTest.java`.

Frontend (`fe-tuan-tra/src/`):

| File | Trách nhiệm |
|---|---|
| `api/patrol.ts` | Kiểu + lời gọi API admin |
| `pages/patrol/tuan.ts` | Hàm ngày: đầu tuần, cộng ngày, ISO local |
| `pages/patrol/PatrolAdminPage.tsx` | Khung trang + 3 tab |
| `pages/patrol/KhuVucTab.tsx` | Khu vực & điểm kiểm tra |
| `pages/patrol/CaTrucTab.tsx` | Ca trực |
| `pages/patrol/PhanCongTab.tsx` | Lưới phân công theo tuần |
| `auth/permissions.ts`, `App.tsx`, `components/Layout.tsx` | Quyền route, route, mục menu |

---

### Task 1: Migration V12, entity, repository

**Files:**
- Create: `backend/access-service/src/main/resources/db/migration/V12__tuan_tra_ca_truc.sql`
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/{KhuVuc,DiemKiemTra,CaTruc,PhanCong}.java`
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/{KhuVuc,DiemKiemTra,CaTruc,PhanCong}Repository.java`
- Test: `backend/access-service/src/test/java/vn/edu/srp/access/patrol/PatrolPersistenceTest.java`

**Interfaces:**
- Produces: entity `KhuVuc(String ten, String moTa)`, `DiemKiemTra(UUID khuVucId, String ten, String huongDan, int thuTu)`, `CaTruc(String ten, LocalTime gioBatDau, LocalTime gioKetThuc)`, `PhanCong(LocalDate ngay, UUID caTrucId, UUID khuVucId, UUID baoVeId, String baoVeTen)`; mỗi entity có `getId()` và getter theo tên field; `KhuVuc.sua(String ten, String moTa, boolean dangDung)`, `DiemKiemTra.sua(String ten, String huongDan, int thuTu, boolean dangDung)`, `CaTruc.sua(String ten, LocalTime bd, LocalTime kt, boolean dangDung)`, `CaTruc.quaDem()`; repository như code dưới.

- [ ] **Step 1: Tạo DB test nháp (một lần)**

```bash
docker exec srp-postgres psql -U srp_admin -d postgres -c "CREATE DATABASE srp_tuantra_test OWNER access_user"
```
Expected: `CREATE DATABASE` (hoặc `already exists` nếu đã tạo — bỏ qua).

- [ ] **Step 2: Viết test persistence (fail vì chưa có bảng/entity)**

`PatrolPersistenceTest.java`:

```java
package vn.edu.srp.access.patrol;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Chot bang tuan tra V12 tren Postgres that. Chay voi TEST_DB_URL tro vao DB nhap
 * srp_tuantra_test — KHONG dung DB chung srp (lech migration voi feat/cong-ra-vao).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class PatrolPersistenceTest {

    @DynamicPropertySource
    static void datasourceProps(DynamicPropertyRegistry registry) {
        String url = System.getenv().getOrDefault("TEST_DB_URL", "jdbc:postgresql://localhost:55432/srp");
        String user = System.getenv().getOrDefault("TEST_DB_USER", "access_user");
        String pass = System.getenv().getOrDefault("TEST_DB_PASSWORD", "access_dev");
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> user);
        registry.add("spring.datasource.password", () -> pass);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.schemas", () -> "access");
        registry.add("spring.flyway.default-schema", () -> "access");
        registry.add("spring.flyway.create-schemas", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> "access");
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "5");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
    }

    @Autowired KhuVucRepository khuVuc;
    @Autowired DiemKiemTraRepository diem;
    @Autowired CaTrucRepository ca;
    @Autowired PhanCongRepository phanCong;

    @BeforeEach
    void sach() {
        phanCong.deleteAllInBatch();
        diem.deleteAllInBatch();
        ca.deleteAllInBatch();
        khuVuc.deleteAllInBatch();
    }

    @Test
    void luuVaDocLaiDuBonBang() {
        KhuVuc kv = khuVuc.saveAndFlush(new KhuVuc("Tang ham B1", "bai xe"));
        diem.saveAndFlush(new DiemKiemTra(kv.getId(), "Binh chua chay cot 3", "kiem tra dong ho ap suat", 1));
        CaTruc dem = ca.saveAndFlush(new CaTruc("Dem", LocalTime.of(22, 0), LocalTime.of(6, 0)));
        UUID baoVe = UUID.randomUUID();
        phanCong.saveAndFlush(new PhanCong(LocalDate.of(2026, 10, 20), dem.getId(), kv.getId(), baoVe, "Test Bao Ve"));

        assertThat(khuVuc.findById(kv.getId()).orElseThrow().isDangDung()).isTrue();
        assertThat(diem.findByKhuVucIdOrderByThuTuAscTenAsc(kv.getId())).extracting(DiemKiemTra::getTen)
                .containsExactly("Binh chua chay cot 3");
        assertThat(ca.findById(dem.getId()).orElseThrow().quaDem()).isTrue();
        assertThat(phanCong.findByNgayBetweenOrderByNgayAsc(LocalDate.of(2026, 10, 19), LocalDate.of(2026, 10, 25)))
                .extracting(PhanCong::getBaoVeTen).containsExactly("Test Bao Ve");
    }

    @Test
    void trungTenKhuVucBiChan() {
        khuVuc.saveAndFlush(new KhuVuc("Sanh A", null));
        assertThatThrownBy(() -> khuVuc.saveAndFlush(new KhuVuc("Sanh A", null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void caCoGioBatDauBangGioKetThucBiChan() {
        assertThatThrownBy(() -> ca.saveAndFlush(new CaTruc("Loi", LocalTime.of(8, 0), LocalTime.of(8, 0))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void trungPhanCongBiChan() {
        KhuVuc kv = khuVuc.saveAndFlush(new KhuVuc("Sanh B", null));
        CaTruc sang = ca.saveAndFlush(new CaTruc("Sang", LocalTime.of(6, 0), LocalTime.of(14, 0)));
        UUID baoVe = UUID.randomUUID();
        LocalDate ngay = LocalDate.of(2026, 10, 21);
        phanCong.saveAndFlush(new PhanCong(ngay, sang.getId(), kv.getId(), baoVe, "A"));
        assertThatThrownBy(() -> phanCong.saveAndFlush(new PhanCong(ngay, sang.getId(), kv.getId(), baoVe, "A")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
```

- [ ] **Step 3: Chạy test, xác nhận fail biên dịch**

Run (từ `backend/`): `TEST_DB_URL=jdbc:postgresql://localhost:55432/srp_tuantra_test JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service -Dtest=PatrolPersistenceTest`
Expected: FAIL — `cannot find symbol: class KhuVuc`.

- [ ] **Step 4: Viết migration**

`V12__tuan_tra_ca_truc.sql`:

```sql
-- Tuan tra & ca truc, sprint 1 (spec 2026-10-20): khu vuc, diem kiem tra, ca truc, phan cong.
-- Khong xoa cung khu vuc/diem/ca: chi dang_dung = false de bao cao cu van dung.
CREATE TABLE khu_vuc (
    id         UUID PRIMARY KEY,
    ten        VARCHAR(100) NOT NULL,
    mo_ta      VARCHAR(500),
    dang_dung  BOOLEAN      NOT NULL DEFAULT TRUE,
    tao_luc    TIMESTAMPTZ  NOT NULL,
    CONSTRAINT khu_vuc_ten_unique UNIQUE (ten)
);

CREATE TABLE diem_kiem_tra (
    id          UUID PRIMARY KEY,
    khu_vuc_id  UUID         NOT NULL REFERENCES khu_vuc (id),
    ten         VARCHAR(150) NOT NULL,
    huong_dan   VARCHAR(500),
    thu_tu      INT          NOT NULL DEFAULT 0,
    dang_dung   BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT diem_kiem_tra_ten_unique UNIQUE (khu_vuc_id, ten),
    CONSTRAINT diem_kiem_tra_thu_tu CHECK (thu_tu >= 0)
);

-- gio_ket_thuc < gio_bat_dau = ca qua dem (22:00-06:00).
CREATE TABLE ca_truc (
    id            UUID PRIMARY KEY,
    ten           VARCHAR(50) NOT NULL,
    gio_bat_dau   TIME        NOT NULL,
    gio_ket_thuc  TIME        NOT NULL,
    dang_dung     BOOLEAN     NOT NULL DEFAULT TRUE,
    CONSTRAINT ca_truc_ten_unique UNIQUE (ten),
    CONSTRAINT ca_truc_khac_gio CHECK (gio_bat_dau <> gio_ket_thuc)
);

-- ngay = ngay BAT DAU ca. bao_ve_ten chup lai luc phan cong: access-service khong doc identity.
CREATE TABLE phan_cong (
    id          UUID PRIMARY KEY,
    ngay        DATE         NOT NULL,
    ca_truc_id  UUID         NOT NULL REFERENCES ca_truc (id),
    khu_vuc_id  UUID         NOT NULL REFERENCES khu_vuc (id),
    bao_ve_id   UUID         NOT NULL,
    bao_ve_ten  VARCHAR(150) NOT NULL,
    tao_luc     TIMESTAMPTZ  NOT NULL,
    CONSTRAINT phan_cong_unique UNIQUE (ngay, ca_truc_id, khu_vuc_id, bao_ve_id)
);

CREATE INDEX idx_phan_cong_ngay ON phan_cong (ngay);
CREATE INDEX idx_phan_cong_bao_ve ON phan_cong (bao_ve_id, ngay);
```

- [ ] **Step 5: Viết 4 entity**

`KhuVuc.java`:

```java
package vn.edu.srp.access.patrol;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Mot khu vuc tuan tra (bang access.khu_vuc — V12). */
@Entity
@Table(name = "khu_vuc")
public class KhuVuc {
    @Id private UUID id;
    @Column(nullable = false) private String ten;
    @Column(name = "mo_ta") private String moTa;
    @Column(name = "dang_dung", nullable = false) private boolean dangDung;
    @Column(name = "tao_luc", nullable = false) private Instant taoLuc;

    protected KhuVuc() { }

    public KhuVuc(String ten, String moTa) {
        this.id = UUID.randomUUID();
        this.ten = ten;
        this.moTa = moTa;
        this.dangDung = true;
        this.taoLuc = Instant.now();
    }

    public void sua(String ten, String moTa, boolean dangDung) {
        this.ten = ten;
        this.moTa = moTa;
        this.dangDung = dangDung;
    }

    public UUID getId() { return id; }
    public String getTen() { return ten; }
    public String getMoTa() { return moTa; }
    public boolean isDangDung() { return dangDung; }
    public Instant getTaoLuc() { return taoLuc; }
}
```

`DiemKiemTra.java`:

```java
package vn.edu.srp.access.patrol;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

/** Mot diem bao ve phai kiem tra trong khu vuc (bang access.diem_kiem_tra — V12). */
@Entity
@Table(name = "diem_kiem_tra")
public class DiemKiemTra {
    @Id private UUID id;
    @Column(name = "khu_vuc_id", nullable = false) private UUID khuVucId;
    @Column(nullable = false) private String ten;
    @Column(name = "huong_dan") private String huongDan;
    @Column(name = "thu_tu", nullable = false) private int thuTu;
    @Column(name = "dang_dung", nullable = false) private boolean dangDung;

    protected DiemKiemTra() { }

    public DiemKiemTra(UUID khuVucId, String ten, String huongDan, int thuTu) {
        this.id = UUID.randomUUID();
        this.khuVucId = khuVucId;
        this.ten = ten;
        this.huongDan = huongDan;
        this.thuTu = thuTu;
        this.dangDung = true;
    }

    public void sua(String ten, String huongDan, int thuTu, boolean dangDung) {
        this.ten = ten;
        this.huongDan = huongDan;
        this.thuTu = thuTu;
        this.dangDung = dangDung;
    }

    public UUID getId() { return id; }
    public UUID getKhuVucId() { return khuVucId; }
    public String getTen() { return ten; }
    public String getHuongDan() { return huongDan; }
    public int getThuTu() { return thuTu; }
    public boolean isDangDung() { return dangDung; }
}
```

`CaTruc.java`:

```java
package vn.edu.srp.access.patrol;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalTime;
import java.util.UUID;

/** Dinh nghia mot ca truc co dinh (bang access.ca_truc — V12). */
@Entity
@Table(name = "ca_truc")
public class CaTruc {
    @Id private UUID id;
    @Column(nullable = false) private String ten;
    @Column(name = "gio_bat_dau", nullable = false) private LocalTime gioBatDau;
    @Column(name = "gio_ket_thuc", nullable = false) private LocalTime gioKetThuc;
    @Column(name = "dang_dung", nullable = false) private boolean dangDung;

    protected CaTruc() { }

    public CaTruc(String ten, LocalTime gioBatDau, LocalTime gioKetThuc) {
        this.id = UUID.randomUUID();
        this.ten = ten;
        this.gioBatDau = gioBatDau;
        this.gioKetThuc = gioKetThuc;
        this.dangDung = true;
    }

    public void sua(String ten, LocalTime gioBatDau, LocalTime gioKetThuc, boolean dangDung) {
        this.ten = ten;
        this.gioBatDau = gioBatDau;
        this.gioKetThuc = gioKetThuc;
        this.dangDung = dangDung;
    }

    /** Ket thuc truoc gio bat dau = ca keo sang ngay hom sau. */
    public boolean quaDem() { return gioKetThuc.isBefore(gioBatDau); }

    public UUID getId() { return id; }
    public String getTen() { return ten; }
    public LocalTime getGioBatDau() { return gioBatDau; }
    public LocalTime getGioKetThuc() { return gioKetThuc; }
    public boolean isDangDung() { return dangDung; }
}
```

`PhanCong.java`:

```java
package vn.edu.srp.access.patrol;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Mot bao ve truc mot ca o mot khu vuc trong mot ngay (bang access.phan_cong — V12). */
@Entity
@Table(name = "phan_cong")
public class PhanCong {
    @Id private UUID id;
    /** Ngay BAT DAU ca — ca dem 22:00 ngay 20 -> 06:00 ngay 21 thuoc ngay 20. */
    @Column(nullable = false) private LocalDate ngay;
    @Column(name = "ca_truc_id", nullable = false) private UUID caTrucId;
    @Column(name = "khu_vuc_id", nullable = false) private UUID khuVucId;
    @Column(name = "bao_ve_id", nullable = false) private UUID baoVeId;
    @Column(name = "bao_ve_ten", nullable = false) private String baoVeTen;
    @Column(name = "tao_luc", nullable = false) private Instant taoLuc;

    protected PhanCong() { }

    public PhanCong(LocalDate ngay, UUID caTrucId, UUID khuVucId, UUID baoVeId, String baoVeTen) {
        this.id = UUID.randomUUID();
        this.ngay = ngay;
        this.caTrucId = caTrucId;
        this.khuVucId = khuVucId;
        this.baoVeId = baoVeId;
        this.baoVeTen = baoVeTen;
        this.taoLuc = Instant.now();
    }

    public UUID getId() { return id; }
    public LocalDate getNgay() { return ngay; }
    public UUID getCaTrucId() { return caTrucId; }
    public UUID getKhuVucId() { return khuVucId; }
    public UUID getBaoVeId() { return baoVeId; }
    public String getBaoVeTen() { return baoVeTen; }
    public Instant getTaoLuc() { return taoLuc; }
}
```

- [ ] **Step 6: Viết 4 repository**

```java
// KhuVucRepository.java
package vn.edu.srp.access.patrol;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

interface KhuVucRepository extends JpaRepository<KhuVuc, UUID> {
    List<KhuVuc> findAllByOrderByTenAsc();
    boolean existsByTenIgnoreCase(String ten);
    boolean existsByTenIgnoreCaseAndIdNot(String ten, UUID id);
}
```

```java
// DiemKiemTraRepository.java
package vn.edu.srp.access.patrol;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

interface DiemKiemTraRepository extends JpaRepository<DiemKiemTra, UUID> {
    List<DiemKiemTra> findByKhuVucIdOrderByThuTuAscTenAsc(UUID khuVucId);
    long countByKhuVucIdAndDangDungTrue(UUID khuVucId);
    boolean existsByKhuVucIdAndTenIgnoreCase(UUID khuVucId, String ten);
    boolean existsByKhuVucIdAndTenIgnoreCaseAndIdNot(UUID khuVucId, String ten, UUID id);
}
```

```java
// CaTrucRepository.java
package vn.edu.srp.access.patrol;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

interface CaTrucRepository extends JpaRepository<CaTruc, UUID> {
    List<CaTruc> findAllByOrderByGioBatDauAsc();
    boolean existsByTenIgnoreCase(String ten);
    boolean existsByTenIgnoreCaseAndIdNot(String ten, UUID id);
}
```

```java
// PhanCongRepository.java
package vn.edu.srp.access.patrol;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

interface PhanCongRepository extends JpaRepository<PhanCong, UUID> {
    List<PhanCong> findByNgayBetweenOrderByNgayAsc(LocalDate from, LocalDate to);
    boolean existsByNgayAndCaTrucIdAndKhuVucIdAndBaoVeId(LocalDate ngay, UUID caTrucId, UUID khuVucId, UUID baoVeId);
}
```

- [ ] **Step 7: Chạy test, xác nhận pass**

Run: `TEST_DB_URL=jdbc:postgresql://localhost:55432/srp_tuantra_test JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service -Dtest=PatrolPersistenceTest`
Expected: PASS (4 test). Kiểm DB chung không bị đụng: `docker exec srp-postgres psql -U srp_admin -d srp -tAc "select max(version::int) from access.flyway_schema_history"` → vẫn `11`.

- [ ] **Step 8: Commit**

```bash
git add backend/access-service/src/main/resources/db/migration/V12__tuan_tra_ca_truc.sql \
        backend/access-service/src/main/java/vn/edu/srp/access/patrol \
        backend/access-service/src/test/java/vn/edu/srp/access/patrol/PatrolPersistenceTest.java
git commit -m "feat:[BE][Patrol] V12 khu vuc, diem kiem tra, ca truc, phan cong"
```

---

### Task 2: CaTrucClock — mốc ca và "đang trong ca"

**Files:**
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/CaTrucClock.java`
- Test: `backend/access-service/src/test/java/vn/edu/srp/access/patrol/CaTrucClockTest.java`

**Interfaces:**
- Produces: `new CaTrucClock(Clock clock, Duration du)`; `ZonedDateTime batDau(LocalDate ngay, LocalTime gioBatDau)`; `ZonedDateTime ketThuc(LocalDate ngay, LocalTime gioBatDau, LocalTime gioKetThuc)`; `boolean dangTrongCa(LocalDate ngay, LocalTime gioBatDau, LocalTime gioKetThuc)`; hằng `CaTrucClock.VN`. Sprint 2 dùng để kiểm Q1.

- [ ] **Step 1: Viết test**

```java
package vn.edu.srp.access.patrol;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class CaTrucClockTest {

    private static final LocalDate NGAY = LocalDate.of(2026, 10, 20);
    private static final LocalTime SANG_BD = LocalTime.of(6, 0);
    private static final LocalTime SANG_KT = LocalTime.of(14, 0);
    private static final LocalTime DEM_BD = LocalTime.of(22, 0);
    private static final LocalTime DEM_KT = LocalTime.of(6, 0);

    private static CaTrucClock luc(int ngay, int gio, int phut) {
        ZonedDateTime t = ZonedDateTime.of(2026, 10, ngay, gio, phut, 0, 0, CaTrucClock.VN);
        return new CaTrucClock(Clock.fixed(t.toInstant(), CaTrucClock.VN), Duration.ofMinutes(15));
    }

    @Test
    void caDemKetThucVaoNgayHomSau() {
        CaTrucClock c = luc(20, 12, 0);
        assertThat(c.ketThuc(NGAY, DEM_BD, DEM_KT))
                .isEqualTo(ZonedDateTime.of(2026, 10, 21, 6, 0, 0, 0, CaTrucClock.VN));
    }

    @Test
    void giuaCaNgayLaTrongCa() {
        assertThat(luc(20, 10, 0).dangTrongCa(NGAY, SANG_BD, SANG_KT)).isTrue();
    }

    @Test
    void trongKhoangDuTruocVaSauCa() {
        assertThat(luc(20, 5, 45).dangTrongCa(NGAY, SANG_BD, SANG_KT)).isTrue();
        assertThat(luc(20, 14, 15).dangTrongCa(NGAY, SANG_BD, SANG_KT)).isTrue();
    }

    @Test
    void ngoaiKhoangDuLaNgoaiCa() {
        assertThat(luc(20, 5, 44).dangTrongCa(NGAY, SANG_BD, SANG_KT)).isFalse();
        assertThat(luc(20, 14, 16).dangTrongCa(NGAY, SANG_BD, SANG_KT)).isFalse();
    }

    @Test
    void sangSomHomSauVanThuocCaDemHomTruoc() {
        // 03:00 ngay 21 nam trong ca dem phan cong ngay 20.
        assertThat(luc(21, 3, 0).dangTrongCa(NGAY, DEM_BD, DEM_KT)).isTrue();
        // ...nhung khong thuoc ca dem phan cong ngay 21 (bat dau 22:00 ngay 21).
        assertThat(luc(21, 3, 0).dangTrongCa(NGAY.plusDays(1), DEM_BD, DEM_KT)).isFalse();
    }
}
```

- [ ] **Step 2: Chạy test, xác nhận fail**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service -Dtest=CaTrucClockTest`
Expected: FAIL — `cannot find symbol: class CaTrucClock`.

- [ ] **Step 3: Viết CaTrucClock**

```java
package vn.edu.srp.access.patrol;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * Moc thoi gian cua mot ca theo gio Viet Nam. Thuan (nhan Clock) de test khong phu thuoc
 * gio may. "Dang trong ca" = [bat dau - du, ket thuc + du]: khoang du de ban giao ca.
 */
public final class CaTrucClock {

    public static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

    private final Clock clock;
    private final Duration du;

    public CaTrucClock(Clock clock, Duration du) {
        this.clock = clock;
        this.du = du;
    }

    public ZonedDateTime batDau(LocalDate ngay, LocalTime gioBatDau) {
        return ngay.atTime(gioBatDau).atZone(VN);
    }

    /** Ca qua dem (ket thuc truoc bat dau) ket thuc vao ngay hom sau. */
    public ZonedDateTime ketThuc(LocalDate ngay, LocalTime gioBatDau, LocalTime gioKetThuc) {
        LocalDate ngayKetThuc = gioKetThuc.isBefore(gioBatDau) ? ngay.plusDays(1) : ngay;
        return ngayKetThuc.atTime(gioKetThuc).atZone(VN);
    }

    public boolean dangTrongCa(LocalDate ngay, LocalTime gioBatDau, LocalTime gioKetThuc) {
        ZonedDateTime now = ZonedDateTime.now(clock.withZone(VN));
        ZonedDateTime tu = batDau(ngay, gioBatDau).minus(du);
        ZonedDateTime den = ketThuc(ngay, gioBatDau, gioKetThuc).plus(du);
        return !now.isBefore(tu) && !now.isAfter(den);
    }
}
```

- [ ] **Step 4: Chạy test, xác nhận pass**

Run: như Step 2. Expected: PASS (5 test).

- [ ] **Step 5: Commit**

```bash
git add backend/access-service/src/main/java/vn/edu/srp/access/patrol/CaTrucClock.java \
        backend/access-service/src/test/java/vn/edu/srp/access/patrol/CaTrucClockTest.java
git commit -m "feat:[BE][Patrol] CaTrucClock: moc ca qua dem va khoang du ban giao"
```

---

### Task 3: PatrolAdminService + DTO

**Files:**
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolDto.java`
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolAdminService.java`
- Test: `backend/access-service/src/test/java/vn/edu/srp/access/patrol/PatrolAdminServiceTest.java`

**Interfaces:**
- Consumes: entity + repository Task 1.
- Produces (dùng ở Task 4): record trong `PatrolDto` — `KhuVucRequest(String ten, String moTa, Boolean dangDung)`, `KhuVucResponse(UUID id, String ten, String moTa, boolean dangDung, long soDiem)`, `DiemRequest(String ten, String huongDan, Integer thuTu, Boolean dangDung)`, `DiemResponse(UUID id, UUID khuVucId, String ten, String huongDan, int thuTu, boolean dangDung)`, `CaTrucRequest(String ten, LocalTime gioBatDau, LocalTime gioKetThuc, Boolean dangDung)`, `CaTrucResponse(UUID id, String ten, LocalTime gioBatDau, LocalTime gioKetThuc, boolean quaDem, boolean dangDung)`, `PhanCongRequest(LocalDate ngay, UUID caTrucId, UUID khuVucId, UUID baoVeId, String baoVeTen)`, `PhanCongResponse(UUID id, LocalDate ngay, UUID caTrucId, String caTrucTen, UUID khuVucId, String khuVucTen, UUID baoVeId, String baoVeTen)`. Service: `danhSachKhuVuc()`, `taoKhuVuc(KhuVucRequest)`, `suaKhuVuc(UUID, KhuVucRequest)`, `tatKhuVuc(UUID)`, `danhSachDiem(UUID khuVucId)`, `taoDiem(UUID khuVucId, DiemRequest)`, `suaDiem(UUID, DiemRequest)`, `tatDiem(UUID)`, `danhSachCa()`, `taoCa(CaTrucRequest)`, `suaCa(UUID, CaTrucRequest)`, `tatCa(UUID)`, `lichPhanCong(LocalDate from, LocalDate to)`, `phanCong(PhanCongRequest)`, `xoaPhanCong(UUID)`.

- [ ] **Step 1: Viết test service (Mockito)**

```java
package vn.edu.srp.access.patrol;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import vn.edu.srp.access.AccessApiException;

import java.time.LocalDate;
import java.time.LocalTime;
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

class PatrolAdminServiceTest {

    KhuVucRepository khuVuc = mock(KhuVucRepository.class);
    DiemKiemTraRepository diem = mock(DiemKiemTraRepository.class);
    CaTrucRepository ca = mock(CaTrucRepository.class);
    PhanCongRepository phanCong = mock(PhanCongRepository.class);
    PatrolAdminService service;

    @BeforeEach
    void dung() {
        service = new PatrolAdminService(khuVuc, diem, ca, phanCong);
        when(khuVuc.save(any(KhuVuc.class))).thenAnswer(i -> i.getArgument(0));
        when(diem.save(any(DiemKiemTra.class))).thenAnswer(i -> i.getArgument(0));
        when(ca.save(any(CaTruc.class))).thenAnswer(i -> i.getArgument(0));
        when(phanCong.save(any(PhanCong.class))).thenAnswer(i -> i.getArgument(0));
    }

    private static HttpStatus status(Throwable t) { return ((AccessApiException) t).getStatus(); }

    @Test
    void taoKhuVucCatKhoangTrangVaDemDiem() {
        var kq = service.taoKhuVuc(new PatrolDto.KhuVucRequest("  Tang ham B1 ", " bai xe ", null));
        assertThat(kq.ten()).isEqualTo("Tang ham B1");
        assertThat(kq.moTa()).isEqualTo("bai xe");
        assertThat(kq.dangDung()).isTrue();
        assertThat(kq.soDiem()).isZero();
    }

    @Test
    void trungTenKhuVucTra409() {
        when(khuVuc.existsByTenIgnoreCase("Sanh A")).thenReturn(true);
        assertThatThrownBy(() -> service.taoKhuVuc(new PatrolDto.KhuVucRequest("Sanh A", null, null)))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.CONFLICT));
        verify(khuVuc, never()).save(any());
    }

    @Test
    void tatKhuVucChiDoiCoDangDung() {
        KhuVuc kv = new KhuVuc("Sanh A", null);
        when(khuVuc.findById(kv.getId())).thenReturn(Optional.of(kv));
        service.tatKhuVuc(kv.getId());
        assertThat(kv.isDangDung()).isFalse();
        verify(khuVuc, never()).delete(any());
    }

    @Test
    void khongThemDiemVaoKhuVucDaTat() {
        KhuVuc kv = new KhuVuc("Sanh A", null);
        kv.sua("Sanh A", null, false);
        when(khuVuc.findById(kv.getId())).thenReturn(Optional.of(kv));
        assertThatThrownBy(() -> service.taoDiem(kv.getId(), new PatrolDto.DiemRequest("Cua so 1", null, 0, null)))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void caCoGioBatDauBangKetThucTra400() {
        assertThatThrownBy(() -> service.taoCa(new PatrolDto.CaTrucRequest("Loi", LocalTime.of(8, 0), LocalTime.of(8, 0), null)))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void caDemDuocDanhDauQuaDem() {
        var kq = service.taoCa(new PatrolDto.CaTrucRequest("Dem", LocalTime.of(22, 0), LocalTime.of(6, 0), null));
        assertThat(kq.quaDem()).isTrue();
    }

    @Test
    void phanCongVaoCaDaTatTra400() {
        KhuVuc kv = new KhuVuc("Sanh A", null);
        CaTruc sang = new CaTruc("Sang", LocalTime.of(6, 0), LocalTime.of(14, 0));
        sang.sua("Sang", LocalTime.of(6, 0), LocalTime.of(14, 0), false);
        when(khuVuc.findById(kv.getId())).thenReturn(Optional.of(kv));
        when(ca.findById(sang.getId())).thenReturn(Optional.of(sang));
        var req = new PatrolDto.PhanCongRequest(LocalDate.of(2026, 10, 20), sang.getId(), kv.getId(), UUID.randomUUID(), "A");
        assertThatThrownBy(() -> service.phanCong(req))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void phanCongTrungTra409() {
        KhuVuc kv = new KhuVuc("Sanh A", null);
        CaTruc sang = new CaTruc("Sang", LocalTime.of(6, 0), LocalTime.of(14, 0));
        UUID baoVe = UUID.randomUUID();
        LocalDate ngay = LocalDate.of(2026, 10, 20);
        when(khuVuc.findById(kv.getId())).thenReturn(Optional.of(kv));
        when(ca.findById(sang.getId())).thenReturn(Optional.of(sang));
        when(phanCong.existsByNgayAndCaTrucIdAndKhuVucIdAndBaoVeId(ngay, sang.getId(), kv.getId(), baoVe)).thenReturn(true);
        assertThatThrownBy(() -> service.phanCong(new PatrolDto.PhanCongRequest(ngay, sang.getId(), kv.getId(), baoVe, "A")))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void lichPhanCongGanTenCaVaKhuVuc() {
        KhuVuc kv = new KhuVuc("Sanh A", null);
        CaTruc sang = new CaTruc("Sang", LocalTime.of(6, 0), LocalTime.of(14, 0));
        LocalDate ngay = LocalDate.of(2026, 10, 20);
        when(phanCong.findByNgayBetweenOrderByNgayAsc(ngay, ngay.plusDays(6)))
                .thenReturn(List.of(new PhanCong(ngay, sang.getId(), kv.getId(), UUID.randomUUID(), "Test Bao Ve")));
        when(khuVuc.findAll()).thenReturn(List.of(kv));
        when(ca.findAll()).thenReturn(List.of(sang));

        var lich = service.lichPhanCong(ngay, ngay.plusDays(6));

        assertThat(lich).singleElement().satisfies(p -> {
            assertThat(p.caTrucTen()).isEqualTo("Sang");
            assertThat(p.khuVucTen()).isEqualTo("Sanh A");
            assertThat(p.baoVeTen()).isEqualTo("Test Bao Ve");
        });
    }

    @Test
    void lichQuaDaiHoacNguocTra400() {
        LocalDate from = LocalDate.of(2026, 10, 1);
        assertThatThrownBy(() -> service.lichPhanCong(from, from.plusDays(62)))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> service.lichPhanCong(from, from.minusDays(1)))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void xoaPhanCongKhongTonTaiTra404() {
        UUID id = UUID.randomUUID();
        when(phanCong.existsById(id)).thenReturn(false);
        assertThatThrownBy(() -> service.xoaPhanCong(id))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.NOT_FOUND));
    }
}
```

- [ ] **Step 2: Chạy test, xác nhận fail**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service -Dtest=PatrolAdminServiceTest`
Expected: FAIL — `cannot find symbol: class PatrolAdminService`.

- [ ] **Step 3: Viết PatrolDto**

```java
package vn.edu.srp.access.patrol;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

/** Request/response cua API quan tri tuan tra. dangDung trong request chi dung khi PUT (null = giu nguyen). */
public final class PatrolDto {
    private PatrolDto() { }

    public record KhuVucRequest(@NotBlank @Size(max = 100) String ten,
                                @Size(max = 500) String moTa,
                                Boolean dangDung) { }

    public record KhuVucResponse(UUID id, String ten, String moTa, boolean dangDung, long soDiem) { }

    public record DiemRequest(@NotBlank @Size(max = 150) String ten,
                              @Size(max = 500) String huongDan,
                              @NotNull @Min(0) Integer thuTu,
                              Boolean dangDung) { }

    public record DiemResponse(UUID id, UUID khuVucId, String ten, String huongDan, int thuTu, boolean dangDung) { }

    public record CaTrucRequest(@NotBlank @Size(max = 50) String ten,
                                @NotNull LocalTime gioBatDau,
                                @NotNull LocalTime gioKetThuc,
                                Boolean dangDung) { }

    public record CaTrucResponse(UUID id, String ten, LocalTime gioBatDau, LocalTime gioKetThuc,
                                 boolean quaDem, boolean dangDung) { }

    public record PhanCongRequest(@NotNull LocalDate ngay,
                                  @NotNull UUID caTrucId,
                                  @NotNull UUID khuVucId,
                                  @NotNull UUID baoVeId,
                                  @NotBlank @Size(max = 150) String baoVeTen) { }

    public record PhanCongResponse(UUID id, LocalDate ngay, UUID caTrucId, String caTrucTen,
                                   UUID khuVucId, String khuVucTen, UUID baoVeId, String baoVeTen) { }
}
```

- [ ] **Step 4: Viết PatrolAdminService**

```java
package vn.edu.srp.access.patrol;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.access.AccessApiException;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Quan tri tuan tra (spec 2026-10-20 sprint 1). "Xoa" khu vuc/diem/ca = tat (dang_dung =
 * false) de bao cao cu van dung; xoa phan cong la xoa that.
 */
@Service
public class PatrolAdminService {

    /** Mot lan xem lich toi da ~2 thang — du cho luoi tuan va bao cao thang. */
    static final long LICH_TOI_DA_NGAY = 62;

    private final KhuVucRepository khuVuc;
    private final DiemKiemTraRepository diem;
    private final CaTrucRepository ca;
    private final PhanCongRepository phanCong;

    PatrolAdminService(KhuVucRepository khuVuc, DiemKiemTraRepository diem,
                       CaTrucRepository ca, PhanCongRepository phanCong) {
        this.khuVuc = khuVuc;
        this.diem = diem;
        this.ca = ca;
        this.phanCong = phanCong;
    }

    // --- khu vuc ----------------------------------------------------------

    @Transactional(readOnly = true)
    public List<PatrolDto.KhuVucResponse> danhSachKhuVuc() {
        return khuVuc.findAllByOrderByTenAsc().stream().map(this::traKhuVuc).toList();
    }

    @Transactional
    public PatrolDto.KhuVucResponse taoKhuVuc(PatrolDto.KhuVucRequest req) {
        String ten = req.ten().trim();
        if (khuVuc.existsByTenIgnoreCase(ten)) {
            throw new AccessApiException(HttpStatus.CONFLICT, "ten khu vuc da ton tai");
        }
        return traKhuVuc(khuVuc.save(new KhuVuc(ten, rongThanhNull(req.moTa()))));
    }

    @Transactional
    public PatrolDto.KhuVucResponse suaKhuVuc(UUID id, PatrolDto.KhuVucRequest req) {
        KhuVuc kv = timKhuVuc(id);
        String ten = req.ten().trim();
        if (khuVuc.existsByTenIgnoreCaseAndIdNot(ten, id)) {
            throw new AccessApiException(HttpStatus.CONFLICT, "ten khu vuc da ton tai");
        }
        kv.sua(ten, rongThanhNull(req.moTa()), req.dangDung() == null ? kv.isDangDung() : req.dangDung());
        return traKhuVuc(khuVuc.save(kv));
    }

    @Transactional
    public void tatKhuVuc(UUID id) {
        KhuVuc kv = timKhuVuc(id);
        kv.sua(kv.getTen(), kv.getMoTa(), false);
        khuVuc.save(kv);
    }

    // --- diem kiem tra ----------------------------------------------------

    @Transactional(readOnly = true)
    public List<PatrolDto.DiemResponse> danhSachDiem(UUID khuVucId) {
        timKhuVuc(khuVucId);
        return diem.findByKhuVucIdOrderByThuTuAscTenAsc(khuVucId).stream().map(PatrolAdminService::traDiem).toList();
    }

    @Transactional
    public PatrolDto.DiemResponse taoDiem(UUID khuVucId, PatrolDto.DiemRequest req) {
        KhuVuc kv = timKhuVuc(khuVucId);
        if (!kv.isDangDung()) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "khu vuc da tat, bat lai truoc khi them diem");
        }
        String ten = req.ten().trim();
        if (diem.existsByKhuVucIdAndTenIgnoreCase(khuVucId, ten)) {
            throw new AccessApiException(HttpStatus.CONFLICT, "ten diem kiem tra da ton tai trong khu vuc");
        }
        return traDiem(diem.save(new DiemKiemTra(khuVucId, ten, rongThanhNull(req.huongDan()), req.thuTu())));
    }

    @Transactional
    public PatrolDto.DiemResponse suaDiem(UUID id, PatrolDto.DiemRequest req) {
        DiemKiemTra d = timDiem(id);
        String ten = req.ten().trim();
        if (diem.existsByKhuVucIdAndTenIgnoreCaseAndIdNot(d.getKhuVucId(), ten, id)) {
            throw new AccessApiException(HttpStatus.CONFLICT, "ten diem kiem tra da ton tai trong khu vuc");
        }
        d.sua(ten, rongThanhNull(req.huongDan()), req.thuTu(),
                req.dangDung() == null ? d.isDangDung() : req.dangDung());
        return traDiem(diem.save(d));
    }

    @Transactional
    public void tatDiem(UUID id) {
        DiemKiemTra d = timDiem(id);
        d.sua(d.getTen(), d.getHuongDan(), d.getThuTu(), false);
        diem.save(d);
    }

    // --- ca truc ----------------------------------------------------------

    @Transactional(readOnly = true)
    public List<PatrolDto.CaTrucResponse> danhSachCa() {
        return ca.findAllByOrderByGioBatDauAsc().stream().map(PatrolAdminService::traCa).toList();
    }

    @Transactional
    public PatrolDto.CaTrucResponse taoCa(PatrolDto.CaTrucRequest req) {
        kiemGioCa(req);
        String ten = req.ten().trim();
        if (ca.existsByTenIgnoreCase(ten)) {
            throw new AccessApiException(HttpStatus.CONFLICT, "ten ca truc da ton tai");
        }
        return traCa(ca.save(new CaTruc(ten, req.gioBatDau(), req.gioKetThuc())));
    }

    @Transactional
    public PatrolDto.CaTrucResponse suaCa(UUID id, PatrolDto.CaTrucRequest req) {
        kiemGioCa(req);
        CaTruc c = timCa(id);
        String ten = req.ten().trim();
        if (ca.existsByTenIgnoreCaseAndIdNot(ten, id)) {
            throw new AccessApiException(HttpStatus.CONFLICT, "ten ca truc da ton tai");
        }
        c.sua(ten, req.gioBatDau(), req.gioKetThuc(), req.dangDung() == null ? c.isDangDung() : req.dangDung());
        return traCa(ca.save(c));
    }

    @Transactional
    public void tatCa(UUID id) {
        CaTruc c = timCa(id);
        c.sua(c.getTen(), c.getGioBatDau(), c.getGioKetThuc(), false);
        ca.save(c);
    }

    // --- phan cong --------------------------------------------------------

    @Transactional(readOnly = true)
    public List<PatrolDto.PhanCongResponse> lichPhanCong(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "ngay ket thuc truoc ngay bat dau");
        }
        if (ChronoUnit.DAYS.between(from, to) >= LICH_TOI_DA_NGAY) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "chi xem toi da " + LICH_TOI_DA_NGAY + " ngay mot lan");
        }
        Map<UUID, String> tenKhuVuc = khuVuc.findAll().stream().collect(Collectors.toMap(KhuVuc::getId, KhuVuc::getTen));
        Map<UUID, String> tenCa = ca.findAll().stream().collect(Collectors.toMap(CaTruc::getId, CaTruc::getTen));
        return phanCong.findByNgayBetweenOrderByNgayAsc(from, to).stream()
                .map(p -> new PatrolDto.PhanCongResponse(p.getId(), p.getNgay(),
                        p.getCaTrucId(), tenCa.get(p.getCaTrucId()),
                        p.getKhuVucId(), tenKhuVuc.get(p.getKhuVucId()),
                        p.getBaoVeId(), p.getBaoVeTen()))
                .toList();
    }

    @Transactional
    public PatrolDto.PhanCongResponse phanCong(PatrolDto.PhanCongRequest req) {
        KhuVuc kv = timKhuVuc(req.khuVucId());
        CaTruc c = timCa(req.caTrucId());
        if (!kv.isDangDung() || !c.isDangDung()) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "khu vuc hoac ca truc da tat");
        }
        if (phanCong.existsByNgayAndCaTrucIdAndKhuVucIdAndBaoVeId(req.ngay(), c.getId(), kv.getId(), req.baoVeId())) {
            throw new AccessApiException(HttpStatus.CONFLICT, "bao ve da duoc phan cong ca nay o khu vuc nay");
        }
        PhanCong p = phanCong.save(new PhanCong(req.ngay(), c.getId(), kv.getId(), req.baoVeId(), req.baoVeTen().trim()));
        return new PatrolDto.PhanCongResponse(p.getId(), p.getNgay(), c.getId(), c.getTen(),
                kv.getId(), kv.getTen(), p.getBaoVeId(), p.getBaoVeTen());
    }

    @Transactional
    public void xoaPhanCong(UUID id) {
        if (!phanCong.existsById(id)) {
            throw new AccessApiException(HttpStatus.NOT_FOUND, "khong tim thay phan cong");
        }
        phanCong.deleteById(id);
    }

    // --- phu tro ----------------------------------------------------------

    private static void kiemGioCa(PatrolDto.CaTrucRequest req) {
        if (req.gioBatDau().equals(req.gioKetThuc())) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "gio bat dau va ket thuc ca phai khac nhau");
        }
    }

    private KhuVuc timKhuVuc(UUID id) {
        return khuVuc.findById(id).orElseThrow(() -> new AccessApiException(HttpStatus.NOT_FOUND, "khong tim thay khu vuc"));
    }

    private DiemKiemTra timDiem(UUID id) {
        return diem.findById(id).orElseThrow(() -> new AccessApiException(HttpStatus.NOT_FOUND, "khong tim thay diem kiem tra"));
    }

    private CaTruc timCa(UUID id) {
        return ca.findById(id).orElseThrow(() -> new AccessApiException(HttpStatus.NOT_FOUND, "khong tim thay ca truc"));
    }

    private PatrolDto.KhuVucResponse traKhuVuc(KhuVuc kv) {
        return new PatrolDto.KhuVucResponse(kv.getId(), kv.getTen(), kv.getMoTa(), kv.isDangDung(),
                diem.countByKhuVucIdAndDangDungTrue(kv.getId()));
    }

    private static PatrolDto.DiemResponse traDiem(DiemKiemTra d) {
        return new PatrolDto.DiemResponse(d.getId(), d.getKhuVucId(), d.getTen(), d.getHuongDan(), d.getThuTu(), d.isDangDung());
    }

    private static PatrolDto.CaTrucResponse traCa(CaTruc c) {
        return new PatrolDto.CaTrucResponse(c.getId(), c.getTen(), c.getGioBatDau(), c.getGioKetThuc(), c.quaDem(), c.isDangDung());
    }

    private static String rongThanhNull(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
```

- [ ] **Step 5: Chạy test, xác nhận pass**

Run: như Step 2. Expected: PASS (11 test).

- [ ] **Step 6: Commit**

```bash
git add backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolDto.java \
        backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolAdminService.java \
        backend/access-service/src/test/java/vn/edu/srp/access/patrol/PatrolAdminServiceTest.java
git commit -m "feat:[BE][Patrol] Service quan tri khu vuc, diem, ca, phan cong"
```

---

### Task 4: PatrolAdminController

**Files:**
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolAdminController.java`
- Test: `backend/access-service/src/test/java/vn/edu/srp/access/patrol/PatrolAdminControllerTest.java`

**Interfaces:**
- Consumes: `PatrolAdminService`, `PatrolDto` (Task 3).
- Produces: endpoint dưới `/security/patrol/admin` (qua gateway: `/api/v1/access/security/patrol/admin/...`): `GET|POST /zones`, `PUT|DELETE /zones/{id}`, `GET|POST /zones/{id}/checkpoints`, `PUT|DELETE /checkpoints/{id}`, `GET|POST /shifts`, `PUT|DELETE /shifts/{id}`, `GET /assignments?from=YYYY-MM-DD&to=YYYY-MM-DD`, `POST /assignments`, `DELETE /assignments/{id}`. POST trả `201`, DELETE trả `204`.

- [ ] **Step 1: Viết test controller**

```java
package vn.edu.srp.access.patrol;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import vn.edu.srp.access.AccessApiException;
import vn.edu.srp.access.AccessExceptionHandler;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** standaloneSetup nhu AlertControllerTest. Khong assert truong LocalTime: Jackson mac dinh cua standalone ghi dang mang. */
class PatrolAdminControllerTest {

    PatrolAdminService service = mock(PatrolAdminService.class);
    MockMvc mvc;

    @BeforeEach
    void dung() {
        mvc = MockMvcBuilders.standaloneSetup(new PatrolAdminController(service))
                .setControllerAdvice(new AccessExceptionHandler()).build();
    }

    @Test
    void taoKhuVucTra201() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.taoKhuVuc(any())).thenReturn(new PatrolDto.KhuVucResponse(id, "Sanh A", null, true, 0));
        mvc.perform(post("/security/patrol/admin/zones").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ten\":\"Sanh A\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ten").value("Sanh A"));
    }

    @Test
    void tenRongTra400() throws Exception {
        mvc.perform(post("/security/patrol/admin/zones").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ten\":\"  \"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void taoCaNhanGioDangChuoi() throws Exception {
        when(service.taoCa(any())).thenReturn(new PatrolDto.CaTrucResponse(UUID.randomUUID(), "Dem",
                java.time.LocalTime.of(22, 0), java.time.LocalTime.of(6, 0), true, true));
        mvc.perform(post("/security/patrol/admin/shifts").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ten\":\"Dem\",\"gioBatDau\":\"22:00\",\"gioKetThuc\":\"06:00\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.quaDem").value(true));
    }

    @Test
    void lichPhanCongDocThamSoNgay() throws Exception {
        LocalDate from = LocalDate.of(2026, 10, 19);
        LocalDate to = LocalDate.of(2026, 10, 25);
        when(service.lichPhanCong(eq(from), eq(to))).thenReturn(List.of());
        mvc.perform(get("/security/patrol/admin/assignments").param("from", "2026-10-19").param("to", "2026-10-25"))
                .andExpect(status().isOk());
        verify(service).lichPhanCong(from, to);
    }

    @Test
    void xoaPhanCongTra204() throws Exception {
        UUID id = UUID.randomUUID();
        mvc.perform(delete("/security/patrol/admin/assignments/{id}", id))
                .andExpect(status().isNoContent());
        verify(service).xoaPhanCong(id);
    }

    @Test
    void loiNghiepVuTraDungMa() throws Exception {
        when(service.phanCong(any())).thenThrow(new AccessApiException(HttpStatus.CONFLICT, "bao ve da duoc phan cong ca nay o khu vuc nay"));
        mvc.perform(post("/security/patrol/admin/assignments").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"ngay":"2026-10-20","caTrucId":"%s","khuVucId":"%s","baoVeId":"%s","baoVeTen":"A"}
                                """.formatted(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("bao ve da duoc phan cong ca nay o khu vuc nay"));
    }
}
```

- [ ] **Step 2: Chạy test, xác nhận fail**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service -Dtest=PatrolAdminControllerTest`
Expected: FAIL — `cannot find symbol: class PatrolAdminController`.

- [ ] **Step 3: Viết controller**

```java
package vn.edu.srp.access.patrol;

import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Quan tri tuan tra. Qua gateway la /api/v1/access/security/patrol/admin/** — ADMIN ghi,
 * MANAGER chi GET (luat dat TRUOC /api/v1/access/** trong SecurityConfig).
 */
@RestController
@RequestMapping("/security/patrol/admin")
public class PatrolAdminController {

    private final PatrolAdminService service;

    PatrolAdminController(PatrolAdminService service) {
        this.service = service;
    }

    @GetMapping("/zones")
    List<PatrolDto.KhuVucResponse> zones() { return service.danhSachKhuVuc(); }

    @PostMapping("/zones")
    @ResponseStatus(HttpStatus.CREATED)
    PatrolDto.KhuVucResponse createZone(@Valid @RequestBody PatrolDto.KhuVucRequest req) { return service.taoKhuVuc(req); }

    @PutMapping("/zones/{id}")
    PatrolDto.KhuVucResponse updateZone(@PathVariable UUID id, @Valid @RequestBody PatrolDto.KhuVucRequest req) {
        return service.suaKhuVuc(id, req);
    }

    @DeleteMapping("/zones/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void disableZone(@PathVariable UUID id) { service.tatKhuVuc(id); }

    @GetMapping("/zones/{id}/checkpoints")
    List<PatrolDto.DiemResponse> checkpoints(@PathVariable UUID id) { return service.danhSachDiem(id); }

    @PostMapping("/zones/{id}/checkpoints")
    @ResponseStatus(HttpStatus.CREATED)
    PatrolDto.DiemResponse createCheckpoint(@PathVariable UUID id, @Valid @RequestBody PatrolDto.DiemRequest req) {
        return service.taoDiem(id, req);
    }

    @PutMapping("/checkpoints/{id}")
    PatrolDto.DiemResponse updateCheckpoint(@PathVariable UUID id, @Valid @RequestBody PatrolDto.DiemRequest req) {
        return service.suaDiem(id, req);
    }

    @DeleteMapping("/checkpoints/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void disableCheckpoint(@PathVariable UUID id) { service.tatDiem(id); }

    @GetMapping("/shifts")
    List<PatrolDto.CaTrucResponse> shifts() { return service.danhSachCa(); }

    @PostMapping("/shifts")
    @ResponseStatus(HttpStatus.CREATED)
    PatrolDto.CaTrucResponse createShift(@Valid @RequestBody PatrolDto.CaTrucRequest req) { return service.taoCa(req); }

    @PutMapping("/shifts/{id}")
    PatrolDto.CaTrucResponse updateShift(@PathVariable UUID id, @Valid @RequestBody PatrolDto.CaTrucRequest req) {
        return service.suaCa(id, req);
    }

    @DeleteMapping("/shifts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void disableShift(@PathVariable UUID id) { service.tatCa(id); }

    @GetMapping("/assignments")
    List<PatrolDto.PhanCongResponse> assignments(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.lichPhanCong(from, to);
    }

    @PostMapping("/assignments")
    @ResponseStatus(HttpStatus.CREATED)
    PatrolDto.PhanCongResponse assign(@Valid @RequestBody PatrolDto.PhanCongRequest req) { return service.phanCong(req); }

    @DeleteMapping("/assignments/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unassign(@PathVariable UUID id) { service.xoaPhanCong(id); }
}
```

- [ ] **Step 4: Chạy test, xác nhận pass**

Run: như Step 2. Expected: PASS (6 test).

- [ ] **Step 5: Chạy toàn bộ test access-service trên DB nháp**

Run: `TEST_DB_URL=jdbc:postgresql://localhost:55432/srp_tuantra_test JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service`
Expected: BUILD SUCCESS, 0 failure (đọc tổng ở `access-service/target/surefire-reports/*.txt`).

- [ ] **Step 6: Commit**

```bash
git add backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolAdminController.java \
        backend/access-service/src/test/java/vn/edu/srp/access/patrol/PatrolAdminControllerTest.java
git commit -m "feat:[BE][Patrol] API /security/patrol/admin cho khu vuc, diem, ca, phan cong"
```

---

### Task 5: Luật gateway

**Files:**
- Modify: `backend/api-gateway/src/main/java/vn/edu/srp/gateway/config/SecurityConfig.java` (khối `/api/v1/access/**`, quanh dòng 93–98)
- Test: `backend/api-gateway/src/test/java/vn/edu/srp/gateway/GatewayErrorTest.java`

**Interfaces:**
- Consumes: đường dẫn Task 4 qua gateway `/api/v1/access/security/patrol/admin/**`.

- [ ] **Step 1: Viết test** — thêm vào `GatewayErrorTest`, ngay sau `todayExceptionStaysNarrow()`:

```java
    // --- /api/v1/access/security/patrol/admin/**: ADMIN ghi, MANAGER chi doc ------------

    @Test
    @DisplayName("admin ghi va quan ly doc quan tri tuan tra -> qua tang phan quyen")
    void patrolAdminOpenForAdminAndManagerRead() {
        client.post().uri("/api/v1/access/security/patrol/admin/zones")
                .header("Authorization", "Bearer hop-le-admin")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue("{\"ten\":\"x\"}")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions.assertThat(status).isNotIn(401, 403));
        client.get().uri("/api/v1/access/security/patrol/admin/zones")
                .header("Authorization", "Bearer hop-le-quanly")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions.assertThat(status).isNotIn(401, 403));
    }

    @Test
    @DisplayName("quan ly khong ghi duoc, bao ve va cu dan khong vao duoc quan tri tuan tra")
    void patrolAdminStaysNarrow() {
        client.post().uri("/api/v1/access/security/patrol/admin/zones")
                .header("Authorization", "Bearer hop-le-quanly")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue("{\"ten\":\"x\"}")
                .exchange()
                .expectStatus().isForbidden();
        for (String token : List.of("hop-le-baove", "hop-le-cudan")) {
            client.get().uri("/api/v1/access/security/patrol/admin/zones")
                    .header("Authorization", "Bearer " + token)
                    .exchange()
                    .expectStatus().isForbidden();
        }
    }
```

- [ ] **Step 2: Chạy test, xác nhận fail**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl api-gateway -Dtest=GatewayErrorTest`
Expected: FAIL — admin/quản lý nhận 403 (luật `/api/v1/access/**` chỉ cho SECURITY), bảo vệ KHÔNG bị 403.

- [ ] **Step 3: Thêm luật** — trong `SecurityConfig.java`, chèn NGAY TRƯỚC dòng `.pathMatchers("/api/v1/access/**").hasRole("SECURITY")`:

```java
                        // Quan tri tuan tra (spec 2026-10-20): ADMIN cau hinh, MANAGER chi xem.
                        // Bao ve KHONG vao duoc — bao ve dung /security/patrol/me/** (sprint 2).
                        // Phai dat TRUOC luat /access/** ben duoi.
                        .pathMatchers(HttpMethod.GET, "/api/v1/access/security/patrol/admin/**")
                                .hasAnyRole("ADMIN", "MANAGER")
                        .pathMatchers("/api/v1/access/security/patrol/admin/**").hasRole("ADMIN")
```

- [ ] **Step 4: Chạy test, xác nhận pass**

Run: như Step 2. Expected: PASS toàn bộ `GatewayErrorTest`.

- [ ] **Step 5: Commit**

```bash
git add backend/api-gateway/src/main/java/vn/edu/srp/gateway/config/SecurityConfig.java \
        backend/api-gateway/src/test/java/vn/edu/srp/gateway/GatewayErrorTest.java
git commit -m "feat:[BE][Gateway] Mo /access/security/patrol/admin cho ADMIN ghi, MANAGER doc"
```

---

### Task 6: Frontend — API, quyền, route, menu

**Files (trong `fe-tuan-tra`):**
- Create: `src/api/patrol.ts`
- Create: `src/pages/patrol/tuan.ts`
- Create: `src/pages/patrol/PatrolAdminPage.tsx` (khung, tab tạm là chữ — Task 7 thay)
- Modify: `src/auth/permissions.ts` (thêm khóa `/patrol-admin`)
- Modify: `src/App.tsx` (thêm route)
- Modify: `src/components/Layout.tsx` (thêm mục menu + import icon)

**Interfaces:**
- Produces: `patrolAdminApi` với `zones()`, `createZone(i)`, `updateZone(id, i)`, `disableZone(id)`, `checkpoints(zoneId)`, `createCheckpoint(zoneId, i)`, `updateCheckpoint(id, i)`, `disableCheckpoint(id)`, `shifts()`, `createShift(i)`, `updateShift(id, i)`, `disableShift(id)`, `assignments(from, to)`, `assign(i)`, `unassign(id)`; kiểu `KhuVuc`, `DiemKiemTra`, `CaTruc`, `PhanCong`, `KhuVucInput`, `DiemInput`, `CaTrucInput`, `PhanCongInput`; trong `tuan.ts`: `dauTuan(d)`, `congNgay(d, n)`, `isoNgay(d)`, `nhanNgay(d)`.

- [ ] **Step 1: Cài phụ thuộc cho worktree frontend (một lần)**

Run: `cd /Users/mac/smart-apartment-platform/.claude/worktrees/fe-tuan-tra && npm ci`
Expected: kết thúc không lỗi.

- [ ] **Step 2: Viết `src/api/patrol.ts`**

```ts
import { apiFetch } from './client';

const P = '/access/security/patrol/admin';

/** Nguyên văn `PatrolDto.KhuVucResponse` của access-service. */
export interface KhuVuc {
  id: string;
  ten: string;
  moTa: string | null;
  dangDung: boolean;
  /** Số điểm kiểm tra ĐANG DÙNG của khu vực. */
  soDiem: number;
}

export interface DiemKiemTra {
  id: string;
  khuVucId: string;
  ten: string;
  huongDan: string | null;
  thuTu: number;
  dangDung: boolean;
}

export interface CaTruc {
  id: string;
  ten: string;
  /** `HH:mm:ss` */
  gioBatDau: string;
  gioKetThuc: string;
  /** Kết thúc trước giờ bắt đầu — kéo sang ngày hôm sau. */
  quaDem: boolean;
  dangDung: boolean;
}

export interface PhanCong {
  id: string;
  /** `YYYY-MM-DD` — ngày BẮT ĐẦU ca. */
  ngay: string;
  caTrucId: string;
  caTrucTen: string;
  khuVucId: string;
  khuVucTen: string;
  baoVeId: string;
  baoVeTen: string;
}

export interface KhuVucInput { ten: string; moTa: string | null; dangDung?: boolean }
export interface DiemInput { ten: string; huongDan: string | null; thuTu: number; dangDung?: boolean }
export interface CaTrucInput { ten: string; gioBatDau: string; gioKetThuc: string; dangDung?: boolean }
export interface PhanCongInput { ngay: string; caTrucId: string; khuVucId: string; baoVeId: string; baoVeTen: string }

export const patrolAdminApi = {
  zones: () => apiFetch<KhuVuc[]>(`${P}/zones`),
  createZone: (i: KhuVucInput) => apiFetch<KhuVuc>(`${P}/zones`, { method: 'POST', body: i }),
  updateZone: (id: string, i: KhuVucInput) => apiFetch<KhuVuc>(`${P}/zones/${id}`, { method: 'PUT', body: i }),
  disableZone: (id: string) => apiFetch<void>(`${P}/zones/${id}`, { method: 'DELETE' }),

  checkpoints: (zoneId: string) => apiFetch<DiemKiemTra[]>(`${P}/zones/${zoneId}/checkpoints`),
  createCheckpoint: (zoneId: string, i: DiemInput) =>
    apiFetch<DiemKiemTra>(`${P}/zones/${zoneId}/checkpoints`, { method: 'POST', body: i }),
  updateCheckpoint: (id: string, i: DiemInput) =>
    apiFetch<DiemKiemTra>(`${P}/checkpoints/${id}`, { method: 'PUT', body: i }),
  disableCheckpoint: (id: string) => apiFetch<void>(`${P}/checkpoints/${id}`, { method: 'DELETE' }),

  shifts: () => apiFetch<CaTruc[]>(`${P}/shifts`),
  createShift: (i: CaTrucInput) => apiFetch<CaTruc>(`${P}/shifts`, { method: 'POST', body: i }),
  updateShift: (id: string, i: CaTrucInput) => apiFetch<CaTruc>(`${P}/shifts/${id}`, { method: 'PUT', body: i }),
  disableShift: (id: string) => apiFetch<void>(`${P}/shifts/${id}`, { method: 'DELETE' }),

  assignments: (from: string, to: string) =>
    apiFetch<PhanCong[]>(`${P}/assignments?from=${from}&to=${to}`),
  assign: (i: PhanCongInput) => apiFetch<PhanCong>(`${P}/assignments`, { method: 'POST', body: i }),
  unassign: (id: string) => apiFetch<void>(`${P}/assignments/${id}`, { method: 'DELETE' }),
};
```

- [ ] **Step 3: Viết `src/pages/patrol/tuan.ts`**

```ts
/** Thứ Hai của tuần chứa `d` (giờ máy, không giờ). */
export function dauTuan(d: Date): Date {
  const x = new Date(d.getFullYear(), d.getMonth(), d.getDate());
  x.setDate(x.getDate() - ((x.getDay() + 6) % 7));
  return x;
}

export function congNgay(d: Date, n: number): Date {
  const x = new Date(d);
  x.setDate(x.getDate() + n);
  return x;
}

/** `YYYY-MM-DD` theo giờ máy — KHÔNG dùng toISOString (lệch ngày theo UTC). */
export function isoNgay(d: Date): string {
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${d.getFullYear()}-${m}-${day}`;
}

const THU = ['CN', 'T2', 'T3', 'T4', 'T5', 'T6', 'T7'];

/** "T2 20/10" */
export function nhanNgay(d: Date): string {
  return `${THU[d.getDay()]} ${d.getDate()}/${d.getMonth() + 1}`;
}
```

- [ ] **Step 4: Viết khung `src/pages/patrol/PatrolAdminPage.tsx` (tạm)**

```tsx
import { useState } from 'react';
import { ClipboardCheck } from 'lucide-react';
import { useAuth } from '../../auth/useAuth';

type Tab = 'khu-vuc' | 'ca' | 'phan-cong';

const TABS: { id: Tab; label: string }[] = [
  { id: 'khu-vuc', label: 'Khu vực & điểm kiểm tra' },
  { id: 'ca', label: 'Ca trực' },
  { id: 'phan-cong', label: 'Phân công' },
];

/** ADMIN cấu hình; MANAGER chỉ xem (gateway chặn ghi). */
export function PatrolAdminPage() {
  const { user } = useAuth();
  const chiXem = !(user?.roles ?? []).includes('ADMIN');
  const [tab, setTab] = useState<Tab>('khu-vuc');

  return (
    <div className="fade-in" style={{ display: 'flex', flexDirection: 'column', gap: '1rem' }}>
      <h1 style={{ display: 'flex', alignItems: 'center', gap: '.6rem', fontSize: '1.4rem' }}>
        <ClipboardCheck className="w-5 h-5" /> Ca trực & tuần tra
        {chiXem && <span className="badge badge-warning" style={{ fontSize: '.7rem' }}>Chỉ xem</span>}
      </h1>
      <div style={{ display: 'flex', gap: '.5rem', flexWrap: 'wrap' }}>
        {TABS.map(t => (
          <button key={t.id} type="button" className={`btn ${tab === t.id ? 'btn-primary' : 'btn-secondary'}`}
            onClick={() => setTab(t.id)}>{t.label}</button>
        ))}
      </div>
      <section className="glass-panel" style={{ padding: '1.25rem' }}>{tab}</section>
    </div>
  );
}
```

- [ ] **Step 5: Đăng ký quyền, route, menu**

`src/auth/permissions.ts` — thêm vào `ROUTE_ROLES`, ngay sau dòng `'/emergencies': ...`:

```ts
  // Admin cấu hình tuần tra; ban quản lý xem lịch trực (gateway chỉ cho MANAGER GET).
  '/patrol-admin': ['ADMIN', 'MANAGER'],
```

`src/App.tsx` — thêm import cạnh các import page khác và route ngay sau route `emergencies`:

```tsx
import { PatrolAdminPage } from './pages/patrol/PatrolAdminPage';
```
```tsx
        <Route path="patrol-admin" element={<RequireRole><PatrolAdminPage /></RequireRole>} />
```

`src/components/Layout.tsx` — thêm `ClipboardCheck` vào cuối danh sách import từ `lucide-react` (dòng 2), và thêm mục menu ngay sau mục `/emergencies`:

```tsx
    { path: '/patrol-admin', icon: ClipboardCheck, label: 'Ca trực & tuần tra' },
```

- [ ] **Step 6: Kiểm kiểu**

Run: `npx tsc -b` (trong `fe-tuan-tra`)
Expected: không có `error TS`.

- [ ] **Step 7: Commit**

```bash
git add src/api/patrol.ts src/pages/patrol src/auth/permissions.ts src/App.tsx src/components/Layout.tsx
git commit -m "feat:[FE][Patrol] API quan tri tuan tra, route /patrol-admin va muc menu"
```

---

### Task 7: Frontend — 3 tab quản trị

**Files (trong `fe-tuan-tra`):**
- Create: `src/pages/patrol/KhuVucTab.tsx`, `src/pages/patrol/CaTrucTab.tsx`, `src/pages/patrol/PhanCongTab.tsx`
- Modify: `src/pages/patrol/PatrolAdminPage.tsx` (thay `{tab}` bằng component)

**Interfaces:**
- Consumes: `patrolAdminApi` + kiểu (Task 6), `usersApi.list()` từ `src/api/users.ts` (trả `Account[]` có `id`, `fullName`, `role`, `status`), `ApiError` từ `src/api/client.ts`, hàm trong `tuan.ts`.
- Produces: `KhuVucTab({ chiXem })`, `CaTrucTab({ chiXem })`, `PhanCongTab({ chiXem })`.

- [ ] **Step 1: Viết `KhuVucTab.tsx`**

```tsx
import { useCallback, useEffect, useState } from 'react';
import { Plus, Power } from 'lucide-react';
import { patrolAdminApi, type DiemKiemTra, type KhuVuc } from '../../api/patrol';
import { ApiError } from '../../api/client';

const loiCua = (e: unknown) => (e instanceof ApiError ? e.detail : 'Không gọi được máy chủ');

export function KhuVucTab({ chiXem }: { chiXem: boolean }) {
  const [khuVuc, setKhuVuc] = useState<KhuVuc[]>([]);
  const [chon, setChon] = useState<string | null>(null);
  const [diem, setDiem] = useState<DiemKiemTra[]>([]);
  const [loi, setLoi] = useState<string | null>(null);
  const [tenKv, setTenKv] = useState('');
  const [moTaKv, setMoTaKv] = useState('');
  const [tenDiem, setTenDiem] = useState('');
  const [huongDan, setHuongDan] = useState('');

  const taiKhuVuc = useCallback(async () => {
    try {
      const ds = await patrolAdminApi.zones();
      setKhuVuc(ds);
      setChon(c => c ?? ds[0]?.id ?? null);
    } catch (e) { setLoi(loiCua(e)); }
  }, []);

  const taiDiem = useCallback(async (id: string) => {
    try { setDiem(await patrolAdminApi.checkpoints(id)); } catch (e) { setLoi(loiCua(e)); }
  }, []);

  useEffect(() => { void taiKhuVuc(); }, [taiKhuVuc]);
  useEffect(() => { if (chon) void taiDiem(chon); else setDiem([]); }, [chon, taiDiem]);

  const lam = async (viec: () => Promise<unknown>) => {
    setLoi(null);
    try { await viec(); await taiKhuVuc(); if (chon) await taiDiem(chon); } catch (e) { setLoi(loiCua(e)); }
  };

  const kvDangChon = khuVuc.find(k => k.id === chon);

  return (
    <div style={{ display: 'grid', gridTemplateColumns: 'minmax(260px, 1fr) 2fr', gap: '1rem' }}>
      <div>
        <h2 style={{ fontSize: '1rem', marginBottom: '.75rem' }}>Khu vực</h2>
        {loi && <div className="badge badge-warning" style={{ display: 'block', marginBottom: '.75rem' }}>{loi}</div>}
        {!chiXem && (
          <form style={{ display: 'flex', flexDirection: 'column', gap: '.5rem', marginBottom: '1rem' }}
            onSubmit={e => { e.preventDefault(); void lam(async () => {
              await patrolAdminApi.createZone({ ten: tenKv, moTa: moTaKv || null }); setTenKv(''); setMoTaKv('');
            }); }}>
            <input className="form-input" placeholder="Tên khu vực (vd Tầng hầm B1)" value={tenKv} onChange={e => setTenKv(e.target.value)} required />
            <input className="form-input" placeholder="Mô tả" value={moTaKv} onChange={e => setMoTaKv(e.target.value)} />
            <button className="btn btn-primary" type="submit"><Plus className="w-4 h-4" /> Thêm khu vực</button>
          </form>
        )}
        <div style={{ display: 'flex', flexDirection: 'column', gap: '.4rem' }}>
          {khuVuc.map(k => (
            <button key={k.id} type="button" onClick={() => setChon(k.id)}
              className={`btn ${k.id === chon ? 'btn-primary' : 'btn-secondary'}`}
              style={{ justifyContent: 'space-between', opacity: k.dangDung ? 1 : 0.55 }}>
              <span>{k.ten}</span>
              <small>{k.dangDung ? `${k.soDiem} điểm` : 'Đã tắt'}</small>
            </button>
          ))}
          {khuVuc.length === 0 && <p style={{ color: 'var(--text-muted)' }}>Chưa có khu vực.</p>}
        </div>
      </div>

      <div>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '.75rem' }}>
          <h2 style={{ fontSize: '1rem' }}>Điểm kiểm tra {kvDangChon ? `— ${kvDangChon.ten}` : ''}</h2>
          {!chiXem && kvDangChon && (
            <button type="button" className="btn btn-secondary" onClick={() => void lam(() =>
              kvDangChon.dangDung
                ? patrolAdminApi.disableZone(kvDangChon.id)
                : patrolAdminApi.updateZone(kvDangChon.id, { ten: kvDangChon.ten, moTa: kvDangChon.moTa, dangDung: true }))}>
              <Power className="w-4 h-4" /> {kvDangChon.dangDung ? 'Tắt khu vực' : 'Bật lại khu vực'}
            </button>
          )}
        </div>
        {!chiXem && kvDangChon?.dangDung && (
          <form style={{ display: 'flex', gap: '.5rem', marginBottom: '1rem', flexWrap: 'wrap' }}
            onSubmit={e => { e.preventDefault(); void lam(async () => {
              await patrolAdminApi.createCheckpoint(kvDangChon.id, { ten: tenDiem, huongDan: huongDan || null, thuTu: diem.length });
              setTenDiem(''); setHuongDan('');
            }); }}>
            <input className="form-input" style={{ flex: 1, minWidth: 180 }} placeholder="Tên điểm (vd Bình chữa cháy cột 3)" value={tenDiem} onChange={e => setTenDiem(e.target.value)} required />
            <input className="form-input" style={{ flex: 2, minWidth: 220 }} placeholder="Hướng dẫn kiểm tra" value={huongDan} onChange={e => setHuongDan(e.target.value)} />
            <button className="btn btn-primary" type="submit"><Plus className="w-4 h-4" /> Thêm điểm</button>
          </form>
        )}
        {diem.length ? (
          <div className="table-container"><table>
            <thead><tr><th>#</th><th>Điểm</th><th>Hướng dẫn</th><th>Trạng thái</th>{!chiXem && <th />}</tr></thead>
            <tbody>{diem.map(d => (
              <tr key={d.id} style={{ opacity: d.dangDung ? 1 : 0.55 }}>
                <td>{d.thuTu + 1}</td><td><b>{d.ten}</b></td><td>{d.huongDan || '—'}</td>
                <td><span className={`badge ${d.dangDung ? 'badge-success' : 'badge-warning'}`}>{d.dangDung ? 'Đang dùng' : 'Đã tắt'}</span></td>
                {!chiXem && <td><button type="button" className="btn btn-secondary" onClick={() => void lam(() =>
                  d.dangDung
                    ? patrolAdminApi.disableCheckpoint(d.id)
                    : patrolAdminApi.updateCheckpoint(d.id, { ten: d.ten, huongDan: d.huongDan, thuTu: d.thuTu, dangDung: true }))}>
                  {d.dangDung ? 'Tắt' : 'Bật'}</button></td>}
              </tr>))}</tbody>
          </table></div>
        ) : <p style={{ color: 'var(--text-muted)' }}>{kvDangChon ? 'Khu vực chưa có điểm kiểm tra.' : 'Chọn một khu vực.'}</p>}
      </div>
    </div>
  );
}
```

- [ ] **Step 2: Viết `CaTrucTab.tsx`**

```tsx
import { useCallback, useEffect, useState } from 'react';
import { Moon, Plus } from 'lucide-react';
import { patrolAdminApi, type CaTruc } from '../../api/patrol';
import { ApiError } from '../../api/client';

const loiCua = (e: unknown) => (e instanceof ApiError ? e.detail : 'Không gọi được máy chủ');
const hhmm = (t: string) => t.slice(0, 5);

export function CaTrucTab({ chiXem }: { chiXem: boolean }) {
  const [ca, setCa] = useState<CaTruc[]>([]);
  const [loi, setLoi] = useState<string | null>(null);
  const [ten, setTen] = useState('');
  const [bd, setBd] = useState('06:00');
  const [kt, setKt] = useState('14:00');

  const tai = useCallback(async () => {
    try { setCa(await patrolAdminApi.shifts()); } catch (e) { setLoi(loiCua(e)); }
  }, []);
  useEffect(() => { void tai(); }, [tai]);

  const lam = async (viec: () => Promise<unknown>) => {
    setLoi(null);
    try { await viec(); await tai(); } catch (e) { setLoi(loiCua(e)); }
  };

  return (
    <div>
      {loi && <div className="badge badge-warning" style={{ display: 'block', marginBottom: '.75rem' }}>{loi}</div>}
      {!chiXem && (
        <form style={{ display: 'flex', gap: '.5rem', flexWrap: 'wrap', alignItems: 'center', marginBottom: '1rem' }}
          onSubmit={e => { e.preventDefault(); void lam(async () => {
            await patrolAdminApi.createShift({ ten, gioBatDau: bd, gioKetThuc: kt }); setTen('');
          }); }}>
          <input className="form-input" placeholder="Tên ca (vd Sáng)" value={ten} onChange={e => setTen(e.target.value)} required />
          <label>Từ <input className="form-input" type="time" value={bd} onChange={e => setBd(e.target.value)} required /></label>
          <label>Đến <input className="form-input" type="time" value={kt} onChange={e => setKt(e.target.value)} required /></label>
          <button className="btn btn-primary" type="submit"><Plus className="w-4 h-4" /> Thêm ca</button>
          <small style={{ color: 'var(--text-muted)' }}>Giờ kết thúc nhỏ hơn giờ bắt đầu = ca qua đêm.</small>
        </form>
      )}
      {ca.length ? (
        <div className="table-container"><table>
          <thead><tr><th>Ca</th><th>Giờ</th><th>Trạng thái</th>{!chiXem && <th />}</tr></thead>
          <tbody>{ca.map(c => (
            <tr key={c.id} style={{ opacity: c.dangDung ? 1 : 0.55 }}>
              <td><b>{c.ten}</b></td>
              <td>{hhmm(c.gioBatDau)} – {hhmm(c.gioKetThuc)} {c.quaDem && <span title="Qua đêm"><Moon className="w-4 h-4" /></span>}</td>
              <td><span className={`badge ${c.dangDung ? 'badge-success' : 'badge-warning'}`}>{c.dangDung ? 'Đang dùng' : 'Đã tắt'}</span></td>
              {!chiXem && <td><button type="button" className="btn btn-secondary" onClick={() => void lam(() =>
                c.dangDung
                  ? patrolAdminApi.disableShift(c.id)
                  : patrolAdminApi.updateShift(c.id, { ten: c.ten, gioBatDau: hhmm(c.gioBatDau), gioKetThuc: hhmm(c.gioKetThuc), dangDung: true }))}>
                {c.dangDung ? 'Tắt' : 'Bật'}</button></td>}
            </tr>))}</tbody>
        </table></div>
      ) : <p style={{ color: 'var(--text-muted)' }}>Chưa có ca trực.</p>}
    </div>
  );
}
```

- [ ] **Step 3: Viết `PhanCongTab.tsx`**

```tsx
import { useCallback, useEffect, useMemo, useState } from 'react';
import { ChevronLeft, ChevronRight, Plus, X } from 'lucide-react';
import { patrolAdminApi, type CaTruc, type KhuVuc, type PhanCong } from '../../api/patrol';
import { usersApi, type Account } from '../../api/users';
import { ApiError } from '../../api/client';
import { congNgay, dauTuan, isoNgay, nhanNgay } from './tuan';

const loiCua = (e: unknown) => (e instanceof ApiError ? e.detail : 'Không gọi được máy chủ');

/** Lưới tuần: hàng = khu vực, cột = ngày; mỗi ô liệt kê bảo vệ theo ca. */
export function PhanCongTab({ chiXem }: { chiXem: boolean }) {
  const [tuan, setTuan] = useState(() => dauTuan(new Date()));
  const [khuVuc, setKhuVuc] = useState<KhuVuc[]>([]);
  const [ca, setCa] = useState<CaTruc[]>([]);
  const [lich, setLich] = useState<PhanCong[]>([]);
  const [baoVe, setBaoVe] = useState<Account[]>([]);
  const [loi, setLoi] = useState<string | null>(null);
  const [o, setO] = useState<{ khuVucId: string; ngay: string } | null>(null);
  const [caChon, setCaChon] = useState('');
  const [baoVeChon, setBaoVeChon] = useState('');

  const ngay = useMemo(() => Array.from({ length: 7 }, (_, i) => congNgay(tuan, i)), [tuan]);

  const taiLich = useCallback(async () => {
    try { setLich(await patrolAdminApi.assignments(isoNgay(ngay[0]), isoNgay(ngay[6]))); } catch (e) { setLoi(loiCua(e)); }
  }, [ngay]);

  useEffect(() => {
    void (async () => {
      try {
        const [kv, c] = await Promise.all([patrolAdminApi.zones(), patrolAdminApi.shifts()]);
        setKhuVuc(kv.filter(k => k.dangDung));
        setCa(c.filter(x => x.dangDung));
      } catch (e) { setLoi(loiCua(e)); }
      // MANAGER không gọi được /identity/** — chỉ admin cần danh sách bảo vệ để phân công.
      if (!chiXem) {
        try { setBaoVe((await usersApi.list()).filter(u => u.role === 'SECURITY' && u.status === 'ACTIVE')); }
        catch (e) { setLoi(loiCua(e)); }
      }
    })();
  }, [chiXem]);
  useEffect(() => { void taiLich(); }, [taiLich]);

  const lam = async (viec: () => Promise<unknown>) => {
    setLoi(null);
    try { await viec(); await taiLich(); } catch (e) { setLoi(loiCua(e)); }
  };

  const themPhanCong = () => {
    const bv = baoVe.find(b => b.id === baoVeChon);
    if (!o || !caChon || !bv) return;
    void lam(async () => {
      await patrolAdminApi.assign({ ngay: o.ngay, caTrucId: caChon, khuVucId: o.khuVucId, baoVeId: bv.id, baoVeTen: bv.fullName });
      setBaoVeChon('');
    });
  };

  return (
    <div>
      <div style={{ display: 'flex', alignItems: 'center', gap: '.5rem', marginBottom: '1rem' }}>
        <button type="button" className="btn btn-secondary" onClick={() => setTuan(t => congNgay(t, -7))}><ChevronLeft className="w-4 h-4" /></button>
        <b>Tuần {nhanNgay(ngay[0])} – {nhanNgay(ngay[6])}</b>
        <button type="button" className="btn btn-secondary" onClick={() => setTuan(t => congNgay(t, 7))}><ChevronRight className="w-4 h-4" /></button>
        <button type="button" className="btn btn-secondary" onClick={() => setTuan(dauTuan(new Date()))}>Tuần này</button>
      </div>
      {loi && <div className="badge badge-warning" style={{ display: 'block', marginBottom: '.75rem' }}>{loi}</div>}

      {!chiXem && o && (
        <div className="glass-panel" style={{ padding: '.75rem', marginBottom: '1rem', display: 'flex', gap: '.5rem', flexWrap: 'wrap', alignItems: 'center' }}>
          <b>{khuVuc.find(k => k.id === o.khuVucId)?.ten} · {o.ngay}</b>
          <select className="form-input" value={caChon} onChange={e => setCaChon(e.target.value)}>
            <option value="">Chọn ca</option>
            {ca.map(c => <option key={c.id} value={c.id}>{c.ten} ({c.gioBatDau.slice(0, 5)}–{c.gioKetThuc.slice(0, 5)})</option>)}
          </select>
          <select className="form-input" value={baoVeChon} onChange={e => setBaoVeChon(e.target.value)}>
            <option value="">Chọn bảo vệ</option>
            {baoVe.map(b => <option key={b.id} value={b.id}>{b.fullName} ({b.username})</option>)}
          </select>
          <button type="button" className="btn btn-primary" disabled={!caChon || !baoVeChon} onClick={themPhanCong}><Plus className="w-4 h-4" /> Phân công</button>
          <button type="button" className="btn btn-secondary" onClick={() => setO(null)}>Đóng</button>
        </div>
      )}

      {khuVuc.length === 0 || ca.length === 0 ? (
        <p style={{ color: 'var(--text-muted)' }}>Cần ít nhất một khu vực và một ca đang dùng để phân công.</p>
      ) : (
        <div className="table-container"><table>
          <thead><tr><th>Khu vực</th>{ngay.map(d => <th key={isoNgay(d)}>{nhanNgay(d)}</th>)}</tr></thead>
          <tbody>{khuVuc.map(k => (
            <tr key={k.id}>
              <td><b>{k.ten}</b></td>
              {ngay.map(d => {
                const iso = isoNgay(d);
                const trongO = lich.filter(p => p.khuVucId === k.id && p.ngay === iso);
                return (
                  <td key={iso} style={{ verticalAlign: 'top', minWidth: 140 }}>
                    {ca.map(c => {
                      const ds = trongO.filter(p => p.caTrucId === c.id);
                      if (ds.length === 0) return null;
                      return (
                        <div key={c.id} style={{ marginBottom: '.35rem' }}>
                          <small style={{ color: 'var(--text-muted)' }}>{c.ten}</small>
                          {ds.map(p => (
                            <div key={p.id} style={{ display: 'flex', alignItems: 'center', gap: '.25rem' }}>
                              <span>{p.baoVeTen}</span>
                              {!chiXem && <button type="button" aria-label="Bỏ phân công" className="btn btn-secondary" style={{ padding: '0 .25rem' }}
                                onClick={() => void lam(() => patrolAdminApi.unassign(p.id))}><X className="w-3 h-3" /></button>}
                            </div>
                          ))}
                        </div>
                      );
                    })}
                    {!chiXem && <button type="button" className="btn btn-secondary" style={{ padding: '.1rem .4rem' }}
                      onClick={() => setO({ khuVucId: k.id, ngay: iso })}><Plus className="w-3 h-3" /></button>}
                  </td>
                );
              })}
            </tr>
          ))}</tbody>
        </table></div>
      )}
    </div>
  );
}
```

- [ ] **Step 4: Gắn tab vào trang** — trong `PatrolAdminPage.tsx` thêm import và thay `<section ...>{tab}</section>`:

```tsx
import { KhuVucTab } from './KhuVucTab';
import { CaTrucTab } from './CaTrucTab';
import { PhanCongTab } from './PhanCongTab';
```
```tsx
      <section className="glass-panel" style={{ padding: '1.25rem' }}>
        {tab === 'khu-vuc' && <KhuVucTab chiXem={chiXem} />}
        {tab === 'ca' && <CaTrucTab chiXem={chiXem} />}
        {tab === 'phan-cong' && <PhanCongTab chiXem={chiXem} />}
      </section>
```

- [ ] **Step 5: Kiểm kiểu + build**

Run: `npx tsc -b && npx vite build` (trong `fe-tuan-tra`)
Expected: không `error TS`, build xong (`dist/` tạo ra).

- [ ] **Step 6: Commit**

```bash
git add src/pages/patrol
git commit -m "feat:[FE][Patrol] Trang quan tri: khu vuc & diem, ca truc, luoi phan cong tuan"
```

---

### Task 8: Kiểm chứng đầu-cuối trên DB nháp

**Mục tiêu:** chạy access-service + gateway + frontend của worktree, access-service trỏ DB nháp, không đụng DB chung và không giết bộ đang chạy lâu hơn cần thiết.

- [ ] **Step 1: Chuẩn bị worktree để `dev.sh` chạy được**

```bash
cd /Users/mac/smart-apartment-platform/.claude/worktrees/feat+tuan-tra
mkdir -p .claude/skills && cp -R /Users/mac/smart-apartment-platform/.claude/skills/run-smart-apartment-platform .claude/skills/
cp /Users/mac/smart-apartment-platform/.env .env
ln -sfn /Users/mac/smart-apartment-platform/.claude/worktrees/fe-tuan-tra frontend
```
(`.claude/`, `.env`, `frontend/` đều bị gitignore — không commit.)

- [ ] **Step 2: Dừng bộ đang chạy từ checkout chính**

Run: `/Users/mac/smart-apartment-platform/.claude/skills/run-smart-apartment-platform/dev.sh down`

- [ ] **Step 3: Chạy access-service của worktree trên DB nháp, rồi dựng phần còn lại**

```bash
cd /Users/mac/smart-apartment-platform/.claude/worktrees/feat+tuan-tra
DEV=.claude/skills/run-smart-apartment-platform/dev.sh
set -a; . ./.env; set +a
export DB_PORT="${POSTGRES_HOST_PORT:-5432}" DB_NAME=srp_tuantra_test \
       REDIS_PORT="${REDIS_HOST_PORT:-6379}" MONGO_URI="mongodb://localhost:${MONGO_HOST_PORT:-27017}/srp_logs" \
       KAFKA_BOOTSTRAP_SERVERS="localhost:${KAFKA_HOST_PORT:-29092}" SPRING_KAFKA_LISTENER_AUTO_STARTUP=false \
       JAVA_HOME=$(/usr/libexec/java_home -v 21)
(cd backend && ./mvnw -q install -DskipTests >/dev/null)
mkdir -p /tmp/srp-dev/logs /tmp/srp-dev/pids
(cd backend && perl -MPOSIX -e 'POSIX::setsid(); exec @ARGV' ./mvnw -pl access-service spring-boot:run \
   </dev/null >/tmp/srp-dev/logs/access-service.log 2>&1 & echo $! > /tmp/srp-dev/pids/access-service)
until curl -sf localhost:8083/actuator/health >/dev/null; do sleep 2; done
$DEV up      # access-service báo "da chay" và bị bỏ qua; các service khác dùng srp
$DEV smoke
```
Expected: `SMOKE PASS`. `docker exec srp-postgres psql -U srp_admin -d srp -tAc "select max(version::int) from access.flyway_schema_history"` → vẫn `11`.

- [ ] **Step 4: Lái thật qua gateway**

```bash
TOK=$(curl -s -X POST localhost:8080/api/v1/identity/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"admin123"}' | jq -r .accessToken)
H="Authorization: Bearer $TOK"
KV=$(curl -s -X POST localhost:8080/api/v1/access/security/patrol/admin/zones -H "$H" -H 'Content-Type: application/json' \
  -d '{"ten":"Tang ham B1","moTa":"bai xe"}' | jq -r .id)
curl -s -X POST localhost:8080/api/v1/access/security/patrol/admin/zones/$KV/checkpoints -H "$H" -H 'Content-Type: application/json' \
  -d '{"ten":"Binh chua chay cot 3","thuTu":0}' | jq .
CA=$(curl -s -X POST localhost:8080/api/v1/access/security/patrol/admin/shifts -H "$H" -H 'Content-Type: application/json' \
  -d '{"ten":"Dem","gioBatDau":"22:00","gioKetThuc":"06:00"}' | jq -r .id)
BV=$(docker exec srp-postgres psql -U srp_admin -d srp -tAc "select id from identity.app_user where username='test.security'")
curl -s -X POST localhost:8080/api/v1/access/security/patrol/admin/assignments -H "$H" -H 'Content-Type: application/json' \
  -d "{\"ngay\":\"$(date +%F)\",\"caTrucId\":\"$CA\",\"khuVucId\":\"$KV\",\"baoVeId\":\"$BV\",\"baoVeTen\":\"Test Bao Ve\"}" | jq .
MTOK=$(curl -s -X POST localhost:8080/api/v1/identity/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"test.manager","password":"TestSrp@2026"}' | jq -r .accessToken)
curl -s -o /dev/null -w 'manager GET %{http_code}\n' localhost:8080/api/v1/access/security/patrol/admin/zones -H "Authorization: Bearer $MTOK"
curl -s -o /dev/null -w 'manager POST %{http_code}\n' -X POST localhost:8080/api/v1/access/security/patrol/admin/zones \
  -H "Authorization: Bearer $MTOK" -H 'Content-Type: application/json' -d '{"ten":"x"}'
```
Expected: các POST trả JSON có `id`; ca `"quaDem": true`; `manager GET 200`, `manager POST 403`.

- [ ] **Step 5: Chụp giao diện**

Run: `node .claude/skills/run-smart-apartment-platform/ui.mjs /patrol-admin`
Mở ảnh `/tmp/srp-dev/shots/patrol-admin.png` và nhìn: phải thấy tiêu đề "Ca trực & tuần tra", tab khu vực có "Tang ham B1". Bấm tab Phân công bằng tay ở http://localhost:5173/patrol-admin: ô ngày hôm nay của "Tang ham B1" có "Dem · Test Bao Ve".

- [ ] **Step 6: Trả lại bộ chạy chính**

```bash
.claude/skills/run-smart-apartment-platform/dev.sh down
/Users/mac/smart-apartment-platform/.claude/skills/run-smart-apartment-platform/dev.sh up
```
Expected: checkout chính chạy lại, `dev.sh smoke` PASS.

- [ ] **Step 7: Push nhánh (không mở PR khi `feat/cong-ra-vao` chưa merge)**

```bash
cd /Users/mac/smart-apartment-platform/.claude/worktrees/feat+tuan-tra && git status --porcelain && git push -u origin feat/tuan-tra
cd /Users/mac/smart-apartment-platform/.claude/worktrees/fe-tuan-tra && git status --porcelain && git push -u origin feat/tuan-tra
```
Expected: `git status --porcelain` rỗng trước khi push.
