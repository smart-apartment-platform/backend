# Tuần tra — Sprint 3: Bàn giao ca — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Cuối ca, bảo vệ lập biên bản bàn giao (tự gom tiến độ tuần tra, điểm có vấn đề, sự cố đang mở + ghi chú); bảo vệ ca kế tiếp cùng khu vực thấy biên bản khi vào ca và xác nhận "Đã nhận"; ADMIN/MANAGER xem mọi biên bản.

**Architecture:** Bảng `ban_giao` (V14) lưu một biên bản cho mỗi phân công giao, với nội dung CHỤP LẠI lúc giao dạng JSON (TEXT) để không đổi theo dữ liệu sau này, và "ô nhận" (`nhan_ngay`, `nhan_ca_truc_id`) = ca kế tiếp cùng khu vực tính lúc giao. `BanGiaoService` + `BanGiaoController` (`/security/patrol/me/handovers`, `/security/patrol/me/assignments/{id}/handover`) + `GET /security/patrol/reports/handovers`. Không đổi gateway (dùng luật `/me/**` = SECURITY và `GET /reports/**` = ADMIN/MANAGER/SECURITY sẵn có). Sự cố đang mở đọc qua component public mới `SuCoDangMo` trong `vn.edu.srp.access` (repository sự cố là package-private).

**Tech Stack:** Spring Boot 3.5 / JDK 21, JPA, Flyway, Jackson `ObjectMapper` (bean sẵn có); React + TypeScript + Vite.

Spec: `docs/superpowers/specs/2026-10-20-tuan-tra-ca-truc-design.md` (Q4, mục 5 Bàn giao, 6, 9 Sprint 3).

## Global Constraints

- Worktree backend: `/Users/mac/smart-apartment-platform/.claude/worktrees/feat+tuan-tra`; frontend: `/Users/mac/smart-apartment-platform/.claude/worktrees/fe-tuan-tra`. Nhánh `feat/tuan-tra`. KHÔNG `cd` về checkout chính.
- Migration sprint này: **`V14__tuan_tra_ban_giao.sql`**.
- **KHÔNG chạy test hay service của worktree trên DB chung `srp`.** Test access-service luôn có `TEST_DB_URL=jdbc:postgresql://localhost:55432/srp_tuantra_test` (từ `backend/`, `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q ...`). Cuối mỗi task chạm DB: `docker exec srp-postgres psql -U srp_admin -d srp -tAc "select max(version::int) from access.flyway_schema_history"` phải là `11`.
- **Q1:** đang trong ca = `now` (giờ VN) trong `[bắt đầu − 15', kết thúc + 15']` (`CaTrucClock.dangTrongCa`). `ngay` phân công = ngày BẮT ĐẦU ca.
- **Q4 — Bàn giao:**
  - Người giao phải là chủ phân công (403 `"phan cong nay khong phai cua ban"`) và đang trong ca (403 `"ngoai gio ca truc, chi xem duoc"`). Mỗi phân công giao đúng MỘT biên bản (409 `"ca nay da ban giao"`).
  - Nội dung chụp lại lúc giao: tổng điểm đang dùng, số đã kiểm tra, danh sách điểm `VAN_DE` (tên, ghi chú, ảnh), danh sách sự cố `OPEN`/`INVESTIGATING` (id, tiêu đề, mức độ, vị trí, trạng thái), cộng `ghiChu` người giao (≤ 1000 ký tự, có thể trống).
  - Ô nhận = phân công cùng khu vực có giờ bắt đầu thực (`CaTrucClock.batDau`) SỚM NHẤT mà SAU giờ bắt đầu ca giao, xét `ngay` trong `[ngày giao, ngày giao + 2]`. Không có → `nhanNgay`/`nhanCaTruc` null ("chờ, không có ca sau").
  - Người nhận: bảo vệ có phân công khớp (cùng khu vực, `ngay = nhanNgay`, `ca = nhanCaTruc`) và đang trong ca phân công đó (403 `"ban khong phai nguoi nhan ca nay"` / `"ngoai gio ca truc, chi xem duoc"`). Nhận một lần (409 `"bien ban da duoc nhan"`).
  - Biên bản chờ nhận của bảo vệ = biên bản chưa nhận có ô nhận khớp một phân công của bảo vệ trong `[hôm nay − 1, hôm nay + 1]`.
  - Danh sách cho báo cáo: ADMIN/MANAGER mọi biên bản có ngày ca giao trong khoảng; SECURITY chỉ biên bản mình giao hoặc mình nhận. Khoảng ngày ≤ 62 (`PatrolTen.kiemKhoangNgay`).
- Người gọi luôn là header `X-User-Id` (gateway đặt); vai trò từ `X-Roles` (dùng `PatrolReportController.chiCuaToi` sẵn có cho phạm vi).
- Thông báo lỗi tiếng Việt không dấu, chữ thường; giao diện tiếng Việt có dấu.
- Commit: `feat:[BE][Patrol] ...`, `feat:[FE][Patrol] ...`; KHÔNG Co-Authored-By hay "Generated with Claude Code".

---

## File Structure

Backend:

| File | Trách nhiệm |
|---|---|
| `backend/access-service/src/main/resources/db/migration/V14__tuan_tra_ban_giao.sql` | Bảng `ban_giao` |
| `backend/access-service/src/main/java/vn/edu/srp/access/SuCoDangMo.java` | Component public: sự cố OPEN/INVESTIGATING (bọc repository package-private) |
| `backend/access-service/src/main/java/vn/edu/srp/access/AccessRepository.java` (sửa) | Thêm `findByStatusInOrderByCreatedAtDesc` |
| `.../access/patrol/BanGiao.java`, `BanGiaoRepository.java` | Entity + truy vấn |
| `.../access/patrol/BanGiaoDto.java` | Record API bàn giao + nội dung JSON |
| `.../access/patrol/BanGiaoService.java`, `BanGiaoController.java` | Nghiệp vụ Q4 + API |
| `.../access/patrol/PhanCongRepository.java` (sửa) | `findByKhuVucIdAndNgayBetween` |
| `.../access/patrol/PatrolGuardService.java` (sửa) | `checklist(PhanCong)` thành package-private để dùng lại |

Frontend (`fe-tuan-tra/src/`):

| File | Trách nhiệm |
|---|---|
| `api/patrol.ts` (sửa) | Kiểu + `patrolHandoverApi` |
| `pages/patrol/BanGiaoChiTiet.tsx` | Hiển thị nội dung một biên bản (dùng chung) |
| `pages/security/BanGiaoKhoi.tsx` | Khối bàn giao trong tab Tuần tra: biên bản chờ nhận + nút bàn giao ca |
| `pages/security/TuanTraTab.tsx` (sửa) | Gắn `BanGiaoKhoi` |
| `pages/patrol/BanGiaoPanel.tsx` | Danh sách biên bản cho trang báo cáo |
| `pages/patrol/PatrolReportsPage.tsx` (sửa) | Gắn `BanGiaoPanel` |

---

### Task 1: V14, entity, repository, đọc sự cố đang mở

**Files:**
- Create: `backend/access-service/src/main/resources/db/migration/V14__tuan_tra_ban_giao.sql`
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/BanGiao.java`, `BanGiaoRepository.java`
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/SuCoDangMo.java`
- Modify: `backend/access-service/src/main/java/vn/edu/srp/access/AccessRepository.java`
- Modify: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/PhanCongRepository.java`
- Modify (test): `backend/access-service/src/test/java/vn/edu/srp/access/patrol/PatrolPersistenceTest.java`

**Interfaces:**
- Produces: `BanGiao(UUID phanCongGiaoId, UUID khuVucId, LocalDate nhanNgay, UUID nhanCaTrucId, String ghiChu, String noiDung)`; `nhan(UUID phanCongNhanId, String nguoiNhanTen)`; getters `getId, getPhanCongGiaoId, getKhuVucId, getNhanNgay, getNhanCaTrucId, getGhiChu, getNoiDung, getGiaoLuc, getPhanCongNhanId, getNguoiNhanTen, getNhanLuc`; `daNhan()`. `BanGiaoRepository`: `Optional<BanGiao> findByPhanCongGiaoId(UUID)`, `boolean existsByPhanCongGiaoId(UUID)`, `List<BanGiao> findByPhanCongGiaoIdIn(Collection<UUID>)`, `List<BanGiao> findByPhanCongNhanIdIsNullAndKhuVucIdIn(Collection<UUID>)`. `PhanCongRepository.findByKhuVucIdAndNgayBetween(UUID khuVucId, LocalDate from, LocalDate to)`. `SuCoDangMo.danhSach(): List<SecurityIncident>`.

- [ ] **Step 1: Sửa dọn dữ liệu và thêm test** — trong `PatrolPersistenceTest` thêm field `@Autowired BanGiaoRepository banGiao;`, dòng đầu tiên của `sach()` thêm `banGiao.deleteAllInBatch();` (trước `ketQua.deleteAllInBatch();`), và thêm test:

```java
    @Test
    void banGiaoLuuNhanVaMotBienBanMotPhanCong() {
        KhuVuc kv = khuVuc.saveAndFlush(new KhuVuc("Ham BG", null));
        PhanCong giao = phanCongMau(kv);
        PhanCong nhan = phanCongMau(kv);
        BanGiao bg = banGiao.saveAndFlush(new BanGiao(giao.getId(), kv.getId(), nhan.getNgay(), nhan.getCaTrucId(),
                "binh cot 3 can thay", "{\"tongDiem\":1}"));
        assertThat(banGiao.findByPhanCongGiaoId(giao.getId())).isPresent();
        assertThat(banGiao.findByPhanCongNhanIdIsNullAndKhuVucIdIn(List.of(kv.getId()))).hasSize(1);

        bg.nhan(nhan.getId(), "Bao Ve B");
        banGiao.saveAndFlush(bg);
        assertThat(banGiao.findById(bg.getId()).orElseThrow().daNhan()).isTrue();
        assertThat(banGiao.findByPhanCongNhanIdIsNullAndKhuVucIdIn(List.of(kv.getId()))).isEmpty();
        assertThat(phanCong.findByKhuVucIdAndNgayBetween(kv.getId(), giao.getNgay(), giao.getNgay())).hasSize(2);

        assertThatThrownBy(() -> banGiao.saveAndFlush(new BanGiao(giao.getId(), kv.getId(), null, null, null, "{}")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
```

- [ ] **Step 2: Chạy, xác nhận fail biên dịch**

Run: `TEST_DB_URL=jdbc:postgresql://localhost:55432/srp_tuantra_test JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service -Dtest=PatrolPersistenceTest`
Expected: FAIL — `cannot find symbol: class BanGiaoRepository`.

- [ ] **Step 3: Viết V14**

```sql
-- Tuan tra sprint 3 (spec 2026-10-20 Q4): bien ban ban giao ca.
-- noi_dung la JSON CHUP LAI luc giao (tien do, diem co van de, su co dang mo) — khong doi theo du lieu sau.
-- nhan_ngay/nhan_ca_truc_id = ca ke tiep cung khu vuc tinh luc giao; null = khong co ca sau.
CREATE TABLE ban_giao (
    id                 UUID PRIMARY KEY,
    phan_cong_giao_id  UUID          NOT NULL REFERENCES phan_cong (id),
    khu_vuc_id         UUID          NOT NULL REFERENCES khu_vuc (id),
    nhan_ngay          DATE,
    nhan_ca_truc_id    UUID          REFERENCES ca_truc (id),
    ghi_chu            VARCHAR(1000),
    noi_dung           TEXT          NOT NULL,
    giao_luc           TIMESTAMPTZ   NOT NULL,
    phan_cong_nhan_id  UUID          REFERENCES phan_cong (id),
    nguoi_nhan_ten     VARCHAR(150),
    nhan_luc           TIMESTAMPTZ,
    CONSTRAINT ban_giao_mot_phan_cong UNIQUE (phan_cong_giao_id),
    CONSTRAINT ban_giao_o_nhan_du CHECK ((nhan_ngay IS NULL) = (nhan_ca_truc_id IS NULL)),
    CONSTRAINT ban_giao_nhan_du CHECK ((phan_cong_nhan_id IS NULL) = (nhan_luc IS NULL))
);

CREATE INDEX idx_ban_giao_cho_nhan ON ban_giao (khu_vuc_id, nhan_ngay) WHERE phan_cong_nhan_id IS NULL;
```

- [ ] **Step 4: Viết entity, repository, truy vấn mới**

`BanGiao.java`:

```java
package vn.edu.srp.access.patrol;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Bien ban ban giao ca (bang access.ban_giao — V14). noiDung la JSON chup lai luc giao. */
@Entity
@Table(name = "ban_giao")
public class BanGiao {
    @Id private UUID id;
    @Column(name = "phan_cong_giao_id", nullable = false) private UUID phanCongGiaoId;
    @Column(name = "khu_vuc_id", nullable = false) private UUID khuVucId;
    @Column(name = "nhan_ngay") private LocalDate nhanNgay;
    @Column(name = "nhan_ca_truc_id") private UUID nhanCaTrucId;
    @Column(name = "ghi_chu") private String ghiChu;
    @Column(name = "noi_dung", nullable = false, columnDefinition = "TEXT") private String noiDung;
    @Column(name = "giao_luc", nullable = false) private Instant giaoLuc;
    @Column(name = "phan_cong_nhan_id") private UUID phanCongNhanId;
    @Column(name = "nguoi_nhan_ten") private String nguoiNhanTen;
    @Column(name = "nhan_luc") private Instant nhanLuc;

    protected BanGiao() { }

    public BanGiao(UUID phanCongGiaoId, UUID khuVucId, LocalDate nhanNgay, UUID nhanCaTrucId,
                   String ghiChu, String noiDung) {
        this.id = UUID.randomUUID();
        this.phanCongGiaoId = phanCongGiaoId;
        this.khuVucId = khuVucId;
        this.nhanNgay = nhanNgay;
        this.nhanCaTrucId = nhanCaTrucId;
        this.ghiChu = ghiChu;
        this.noiDung = noiDung;
        this.giaoLuc = Instant.now();
    }

    public void nhan(UUID phanCongNhanId, String nguoiNhanTen) {
        this.phanCongNhanId = phanCongNhanId;
        this.nguoiNhanTen = nguoiNhanTen;
        this.nhanLuc = Instant.now();
    }

    public boolean daNhan() { return phanCongNhanId != null; }

    public UUID getId() { return id; }
    public UUID getPhanCongGiaoId() { return phanCongGiaoId; }
    public UUID getKhuVucId() { return khuVucId; }
    public LocalDate getNhanNgay() { return nhanNgay; }
    public UUID getNhanCaTrucId() { return nhanCaTrucId; }
    public String getGhiChu() { return ghiChu; }
    public String getNoiDung() { return noiDung; }
    public Instant getGiaoLuc() { return giaoLuc; }
    public UUID getPhanCongNhanId() { return phanCongNhanId; }
    public String getNguoiNhanTen() { return nguoiNhanTen; }
    public Instant getNhanLuc() { return nhanLuc; }
}
```

`BanGiaoRepository.java`:

```java
package vn.edu.srp.access.patrol;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface BanGiaoRepository extends JpaRepository<BanGiao, UUID> {
    Optional<BanGiao> findByPhanCongGiaoId(UUID phanCongGiaoId);
    boolean existsByPhanCongGiaoId(UUID phanCongGiaoId);
    List<BanGiao> findByPhanCongGiaoIdIn(Collection<UUID> phanCongGiaoIds);
    List<BanGiao> findByPhanCongNhanIdIsNullAndKhuVucIdIn(Collection<UUID> khuVucIds);
}
```

`PhanCongRepository.java` — thêm:

```java
    List<PhanCong> findByKhuVucIdAndNgayBetween(UUID khuVucId, LocalDate from, LocalDate to);
```

`AccessRepository.java` — trong `SecurityIncidentRepository` thêm:

```java
    List<SecurityIncident> findByStatusInOrderByCreatedAtDesc(List<String> statuses);
```

`SuCoDangMo.java`:

```java
package vn.edu.srp.access;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Su co dang mo (OPEN/INVESTIGATING) cho bien ban ban giao ca. Cua public duy nhat ra ngoai goi
 * vn.edu.srp.access — SecurityIncidentRepository co y de package-private.
 */
@Component
public class SuCoDangMo {

    private static final List<String> DANG_MO = List.of("OPEN", "INVESTIGATING");

    private final SecurityIncidentRepository incidents;

    SuCoDangMo(SecurityIncidentRepository incidents) {
        this.incidents = incidents;
    }

    @Transactional(readOnly = true)
    public List<SecurityIncident> danhSach() {
        return incidents.findByStatusInOrderByCreatedAtDesc(DANG_MO);
    }
}
```

- [ ] **Step 5: Chạy, xác nhận pass** — như Step 2. Expected: PASS. Kiểm `srp` vẫn `11`.

- [ ] **Step 6: Commit**

```bash
git add backend/access-service/src/main/resources/db/migration/V14__tuan_tra_ban_giao.sql \
        backend/access-service/src/main/java/vn/edu/srp/access/patrol/BanGiao.java \
        backend/access-service/src/main/java/vn/edu/srp/access/patrol/BanGiaoRepository.java \
        backend/access-service/src/main/java/vn/edu/srp/access/patrol/PhanCongRepository.java \
        backend/access-service/src/main/java/vn/edu/srp/access/SuCoDangMo.java \
        backend/access-service/src/main/java/vn/edu/srp/access/AccessRepository.java \
        backend/access-service/src/test/java/vn/edu/srp/access/patrol/PatrolPersistenceTest.java
git commit -m "feat:[BE][Patrol] V14 bien ban ban giao ca va doc su co dang mo"
```

---

### Task 2: BanGiaoService (Q4)

**Files:**
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/BanGiaoDto.java`
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/BanGiaoService.java`
- Modify: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolGuardService.java` (đổi `private List<TuanTraDto.DiemChecklist> checklist(PhanCong p)` thành package-private: bỏ `private`)
- Test: `backend/access-service/src/test/java/vn/edu/srp/access/patrol/BanGiaoServiceTest.java`

**Interfaces:**
- Consumes: Task 1; `PatrolGuardService.checklist(PhanCong)`; `CaTrucClock`; `SuCoDangMo`; `ObjectMapper`; `PatrolTen` (`tenCa`, `tenKhuVuc`, `kiemKhoangNgay`).
- Produces:
  - `BanGiaoDto` records: `VanDe(String diem, String ghiChu, String anhUrl)`, `SuCo(UUID id, String tieuDe, String mucDo, String viTri, String trangThai)`, `NoiDung(int tongDiem, int daKiemTra, List<VanDe> vanDe, List<SuCo> suCoMo)`, `GiaoRequest(@Size(max = 1000) String ghiChu)`, `BanGiaoView(UUID id, UUID phanCongGiaoId, LocalDate ngay, String caTruc, String khuVuc, String nguoiGiao, String ghiChu, Instant giaoLuc, LocalDate nhanNgay, String nhanCaTruc, String nguoiNhan, Instant nhanLuc, NoiDung noiDung)`, `CuaToi(List<BanGiaoView> daGiao, List<BanGiaoView> choNhan)`.
  - `BanGiaoService`: `BanGiaoView giao(UUID baoVeId, UUID phanCongId, String ghiChu)`, `CuaToi cuaToi(UUID baoVeId)` (daGiao = biên bản của các phân công của bảo vệ có `ngay` trong `[hôm nay − 1, hôm nay]`), `BanGiaoView nhan(UUID baoVeId, UUID banGiaoId)`, `List<BanGiaoView> danhSach(LocalDate from, LocalDate to, UUID chiBaoVe)`.

- [ ] **Step 1: Viết `BanGiaoDto.java`**

```java
package vn.edu.srp.access.patrol;

import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Record cua API ban giao ca (spec Q4). NoiDung la phan duoc chup lai luc giao (luu JSON). */
public final class BanGiaoDto {
    private BanGiaoDto() { }

    public record VanDe(String diem, String ghiChu, String anhUrl) { }

    public record SuCo(UUID id, String tieuDe, String mucDo, String viTri, String trangThai) { }

    public record NoiDung(int tongDiem, int daKiemTra, List<VanDe> vanDe, List<SuCo> suCoMo) { }

    public record GiaoRequest(@Size(max = 1000) String ghiChu) { }

    /** nhanNgay/nhanCaTruc null = khong co ca sau cung khu vuc; nguoiNhan null = chua nhan. */
    public record BanGiaoView(UUID id, UUID phanCongGiaoId, LocalDate ngay, String caTruc, String khuVuc,
                              String nguoiGiao, String ghiChu, Instant giaoLuc,
                              LocalDate nhanNgay, String nhanCaTruc, String nguoiNhan, Instant nhanLuc,
                              NoiDung noiDung) { }

    public record CuaToi(List<BanGiaoView> daGiao, List<BanGiaoView> choNhan) { }
}
```

- [ ] **Step 2: Viết test service**

```java
package vn.edu.srp.access.patrol;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import vn.edu.srp.access.AccessApiException;
import vn.edu.srp.access.SecurityIncident;
import vn.edu.srp.access.SuCoDangMo;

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

class BanGiaoServiceTest {

    PhanCongRepository phanCong = mock(PhanCongRepository.class);
    KhuVucRepository khuVuc = mock(KhuVucRepository.class);
    CaTrucRepository ca = mock(CaTrucRepository.class);
    BanGiaoRepository banGiao = mock(BanGiaoRepository.class);
    PatrolGuardService guard = mock(PatrolGuardService.class);
    SuCoDangMo suCo = mock(SuCoDangMo.class);
    ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule());

    static final LocalDate NGAY = LocalDate.of(2026, 10, 20);
    static final UUID BAO_VE_A = UUID.randomUUID();
    static final UUID BAO_VE_B = UUID.randomUUID();
    KhuVuc ham = new KhuVuc("Tang ham B1", null);
    CaTruc sang = new CaTruc("Sang", LocalTime.of(6, 0), LocalTime.of(14, 0));
    CaTruc chieu = new CaTruc("Chieu", LocalTime.of(14, 0), LocalTime.of(22, 0));
    CaTruc dem = new CaTruc("Dem", LocalTime.of(22, 0), LocalTime.of(6, 0));
    PhanCong giaoSang = new PhanCong(NGAY, sang.getId(), ham.getId(), BAO_VE_A, "Bao Ve A");
    PhanCong nhanChieu = new PhanCong(NGAY, chieu.getId(), ham.getId(), BAO_VE_B, "Bao Ve B");
    PhanCong dangDem = new PhanCong(NGAY, dem.getId(), ham.getId(), BAO_VE_B, "Bao Ve B");

    BanGiaoService luc(int ngay, int gio, int phut) {
        ZonedDateTime t = ZonedDateTime.of(2026, 10, ngay, gio, phut, 0, 0, CaTrucClock.VN);
        CaTrucClock clock = new CaTrucClock(Clock.fixed(t.toInstant(), CaTrucClock.VN), Duration.ofMinutes(15));
        return new BanGiaoService(phanCong, khuVuc, ca, banGiao, guard, suCo, clock, json);
    }

    @BeforeEach
    void dung() {
        when(khuVuc.findAll()).thenReturn(List.of(ham));
        when(ca.findAll()).thenReturn(List.of(sang, chieu, dem));
        when(phanCong.findById(giaoSang.getId())).thenReturn(Optional.of(giaoSang));
        when(phanCong.findById(nhanChieu.getId())).thenReturn(Optional.of(nhanChieu));
        when(phanCong.findByKhuVucIdAndNgayBetween(ham.getId(), NGAY, NGAY.plusDays(2)))
                .thenReturn(List.of(dangDem, giaoSang, nhanChieu));
        when(guard.checklist(giaoSang)).thenReturn(List.of(
                new TuanTraDto.DiemChecklist(UUID.randomUUID(), "Binh chua chay", null, 0, true, "OK", null, null, null),
                new TuanTraDto.DiemChecklist(UUID.randomUUID(), "Cua thoat hiem", null, 1, true, "VAN_DE",
                        "bi chan", "/api/v1/residence/files/a.jpg", null),
                new TuanTraDto.DiemChecklist(UUID.randomUUID(), "Den su co", null, 2, true, null, null, null, null)));
        when(suCo.danhSach()).thenReturn(List.of(
                new SecurityIncident("Mat dien ham", "KHAC", "CAO", "Ham B1", "chap dien", UUID.randomUUID())));
        when(banGiao.save(any(BanGiao.class))).thenAnswer(i -> i.getArgument(0));
    }

    private static HttpStatus status(Throwable t) { return ((AccessApiException) t).getStatus(); }

    @Test
    void giaoChupNoiDungVaChonCaKeTiepSomNhat() {
        var bg = luc(20, 13, 55).giao(BAO_VE_A, giaoSang.getId(), "  binh cot 3 can thay  ");

        assertThat(bg.nhanNgay()).isEqualTo(NGAY);
        assertThat(bg.nhanCaTruc()).isEqualTo("Chieu");   // 14:00 som hon Dem 22:00
        assertThat(bg.ghiChu()).isEqualTo("binh cot 3 can thay");
        assertThat(bg.noiDung().tongDiem()).isEqualTo(3);
        assertThat(bg.noiDung().daKiemTra()).isEqualTo(2);
        assertThat(bg.noiDung().vanDe()).extracting(BanGiaoDto.VanDe::diem).containsExactly("Cua thoat hiem");
        assertThat(bg.noiDung().suCoMo()).extracting(BanGiaoDto.SuCo::tieuDe).containsExactly("Mat dien ham");
        ArgumentCaptor<BanGiao> luu = ArgumentCaptor.forClass(BanGiao.class);
        verify(banGiao).save(luu.capture());
        assertThat(luu.getValue().getNoiDung()).contains("Cua thoat hiem").contains("Mat dien ham");
    }

    @Test
    void khongCoCaSauThiONhanTrong() {
        when(phanCong.findByKhuVucIdAndNgayBetween(ham.getId(), NGAY, NGAY.plusDays(2))).thenReturn(List.of(giaoSang));
        var bg = luc(20, 13, 55).giao(BAO_VE_A, giaoSang.getId(), null);
        assertThat(bg.nhanNgay()).isNull();
        assertThat(bg.nhanCaTruc()).isNull();
    }

    @Test
    void nguoiKhacKhongGiaoDuoc() {
        assertThatThrownBy(() -> luc(20, 13, 55).giao(BAO_VE_B, giaoSang.getId(), null))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.FORBIDDEN));
        verify(banGiao, never()).save(any());
    }

    @Test
    void ngoaiCaKhongGiaoDuoc() {
        assertThatThrownBy(() -> luc(20, 15, 0).giao(BAO_VE_A, giaoSang.getId(), null))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void giaoHaiLanTra409() {
        when(banGiao.existsByPhanCongGiaoId(giaoSang.getId())).thenReturn(true);
        assertThatThrownBy(() -> luc(20, 13, 55).giao(BAO_VE_A, giaoSang.getId(), null))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.CONFLICT));
    }

    private BanGiao bienBanChoChieu() {
        return new BanGiao(giaoSang.getId(), ham.getId(), NGAY, chieu.getId(), null,
                "{\"tongDiem\":3,\"daKiemTra\":2,\"vanDe\":[],\"suCoMo\":[]}");
    }

    @Test
    void nguoiNhanCaKeTiepNhanDuoc() {
        BanGiao bg = bienBanChoChieu();
        when(banGiao.findById(bg.getId())).thenReturn(Optional.of(bg));
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE_B, NGAY.minusDays(1), NGAY.plusDays(1)))
                .thenReturn(List.of(nhanChieu, dangDem));

        var kq = luc(20, 13, 50).nhan(BAO_VE_B, bg.getId());   // 13:50 nam trong khoang du truoc ca chieu

        assertThat(kq.nguoiNhan()).isEqualTo("Bao Ve B");
        assertThat(bg.getPhanCongNhanId()).isEqualTo(nhanChieu.getId());
    }

    @Test
    void khongPhaiNguoiNhanTra403() {
        BanGiao bg = bienBanChoChieu();
        when(banGiao.findById(bg.getId())).thenReturn(Optional.of(bg));
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE_A, NGAY.minusDays(1), NGAY.plusDays(1)))
                .thenReturn(List.of(giaoSang));
        assertThatThrownBy(() -> luc(20, 13, 50).nhan(BAO_VE_A, bg.getId()))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void nhanHaiLanTra409() {
        BanGiao bg = bienBanChoChieu();
        bg.nhan(nhanChieu.getId(), "Bao Ve B");
        when(banGiao.findById(bg.getId())).thenReturn(Optional.of(bg));
        assertThatThrownBy(() -> luc(20, 14, 5).nhan(BAO_VE_B, bg.getId()))
                .satisfies(t -> assertThat(status(t)).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void choNhanChiGomBienBanCoONhanKhopPhanCongCuaToi() {
        BanGiao choChieu = bienBanChoChieu();
        BanGiao choDem = new BanGiao(UUID.randomUUID(), ham.getId(), NGAY.plusDays(5), dem.getId(), null,
                "{\"tongDiem\":0,\"daKiemTra\":0,\"vanDe\":[],\"suCoMo\":[]}");
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE_B, NGAY.minusDays(1), NGAY.plusDays(1)))
                .thenReturn(List.of(nhanChieu));
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE_B, NGAY.minusDays(1), NGAY))
                .thenReturn(List.of(nhanChieu));
        when(banGiao.findByPhanCongNhanIdIsNullAndKhuVucIdIn(any())).thenReturn(List.of(choChieu, choDem));
        when(banGiao.findByPhanCongGiaoIdIn(any())).thenReturn(List.of());
        when(phanCong.findAllById(any())).thenReturn(List.of(giaoSang));

        var cuaToi = luc(20, 13, 50).cuaToi(BAO_VE_B);

        assertThat(cuaToi.choNhan()).extracting(BanGiaoDto.BanGiaoView::id).containsExactly(choChieu.getId());
    }

    @Test
    void baoVeChiThayBienBanMinhGiaoHoacNhan() {
        BanGiao cuaA = bienBanChoChieu();
        when(phanCong.findByNgayBetweenOrderByNgayAsc(NGAY, NGAY)).thenReturn(List.of(giaoSang, nhanChieu));
        when(banGiao.findByPhanCongGiaoIdIn(any())).thenReturn(List.of(cuaA));
        when(phanCong.findAllById(any())).thenReturn(List.of(giaoSang));

        assertThat(luc(20, 16, 0).danhSach(NGAY, NGAY, BAO_VE_A)).hasSize(1);
        assertThat(luc(20, 16, 0).danhSach(NGAY, NGAY, UUID.randomUUID())).isEmpty();
        assertThat(luc(20, 16, 0).danhSach(NGAY, NGAY, null)).hasSize(1);
    }
}
```

- [ ] **Step 3: Chạy, xác nhận fail**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service -Dtest=BanGiaoServiceTest`
Expected: FAIL — `cannot find symbol: class BanGiaoService`.

- [ ] **Step 4: Đổi `checklist` trong `PatrolGuardService` thành package-private** — đổi dòng `private List<TuanTraDto.DiemChecklist> checklist(PhanCong p) {` thành `List<TuanTraDto.DiemChecklist> checklist(PhanCong p) {`.

- [ ] **Step 5: Viết `BanGiaoService.java`**

```java
package vn.edu.srp.access.patrol;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.access.AccessApiException;
import vn.edu.srp.access.SuCoDangMo;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Ban giao ca (spec Q4). Noi dung chup lai luc giao va luu JSON; o nhan (ngay + ca ke tiep cung
 * khu vuc) tinh luc giao. Nguoi goi luon la X-User-Id.
 */
@Service
public class BanGiaoService {

    private final PhanCongRepository phanCong;
    private final KhuVucRepository khuVuc;
    private final CaTrucRepository ca;
    private final BanGiaoRepository banGiao;
    private final PatrolGuardService guard;
    private final SuCoDangMo suCo;
    private final CaTrucClock clock;
    private final ObjectMapper json;

    BanGiaoService(PhanCongRepository phanCong, KhuVucRepository khuVuc, CaTrucRepository ca,
                   BanGiaoRepository banGiao, PatrolGuardService guard, SuCoDangMo suCo,
                   CaTrucClock clock, ObjectMapper json) {
        this.phanCong = phanCong;
        this.khuVuc = khuVuc;
        this.ca = ca;
        this.banGiao = banGiao;
        this.guard = guard;
        this.suCo = suCo;
        this.clock = clock;
        this.json = json;
    }

    @Transactional
    public BanGiaoDto.BanGiaoView giao(UUID baoVeId, UUID phanCongId, String ghiChu) {
        PhanCong p = phanCong.findById(phanCongId)
                .orElseThrow(() -> new AccessApiException(HttpStatus.NOT_FOUND, "khong tim thay phan cong"));
        if (!p.getBaoVeId().equals(baoVeId)) {
            throw new AccessApiException(HttpStatus.FORBIDDEN, "phan cong nay khong phai cua ban");
        }
        Map<UUID, CaTruc> caTheoId = caTheoId();
        CaTruc c = caTheoId.get(p.getCaTrucId());
        if (!clock.dangTrongCa(p.getNgay(), c.getGioBatDau(), c.getGioKetThuc())) {
            throw new AccessApiException(HttpStatus.FORBIDDEN, "ngoai gio ca truc, chi xem duoc");
        }
        if (banGiao.existsByPhanCongGiaoId(p.getId())) {
            throw new AccessApiException(HttpStatus.CONFLICT, "ca nay da ban giao");
        }

        List<TuanTraDto.DiemChecklist> checklist = guard.checklist(p);
        BanGiaoDto.NoiDung noiDung = new BanGiaoDto.NoiDung(
                (int) checklist.stream().filter(TuanTraDto.DiemChecklist::dangDung).count(),
                (int) checklist.stream().filter(d -> d.dangDung() && d.trangThai() != null).count(),
                checklist.stream().filter(d -> KetQuaKiemTra.VAN_DE.equals(d.trangThai()))
                        .map(d -> new BanGiaoDto.VanDe(d.ten(), d.ghiChu(), d.anhUrl())).toList(),
                suCo.danhSach().stream()
                        .map(s -> new BanGiaoDto.SuCo(s.getId(), s.getTitle(), s.getSeverity(), s.getLocation(), s.getStatus()))
                        .toList());

        PhanCong keTiep = caKeTiep(p, caTheoId);
        BanGiao bg = banGiao.save(new BanGiao(p.getId(), p.getKhuVucId(),
                keTiep == null ? null : keTiep.getNgay(),
                keTiep == null ? null : keTiep.getCaTrucId(),
                rongThanhNull(ghiChu), ghiJson(noiDung)));
        return tra(bg, p, PatrolTen.tenCa(ca), PatrolTen.tenKhuVuc(khuVuc));
    }

    @Transactional(readOnly = true)
    public BanGiaoDto.CuaToi cuaToi(UUID baoVeId) {
        LocalDate homNay = clock.homNay();
        Map<UUID, String> tenCa = PatrolTen.tenCa(ca);
        Map<UUID, String> tenKhuVuc = PatrolTen.tenKhuVuc(khuVuc);

        List<UUID> phanCongGanDay = phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(baoVeId, homNay.minusDays(1), homNay)
                .stream().map(PhanCong::getId).toList();
        List<BanGiaoDto.BanGiaoView> daGiao = traNhieu(banGiao.findByPhanCongGiaoIdIn(phanCongGanDay), tenCa, tenKhuVuc);

        List<PhanCong> cuaToi = phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(baoVeId, homNay.minusDays(1), homNay.plusDays(1));
        Set<String> oCuaToi = cuaToi.stream().map(p -> oNhan(p.getKhuVucId(), p.getNgay(), p.getCaTrucId()))
                .collect(Collectors.toSet());
        Set<UUID> khuVucCuaToi = cuaToi.stream().map(PhanCong::getKhuVucId).collect(Collectors.toSet());
        List<BanGiao> cho = khuVucCuaToi.isEmpty() ? List.of()
                : banGiao.findByPhanCongNhanIdIsNullAndKhuVucIdIn(khuVucCuaToi).stream()
                        .filter(b -> b.getNhanNgay() != null
                                && oCuaToi.contains(oNhan(b.getKhuVucId(), b.getNhanNgay(), b.getNhanCaTrucId())))
                        .toList();
        return new BanGiaoDto.CuaToi(daGiao, traNhieu(cho, tenCa, tenKhuVuc));
    }

    @Transactional
    public BanGiaoDto.BanGiaoView nhan(UUID baoVeId, UUID banGiaoId) {
        BanGiao bg = banGiao.findById(banGiaoId)
                .orElseThrow(() -> new AccessApiException(HttpStatus.NOT_FOUND, "khong tim thay bien ban ban giao"));
        if (bg.daNhan()) {
            throw new AccessApiException(HttpStatus.CONFLICT, "bien ban da duoc nhan");
        }
        LocalDate homNay = clock.homNay();
        PhanCong cuaToi = bg.getNhanNgay() == null ? null
                : phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(baoVeId, homNay.minusDays(1), homNay.plusDays(1)).stream()
                        .filter(p -> p.getKhuVucId().equals(bg.getKhuVucId())
                                && p.getNgay().equals(bg.getNhanNgay())
                                && p.getCaTrucId().equals(bg.getNhanCaTrucId()))
                        .findFirst().orElse(null);
        if (cuaToi == null) {
            throw new AccessApiException(HttpStatus.FORBIDDEN, "ban khong phai nguoi nhan ca nay");
        }
        CaTruc c = caTheoId().get(cuaToi.getCaTrucId());
        if (!clock.dangTrongCa(cuaToi.getNgay(), c.getGioBatDau(), c.getGioKetThuc())) {
            throw new AccessApiException(HttpStatus.FORBIDDEN, "ngoai gio ca truc, chi xem duoc");
        }
        bg.nhan(cuaToi.getId(), cuaToi.getBaoVeTen());
        BanGiao luu = banGiao.save(bg);
        PhanCong giao = phanCong.findById(bg.getPhanCongGiaoId()).orElseThrow();
        return tra(luu, giao, PatrolTen.tenCa(ca), PatrolTen.tenKhuVuc(khuVuc));
    }

    /** chiBaoVe null = moi bien ban (ADMIN/MANAGER); khac null = chi bien ban bao ve do giao hoac nhan. */
    @Transactional(readOnly = true)
    public List<BanGiaoDto.BanGiaoView> danhSach(LocalDate from, LocalDate to, UUID chiBaoVe) {
        PatrolTen.kiemKhoangNgay(from, to);
        List<UUID> ids = phanCong.findByNgayBetweenOrderByNgayAsc(from, to).stream().map(PhanCong::getId).toList();
        if (ids.isEmpty()) return List.of();
        List<BanGiao> ds = banGiao.findByPhanCongGiaoIdIn(ids);
        if (chiBaoVe != null) {
            Map<UUID, PhanCong> pc = phanCong.findAllById(ds.stream()
                            .flatMap(b -> java.util.stream.Stream.of(b.getPhanCongGiaoId(), b.getPhanCongNhanId()))
                            .filter(Objects::nonNull).collect(Collectors.toSet())).stream()
                    .collect(Collectors.toMap(PhanCong::getId, Function.identity()));
            ds = ds.stream().filter(b -> laCua(pc.get(b.getPhanCongGiaoId()), chiBaoVe)
                    || laCua(pc.get(b.getPhanCongNhanId()), chiBaoVe)).toList();
        }
        return traNhieu(ds, PatrolTen.tenCa(ca), PatrolTen.tenKhuVuc(khuVuc));
    }

    // --- phu tro ----------------------------------------------------------

    /** Phan cong cung khu vuc co gio bat dau thuc som nhat SAU gio bat dau ca giao, trong 2 ngay toi. */
    private PhanCong caKeTiep(PhanCong p, Map<UUID, CaTruc> caTheoId) {
        CaTruc c = caTheoId.get(p.getCaTrucId());
        ZonedDateTime batDauGiao = clock.batDau(p.getNgay(), c.getGioBatDau());
        return phanCong.findByKhuVucIdAndNgayBetween(p.getKhuVucId(), p.getNgay(), p.getNgay().plusDays(2)).stream()
                .filter(x -> clock.batDau(x.getNgay(), caTheoId.get(x.getCaTrucId()).getGioBatDau()).isAfter(batDauGiao))
                .min(Comparator.comparing((PhanCong x) -> clock.batDau(x.getNgay(), caTheoId.get(x.getCaTrucId()).getGioBatDau())))
                .orElse(null);
    }

    private List<BanGiaoDto.BanGiaoView> traNhieu(List<BanGiao> ds, Map<UUID, String> tenCa, Map<UUID, String> tenKhuVuc) {
        if (ds.isEmpty()) return List.of();
        Map<UUID, PhanCong> giao = phanCong.findAllById(ds.stream().map(BanGiao::getPhanCongGiaoId).toList()).stream()
                .collect(Collectors.toMap(PhanCong::getId, Function.identity()));
        return ds.stream()
                .sorted(Comparator.comparing(BanGiao::getGiaoLuc).reversed())
                .map(b -> tra(b, giao.get(b.getPhanCongGiaoId()), tenCa, tenKhuVuc))
                .toList();
    }

    private BanGiaoDto.BanGiaoView tra(BanGiao b, PhanCong giao, Map<UUID, String> tenCa, Map<UUID, String> tenKhuVuc) {
        return new BanGiaoDto.BanGiaoView(b.getId(), b.getPhanCongGiaoId(),
                giao == null ? null : giao.getNgay(),
                giao == null ? null : tenCa.get(giao.getCaTrucId()),
                tenKhuVuc.get(b.getKhuVucId()),
                giao == null ? null : giao.getBaoVeTen(),
                b.getGhiChu(), b.getGiaoLuc(),
                b.getNhanNgay(), b.getNhanCaTrucId() == null ? null : tenCa.get(b.getNhanCaTrucId()),
                b.getNguoiNhanTen(), b.getNhanLuc(), docJson(b.getNoiDung()));
    }

    private Map<UUID, CaTruc> caTheoId() {
        return ca.findAll().stream().collect(Collectors.toMap(CaTruc::getId, Function.identity()));
    }

    private static boolean laCua(PhanCong p, UUID baoVeId) {
        return p != null && p.getBaoVeId().equals(baoVeId);
    }

    private static String oNhan(UUID khuVucId, LocalDate ngay, UUID caTrucId) {
        return khuVucId + "|" + ngay + "|" + caTrucId;
    }

    private String ghiJson(BanGiaoDto.NoiDung noiDung) {
        try {
            return json.writeValueAsString(noiDung);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("khong ghi duoc noi dung ban giao", e);
        }
    }

    private BanGiaoDto.NoiDung docJson(String s) {
        try {
            return json.readValue(s, BanGiaoDto.NoiDung.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("khong doc duoc noi dung ban giao", e);
        }
    }

    private static String rongThanhNull(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
```

Nếu `SecurityIncident` không có `getId()` public, dùng getter tương ứng có sẵn trong lớp đó (kiểm `backend/access-service/src/main/java/vn/edu/srp/access/SecurityIncident.java`); constructor dùng trong test là `SecurityIncident(String title, String incidentType, String severity, String location, String description, UUID reporterId)` — nếu khác, điều chỉnh test cho đúng constructor thật và ghi vào báo cáo.

- [ ] **Step 6: Chạy, xác nhận pass**

Run: `TEST_DB_URL=jdbc:postgresql://localhost:55432/srp_tuantra_test JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service -Dtest='vn.edu.srp.access.patrol.*Test'`
Expected: PASS (BanGiaoServiceTest 11 test, các test patrol khác vẫn xanh).

- [ ] **Step 7: Commit**

```bash
git add backend/access-service/src/main/java/vn/edu/srp/access/patrol/BanGiaoDto.java \
        backend/access-service/src/main/java/vn/edu/srp/access/patrol/BanGiaoService.java \
        backend/access-service/src/main/java/vn/edu/srp/access/patrol/PatrolGuardService.java \
        backend/access-service/src/test/java/vn/edu/srp/access/patrol/BanGiaoServiceTest.java
git commit -m "feat:[BE][Patrol] Service ban giao ca: chup bien ban, ca ke tiep, xac nhan nhan"
```

---

### Task 3: BanGiaoController + danh sách trong báo cáo

**Files:**
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/BanGiaoController.java`
- Test: `backend/access-service/src/test/java/vn/edu/srp/access/patrol/BanGiaoControllerTest.java`

**Interfaces:**
- Consumes: `BanGiaoService` (Task 2), `PatrolReportController.chiCuaToi(UUID, String)` (static, package-private, sẵn có).
- Produces: `POST /security/patrol/me/assignments/{id}/handover` (body `GiaoRequest`, 201), `GET /security/patrol/me/handovers` (`CuaToi`), `POST /security/patrol/me/handovers/{id}/receive` (`BanGiaoView`), `GET /security/patrol/reports/handovers?from&to` (`List<BanGiaoView>`).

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

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BanGiaoControllerTest {

    BanGiaoService service = mock(BanGiaoService.class);
    MockMvc mvc;
    static final UUID USER = UUID.randomUUID();
    static final LocalDate NGAY = LocalDate.of(2026, 10, 20);

    @BeforeEach
    void dung() {
        mvc = MockMvcBuilders.standaloneSetup(new BanGiaoController(service))
                .setControllerAdvice(new AccessExceptionHandler()).build();
    }

    @Test
    void giaoTra201VaTruyenGhiChu() throws Exception {
        UUID pc = UUID.randomUUID();
        mvc.perform(post("/security/patrol/me/assignments/{id}/handover", pc).header("X-User-Id", USER)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"ghiChu\":\"binh cot 3\"}"))
                .andExpect(status().isCreated());
        verify(service).giao(USER, pc, "binh cot 3");
    }

    @Test
    void ghiChuQuaDaiTra400() throws Exception {
        mvc.perform(post("/security/patrol/me/assignments/{id}/handover", UUID.randomUUID()).header("X-User-Id", USER)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"ghiChu\":\"" + "x".repeat(1001) + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void cuaToiVaNhan() throws Exception {
        when(service.cuaToi(USER)).thenReturn(new BanGiaoDto.CuaToi(List.of(), List.of()));
        mvc.perform(get("/security/patrol/me/handovers").header("X-User-Id", USER)).andExpect(status().isOk());
        UUID bg = UUID.randomUUID();
        mvc.perform(post("/security/patrol/me/handovers/{id}/receive", bg).header("X-User-Id", USER))
                .andExpect(status().isOk());
        verify(service).nhan(USER, bg);
    }

    @Test
    void baoCaoBanGiaoTheoVaiTro() throws Exception {
        mvc.perform(get("/security/patrol/reports/handovers").header("X-User-Id", USER).header("X-Roles", "MANAGER")
                        .param("from", "2026-10-20").param("to", "2026-10-20"))
                .andExpect(status().isOk());
        verify(service).danhSach(eq(NGAY), eq(NGAY), isNull());
        mvc.perform(get("/security/patrol/reports/handovers").header("X-User-Id", USER).header("X-Roles", "SECURITY")
                        .param("from", "2026-10-20").param("to", "2026-10-20"))
                .andExpect(status().isOk());
        verify(service).danhSach(NGAY, NGAY, USER);
    }
}
```

- [ ] **Step 2: Chạy, xác nhận fail**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service -Dtest=BanGiaoControllerTest`
Expected: FAIL — `cannot find symbol: class BanGiaoController`.

- [ ] **Step 3: Viết controller**

```java
package vn.edu.srp.access.patrol;

import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Ban giao ca. /me/** qua gateway chi SECURITY (luat /api/v1/access/** san co); /reports/handovers
 * la GET cho ADMIN, MANAGER, SECURITY (luat reports cua sprint 2) — pham vi theo X-Roles.
 */
@RestController
@RequestMapping("/security/patrol")
public class BanGiaoController {

    private final BanGiaoService service;

    BanGiaoController(BanGiaoService service) {
        this.service = service;
    }

    @PostMapping("/me/assignments/{id}/handover")
    @ResponseStatus(HttpStatus.CREATED)
    BanGiaoDto.BanGiaoView handover(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID id,
                                    @Valid @RequestBody BanGiaoDto.GiaoRequest req) {
        return service.giao(userId, id, req.ghiChu());
    }

    @GetMapping("/me/handovers")
    BanGiaoDto.CuaToi myHandovers(@RequestHeader("X-User-Id") UUID userId) {
        return service.cuaToi(userId);
    }

    @PostMapping("/me/handovers/{id}/receive")
    BanGiaoDto.BanGiaoView receive(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID id) {
        return service.nhan(userId, id);
    }

    @GetMapping("/reports/handovers")
    List<BanGiaoDto.BanGiaoView> report(@RequestHeader("X-User-Id") UUID userId, @RequestHeader("X-Roles") String roles,
                                        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.danhSach(from, to, PatrolReportController.chiCuaToi(userId, roles));
    }
}
```

- [ ] **Step 4: Chạy pass; chạy toàn bộ access-service**

Run: `TEST_DB_URL=jdbc:postgresql://localhost:55432/srp_tuantra_test JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service`
Expected: BUILD SUCCESS, 0 failure. `srp` vẫn `11`.

- [ ] **Step 5: Commit**

```bash
git add backend/access-service/src/main/java/vn/edu/srp/access/patrol/BanGiaoController.java \
        backend/access-service/src/test/java/vn/edu/srp/access/patrol/BanGiaoControllerTest.java
git commit -m "feat:[BE][Patrol] API ban giao ca va danh sach bien ban trong bao cao"
```

---

### Task 4: Frontend — API + hiển thị biên bản + khối bàn giao trong tab Tuần tra

**Files (trong `fe-tuan-tra`):**
- Modify: `src/api/patrol.ts`
- Create: `src/pages/patrol/BanGiaoChiTiet.tsx`
- Create: `src/pages/security/BanGiaoKhoi.tsx`
- Modify: `src/pages/security/TuanTraTab.tsx`

**Interfaces:**
- Consumes: backend Task 3; `AuthenticatedImage`; `ApiError`; `CaHienTai` (đã có, field `phanCong`, `dangTrongCa`).
- Produces: kiểu `VanDeBanGiao`, `SuCoBanGiao`, `NoiDungBanGiao`, `BanGiao`, `BanGiaoCuaToi`; `patrolHandoverApi.mine()`, `.handover(phanCongId, ghiChu)`, `.receive(id)`, `.report(from, to)`; component `BanGiaoChiTiet({ bg }: { bg: BanGiao })`, `BanGiaoKhoi({ ca, onDoi }: { ca: CaHienTai; onDoi: () => void })`.

- [ ] **Step 1: Thêm vào cuối `src/api/patrol.ts`**

```ts
export interface VanDeBanGiao { diem: string; ghiChu: string | null; anhUrl: string | null }
export interface SuCoBanGiao { id: string; tieuDe: string; mucDo: string; viTri: string; trangThai: string }
export interface NoiDungBanGiao { tongDiem: number; daKiemTra: number; vanDe: VanDeBanGiao[]; suCoMo: SuCoBanGiao[] }

/** Nguyên văn `BanGiaoDto.BanGiaoView`. `nhanCaTruc` null = không có ca sau; `nguoiNhan` null = chưa nhận. */
export interface BanGiao {
  id: string;
  phanCongGiaoId: string;
  ngay: string;
  caTruc: string;
  khuVuc: string;
  nguoiGiao: string;
  ghiChu: string | null;
  giaoLuc: string;
  nhanNgay: string | null;
  nhanCaTruc: string | null;
  nguoiNhan: string | null;
  nhanLuc: string | null;
  noiDung: NoiDungBanGiao;
}

export interface BanGiaoCuaToi { daGiao: BanGiao[]; choNhan: BanGiao[] }

export const patrolHandoverApi = {
  mine: () => apiFetch<BanGiaoCuaToi>(`${ME}/handovers`),
  handover: (phanCongId: string, ghiChu: string | null) =>
    apiFetch<BanGiao>(`${ME}/assignments/${phanCongId}/handover`, { method: 'POST', body: { ghiChu } }),
  receive: (id: string) => apiFetch<BanGiao>(`${ME}/handovers/${id}/receive`, { method: 'POST' }),
  report: (from: string, to: string) => apiFetch<BanGiao[]>(`${R}/handovers?from=${from}&to=${to}`),
};
```

(`ME` và `R` là hằng đã khai báo ở sprint 2 trong cùng file.)

- [ ] **Step 2: Viết `src/pages/patrol/BanGiaoChiTiet.tsx`**

```tsx
import { AlertTriangle, ShieldAlert } from 'lucide-react';
import type { BanGiao } from '../../api/patrol';
import { AuthenticatedImage } from '../../components/AuthenticatedImage';

const gio = (iso: string | null) =>
  iso ? new Date(iso).toLocaleString('vi-VN', { hour: '2-digit', minute: '2-digit', day: '2-digit', month: '2-digit' }) : '';

/** Nội dung một biên bản bàn giao (chụp lại lúc giao). */
export function BanGiaoChiTiet({ bg }: { bg: BanGiao }) {
  const n = bg.noiDung;
  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '.6rem' }}>
      <div>
        <b>{bg.khuVuc}</b> · Ca {bg.caTruc} {bg.ngay} · Giao bởi <b>{bg.nguoiGiao}</b> lúc {gio(bg.giaoLuc)}
      </div>
      <div>Tuần tra: <b>{n.daKiemTra}/{n.tongDiem}</b> điểm đã kiểm tra</div>
      {bg.ghiChu && <div style={{ whiteSpace: 'pre-wrap' }}>Ghi chú: {bg.ghiChu}</div>}
      {n.vanDe.length > 0 && (
        <div>
          <div style={{ display: 'flex', alignItems: 'center', gap: '.35rem', color: 'var(--warning-color)' }}>
            <AlertTriangle className="w-4 h-4" /> {n.vanDe.length} điểm có vấn đề
          </div>
          {n.vanDe.map((v, i) => (
            <div key={i} style={{ display: 'flex', gap: '.6rem', alignItems: 'flex-start', marginTop: '.35rem' }}>
              {v.anhUrl && <AuthenticatedImage src={v.anhUrl} alt={`Ảnh ${v.diem}`} style={{ width: 80, height: 60, objectFit: 'cover', borderRadius: 4 }} />}
              <span><b>{v.diem}</b>{v.ghiChu ? ` — ${v.ghiChu}` : ''}</span>
            </div>
          ))}
        </div>
      )}
      {n.suCoMo.length > 0 && (
        <div>
          <div style={{ display: 'flex', alignItems: 'center', gap: '.35rem', color: 'var(--danger-color)' }}>
            <ShieldAlert className="w-4 h-4" /> {n.suCoMo.length} sự cố đang mở
          </div>
          {n.suCoMo.map(s => <div key={s.id} style={{ marginTop: '.25rem' }}>• {s.tieuDe} ({s.mucDo}) — {s.viTri}</div>)}
        </div>
      )}
      {n.vanDe.length === 0 && n.suCoMo.length === 0 && <div style={{ color: 'var(--text-muted)' }}>Không có vấn đề hay sự cố đang mở.</div>}
    </div>
  );
}
```

- [ ] **Step 3: Viết `src/pages/security/BanGiaoKhoi.tsx`**

```tsx
import { useCallback, useEffect, useState } from 'react';
import { ArrowRightLeft, CheckCircle2, Clock } from 'lucide-react';
import { patrolHandoverApi, type BanGiaoCuaToi, type CaHienTai } from '../../api/patrol';
import { ApiError } from '../../api/client';
import { BanGiaoChiTiet } from '../patrol/BanGiaoChiTiet';

const loiCua = (e: unknown) => (e instanceof ApiError ? e.detail : 'Không gọi được máy chủ');

/** Biên bản chờ mình nhận (đầu ca) và nút bàn giao ca của mình (cuối ca). */
export function BanGiaoKhoi({ ca, onDoi }: { ca: CaHienTai; onDoi: () => void }) {
  const [bg, setBg] = useState<BanGiaoCuaToi | null>(null);
  const [loi, setLoi] = useState<string | null>(null);
  const [moForm, setMoForm] = useState(false);
  const [ghiChu, setGhiChu] = useState('');
  const [dangGui, setDangGui] = useState(false);

  const tai = useCallback(async () => {
    try { setBg(await patrolHandoverApi.mine()); } catch (e) { setLoi(loiCua(e)); }
  }, []);
  useEffect(() => { void tai(); }, [tai]);

  const lam = async (viec: () => Promise<unknown>) => {
    setLoi(null); setDangGui(true);
    try { await viec(); await tai(); onDoi(); } catch (e) { setLoi(loiCua(e)); } finally { setDangGui(false); }
  };

  if (!bg) return null;
  const pc = ca.phanCong;
  const cuaCaNay = pc ? bg.daGiao.find(b => b.phanCongGiaoId === pc.id) : undefined;

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '.75rem' }}>
      {loi && <div className="badge badge-warning" style={{ display: 'block' }}>{loi}</div>}
      {bg.choNhan.map(b => (
        <div key={b.id} className="glass-panel" style={{ padding: '.85rem', border: '1px solid var(--warning-color)' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: '.4rem', marginBottom: '.5rem' }}>
            <ArrowRightLeft className="w-4 h-4" /> <b>Biên bản bàn giao chờ bạn nhận</b>
          </div>
          <BanGiaoChiTiet bg={b} />
          <button type="button" className="btn btn-primary" style={{ marginTop: '.6rem' }}
            disabled={dangGui || !ca.dangTrongCa} onClick={() => void lam(() => patrolHandoverApi.receive(b.id))}>
            <CheckCircle2 className="w-4 h-4" /> Đã nhận
          </button>
          {!ca.dangTrongCa && <small style={{ marginLeft: '.5rem', color: 'var(--text-muted)' }}>Xác nhận được khi vào ca.</small>}
        </div>
      ))}
      {pc && cuaCaNay && (
        <div className="glass-panel" style={{ padding: '.85rem' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: '.4rem' }}>
            {cuaCaNay.nguoiNhan
              ? <><CheckCircle2 className="w-4 h-4" style={{ color: 'var(--success-color)' }} /> Đã bàn giao — {cuaCaNay.nguoiNhan} đã nhận</>
              : <><Clock className="w-4 h-4" /> Đã bàn giao — {cuaCaNay.nhanCaTruc ? `chờ ca ${cuaCaNay.nhanCaTruc} nhận` : 'không có ca sau, chờ quản lý xem'}</>}
          </div>
        </div>
      )}
      {pc && !cuaCaNay && ca.dangTrongCa && (
        !moForm
          ? <button type="button" className="btn btn-secondary" style={{ alignSelf: 'flex-start' }} onClick={() => setMoForm(true)}>
              <ArrowRightLeft className="w-4 h-4" /> Bàn giao ca
            </button>
          : <div className="glass-panel" style={{ padding: '.85rem', display: 'flex', flexDirection: 'column', gap: '.5rem' }}>
              <b>Bàn giao ca</b>
              <small style={{ color: 'var(--text-muted)' }}>Biên bản tự gom tiến độ tuần tra ({ca.daKiemTra}/{ca.tongDiem} điểm), các điểm có vấn đề và sự cố đang mở.</small>
              <textarea className="form-input" rows={3} maxLength={1000} placeholder="Ghi chú cho ca sau (không bắt buộc)" value={ghiChu} onChange={e => setGhiChu(e.target.value)} />
              <div style={{ display: 'flex', gap: '.5rem' }}>
                <button type="button" className="btn btn-primary" disabled={dangGui}
                  onClick={() => void lam(async () => { await patrolHandoverApi.handover(pc.id, ghiChu.trim() || null); setMoForm(false); setGhiChu(''); })}>
                  {dangGui ? 'Đang gửi…' : 'Xác nhận bàn giao'}
                </button>
                <button type="button" className="btn btn-secondary" onClick={() => setMoForm(false)}>Hủy</button>
              </div>
            </div>
      )}
    </div>
  );
}
```

- [ ] **Step 4: Gắn vào `TuanTraTab.tsx`** — thêm import `import { BanGiaoKhoi } from './BanGiaoKhoi';` và đặt `<BanGiaoKhoi ca={ca} onDoi={() => void tai()} />` ngay SAU dòng hiển thị lỗi `{loi && <div className="badge badge-warning" ...>}` đầu tiên trong `return` chính (component đã có `ca` khác null ở nhánh này và hàm `tai`).

- [ ] **Step 5: Kiểm kiểu + build**

Run: `npx tsc -b && npx vite build`. Expected: không `error TS`.

- [ ] **Step 6: Commit**

```bash
git add src/api/patrol.ts src/pages/patrol/BanGiaoChiTiet.tsx src/pages/security/BanGiaoKhoi.tsx src/pages/security/TuanTraTab.tsx
git commit -m "feat:[FE][Patrol] Ban giao ca trong tab tuan tra: bien ban cho nhan va nut ban giao"
```

---

### Task 5: Frontend — danh sách biên bản trong trang báo cáo

**Files (trong `fe-tuan-tra`):**
- Create: `src/pages/patrol/BanGiaoPanel.tsx`
- Modify: `src/pages/patrol/PatrolReportsPage.tsx`

**Interfaces:**
- Consumes: `patrolHandoverApi.report`, `BanGiao`, `BanGiaoChiTiet` (Task 4), `tuan.ts` (`dauTuan`, `congNgay`, `isoNgay`).

- [ ] **Step 1: Viết `BanGiaoPanel.tsx`**

```tsx
import { useCallback, useEffect, useState } from 'react';
import { ChevronDown, ChevronRight, Search } from 'lucide-react';
import { patrolHandoverApi, type BanGiao } from '../../api/patrol';
import { ApiError } from '../../api/client';
import { BanGiaoChiTiet } from './BanGiaoChiTiet';
import { congNgay, dauTuan, isoNgay } from './tuan';

const loiCua = (e: unknown) => (e instanceof ApiError ? e.detail : 'Không gọi được máy chủ');
const gio = (iso: string | null) =>
  iso ? new Date(iso).toLocaleString('vi-VN', { hour: '2-digit', minute: '2-digit', day: '2-digit', month: '2-digit' }) : '';

/** Biên bản bàn giao trong khoảng ngày: ai giao, ai nhận, còn chờ không. */
export function BanGiaoPanel() {
  const dau = dauTuan(new Date());
  const [from, setFrom] = useState(isoNgay(dau));
  const [to, setTo] = useState(isoNgay(congNgay(dau, 6)));
  const [ds, setDs] = useState<BanGiao[] | null>(null);
  const [mo, setMo] = useState<string | null>(null);
  const [loi, setLoi] = useState<string | null>(null);

  const xem = useCallback(async (f: string, t: string) => {
    setLoi(null);
    try { setDs(await patrolHandoverApi.report(f, t)); } catch (e) { setLoi(loiCua(e)); }
  }, []);
  // Chỉ tải lần đầu; sau đó người dùng bấm "Xem".
  // eslint-disable-next-line react-hooks/exhaustive-deps
  useEffect(() => { void xem(from, to); }, []);

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '.75rem' }}>
      <form style={{ display: 'flex', gap: '.5rem', flexWrap: 'wrap', alignItems: 'center' }} onSubmit={e => { e.preventDefault(); void xem(from, to); }}>
        <label>Từ <input className="form-input" type="date" value={from} onChange={e => setFrom(e.target.value)} required /></label>
        <label>Đến <input className="form-input" type="date" value={to} onChange={e => setTo(e.target.value)} required /></label>
        <button className="btn btn-secondary" type="submit"><Search className="w-4 h-4" /> Xem</button>
      </form>
      {loi && <div className="badge badge-warning" style={{ display: 'block' }}>{loi}</div>}
      {ds && ds.length === 0 && <p style={{ color: 'var(--text-muted)' }}>Không có biên bản bàn giao nào trong khoảng này.</p>}
      {ds && ds.length > 0 && (
        <div className="table-container"><table>
          <thead><tr><th /><th>Ngày</th><th>Ca</th><th>Khu vực</th><th>Người giao</th><th>Giờ giao</th><th>Trạng thái</th></tr></thead>
          <tbody>{ds.flatMap(b => [
            <tr key={b.id} style={{ cursor: 'pointer' }} onClick={() => setMo(mo === b.id ? null : b.id)}>
              <td>{mo === b.id ? <ChevronDown className="w-4 h-4" /> : <ChevronRight className="w-4 h-4" />}</td>
              <td>{b.ngay}</td><td>{b.caTruc}</td><td>{b.khuVuc}</td><td>{b.nguoiGiao}</td><td>{gio(b.giaoLuc)}</td>
              <td>{b.nguoiNhan
                ? <span className="badge badge-success">{b.nguoiNhan} nhận {gio(b.nhanLuc)}</span>
                : <span className="badge badge-warning">{b.nhanCaTruc ? `Chờ ca ${b.nhanCaTruc} nhận` : 'Không có ca sau'}</span>}</td>
            </tr>,
            mo === b.id && <tr key={`${b.id}-ct`}><td /><td colSpan={6}><BanGiaoChiTiet bg={b} /></td></tr>,
          ])}</tbody>
        </table></div>
      )}
    </div>
  );
}
```

- [ ] **Step 2: Gắn vào `PatrolReportsPage.tsx`** — thêm import `import { BanGiaoPanel } from './BanGiaoPanel';` và ngay sau `<section ...><BaoCaoPanel coLoc /></section>` thêm:

```tsx
      <h2 style={{ fontSize: '1.1rem' }}>Biên bản bàn giao ca</h2>
      <section className="glass-panel" style={{ padding: '1.25rem' }}><BanGiaoPanel /></section>
```

- [ ] **Step 3: Kiểm kiểu + build**

Run: `npx tsc -b && npx vite build`. Expected: không `error TS`.

- [ ] **Step 4: Commit**

```bash
git add src/pages/patrol/BanGiaoPanel.tsx src/pages/patrol/PatrolReportsPage.tsx
git commit -m "feat:[FE][Patrol] Danh sach bien ban ban giao trong trang bao cao"
```

---

### Task 6: Kiểm chứng đầu-cuối

Worktree đã có `.claude/skills/run-smart-apartment-platform` (có `CLICK_TEXT`), `.env`, symlink `frontend`.

- [ ] **Step 1: Dừng bộ chính, chạy access-service của worktree trên DB nháp, dựng phần còn lại** — y hệt sprint 2 Task 12 Step 1. Expected `SMOKE PASS`; `srp` = 11, `srp_tuantra_test` = 14.

- [ ] **Step 2: Hai ca liền nhau cùng khu vực, `test.security` trực cả hai** (để vừa giao vừa nhận bằng một tài khoản — giao ở ca đang chạy, nhận ở ca sau đã vào khoảng dư 15'):

```bash
G=localhost:8080/api/v1/access/security/patrol; J='Content-Type: application/json'; p(){ perl -e 'select undef,undef,undef,0.3'; }
login(){ curl -s -X POST localhost:8080/api/v1/identity/auth/login -H "$J" -d "{\"username\":\"$1\",\"password\":\"$2\"}" | jq -r .accessToken; }
A="Authorization: Bearer $(login admin admin123)"; p
BD=$(date -v-2H +%H:%M); GIUA=$(date -v+10M +%H:%M); KT=$(date -v+4H +%H:%M)
KV=$(curl -s -X POST $G/admin/zones -H "$A" -H "$J" -d '{"ten":"Khu ban giao E2E"}' | jq -r .id); p
curl -s -X POST $G/admin/zones/$KV/checkpoints -H "$A" -H "$J" -d '{"ten":"Cua cuon","thuTu":0}' >/dev/null; p
C1=$(curl -s -X POST $G/admin/shifts -H "$A" -H "$J" -d "{\"ten\":\"BG1 $BD\",\"gioBatDau\":\"$BD\",\"gioKetThuc\":\"$GIUA\"}" | jq -r .id); p
C2=$(curl -s -X POST $G/admin/shifts -H "$A" -H "$J" -d "{\"ten\":\"BG2 $GIUA\",\"gioBatDau\":\"$GIUA\",\"gioKetThuc\":\"$KT\"}" | jq -r .id); p
BV=$(docker exec srp-postgres psql -U srp_admin -d srp -tAc "select id from identity.app_user where username='test.security'")
for C in $C1 $C2; do curl -s -X POST $G/admin/assignments -H "$A" -H "$J" -d "{\"ngay\":\"$(date +%F)\",\"caTrucId\":\"$C\",\"khuVucId\":\"$KV\",\"baoVeId\":\"$BV\",\"baoVeTen\":\"Test Bao Ve\"}" | jq -c '{caTrucTen}'; p; done
```

(Nếu giờ hiện tại làm `$BD`/`$GIUA`/`$KT` qua nửa đêm, chạy lại vào giờ khác.)

- [ ] **Step 3: Giao, xem chờ nhận, nhận, phân quyền**

```bash
S="Authorization: Bearer $(login test.security TestSrp@2026)"; p
PC1=$(curl -s "$G/me/assignments?from=$(date +%F)&to=$(date +%F)" -H "$S" | jq -r '.[] | select(.caTrucTen | startswith("BG1")) | .id'); p
curl -s -X POST $G/me/assignments/$PC1/handover -H "$S" -H "$J" -d '{"ghiChu":"cua cuon ket, da bao ky thuat"}' | jq -c '{nhanCaTruc, nguoiNhan, tong: .noiDung.tongDiem, suCo: (.noiDung.suCoMo|length)}'; p
curl -s -o /dev/null -w 'giao lan 2 -> %{http_code}\n' -X POST $G/me/assignments/$PC1/handover -H "$S" -H "$J" -d '{}'; p
BG=$(curl -s $G/me/handovers -H "$S" | tee /dev/stderr | jq -r '.choNhan[0].id'); echo; p
curl -s -X POST $G/me/handovers/$BG/receive -H "$S" | jq -c '{nguoiNhan, nhanLuc}'; p
curl -s -o /dev/null -w 'nhan lan 2 -> %{http_code}\n' -X POST $G/me/handovers/$BG/receive -H "$S"; p
M="Authorization: Bearer $(login test.manager TestSrp@2026)"; T=$(date +%F); p
curl -s "$G/reports/handovers?from=$T&to=$T" -H "$M" | jq -c '.[] | {khuVuc, nguoiGiao, nguoiNhan}'; p
curl -s -o /dev/null -w 'manager vao /me/handovers -> %{http_code}\n' $G/me/handovers -H "$M"
```
Expected: giao trả `nhanCaTruc` = `BG2 ...`; giao lần 2 → `409`; `choNhan` có biên bản; nhận trả `nguoiNhan: "Test Bao Ve"`; nhận lần 2 → `409`; manager thấy biên bản với người nhận; manager vào `/me/handovers` → `403`.

- [ ] **Step 4: Chụp giao diện** — `SRP_USER=test.manager SRP_PASS=TestSrp@2026 node .claude/skills/run-smart-apartment-platform/ui.mjs /patrol-reports /tmp/srp-dev/shots/ban-giao.png` và `SRP_USER=test.security SRP_PASS=TestSrp@2026 node .claude/skills/run-smart-apartment-platform/ui.mjs /security/tuan-tra /tmp/srp-dev/shots/tuan-tra-ban-giao.png`; mở ảnh, xác nhận có bảng "Biên bản bàn giao ca" và trạng thái bàn giao trong tab.

- [ ] **Step 5: Trả lại bộ chạy chính** (như sprint 2 Task 12 Step 6) và **push** cả hai worktree sau khi `git status --porcelain` rỗng.
