# Cảnh báo tự động + WebSocket — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** access-service tự sinh cảnh báo (người lạ / xe chưa đăng ký / không đủ quyền) từ mọi `access_event` DENIED do hệ thống quyết định, và đẩy realtime qua WebSocket `/ws/realtime` tới SECURITY/MANAGER/ADMIN; bảo vệ xử lý cảnh báo ở tab mới.

**Architecture:** `AlertService.tuEvent(AccessEvent)` được gọi ngay sau mỗi lần ghi event ở 3 nguồn (quét mặt, quét mã khách, xác minh tay). Nó phân loại, gộp lặp trong 60s, ghi `security_alert` + outbox `security.alerts`, rồi phát Spring event `AlertChanged`. `AlertBroadcaster` (AFTER_COMMIT) publish JSON lên Redis `ws:broadcast`; mỗi instance subscribe và đẩy tới các WebSocket session qua `RealtimeHub`. FE mở một kết nối duy nhất trong `Layout`.

**Tech Stack:** Spring Boot 3.5.16 (Web, WebSocket thuần, Data JPA, Data Redis, Flyway, Postgres), JUnit 5 + Mockito + AssertJ; React 19 + TypeScript + Vite, oxlint.

**Spec:** `docs/superpowers/specs/2026-10-06-canh-bao-tu-dong-design.md`

## Global Constraints

- Nhánh: backend `feat/canh-bao-tu-dong`, frontend (repo riêng `frontend/`) `feat/fe-canh-bao-tu-dong`. Cả hai nối trên nhánh đơn hàng lát 3 — không rebase sang main.
- Commit message theo mẫu repo: `feat:[BE][Access] ...`, `feat:[FE][CanhBao] ...`, `test:...`. **Không** thêm `Co-Authored-By` hay "Generated with Claude Code".
- **Test DB:** mọi test của access-service chạy với `TEST_DB_URL=jdbc:postgresql://localhost:55432/srp_canhbao_test` (DB nháp, owner `access_user`, đã tạo). KHÔNG chạy test hay service của nhánh này lên DB `srp` dùng chung (V8 sẽ làm lệch Flyway các nhánh khác).
- Lệnh test chuẩn (từ `backend/`): `TEST_DB_URL=jdbc:postgresql://localhost:55432/srp_canhbao_test ./mvnw -q -pl access-service -am test -Dsurefire.failIfNoSpecifiedTests=false -Dtest=<TenTest>`; kết quả đọc ở `access-service/target/surefire-reports/*.txt`.
- Baseline trước khi làm: 128 test access-service xanh.
- Mã Java access-service viết comment **không dấu** (theo style file xung quanh); tên định danh tiếng Việt không dấu. Frontend comment có dấu.
- Hằng số chốt: loại `NGUOI_LA` / `XE_CHUA_DANG_KY` / `KHONG_DU_QUYEN`; mức `CAO` / `TRUNG_BINH`; trạng thái `MOI` / `DA_XU_LY` / `DA_CHUYEN_SU_CO`; cửa sổ gộp 60 giây; giữ cảnh báo 90 ngày; kênh Redis `ws:broadcast`; endpoint WS `/ws/realtime`; bản tin `canh-bao.moi`, `canh-bao.cap-nhat`; eventType outbox `alert.raised`, `alert.repeated`.
- Gateway KHÔNG sửa: `/api/v1/access/**` = SECURITY, `/ws/**` = ADMIN/MANAGER/SECURITY và đọc `?access_token` chỉ khi path bắt đầu `/ws/`.

## File Structure

Backend (`backend/access-service/src/main/java/vn/edu/srp/access/`):

| File | Trách nhiệm |
|---|---|
| `resources/db/migration/V8__canh_bao.sql` (Create) | Bảng `security_alert` + CHECK + index |
| `SecurityAlert.java` (Create) | Entity + chuyển trạng thái |
| `SecurityAlertRepository.java` (Create) | Tra gộp, danh sách, đếm, chốt có điều kiện, xóa cũ |
| `AlertClassifier.java` (Create) | Hàm thuần: `AccessEvent` → loại + mức |
| `dto/AlertResponse.java` (Create) | DTO trả FE / WS |
| `SecurityAlertEvent.java` (Create) | DomainEvent cho outbox `security.alerts` |
| `AlertChanged.java` (Create) | Spring event nội bộ `{type, data}` |
| `AlertService.java` (Create) | Nghiệp vụ cảnh báo + job dọn 90 ngày |
| `AlertController.java` (Create) | REST `/security/alerts/**` |
| `realtime/RealtimeHub.java` (Create) | Giữ session WS, gửi tới tất cả |
| `realtime/WebSocketConfig.java` (Create) | `@EnableWebSocket`, map `/ws/realtime` |
| `realtime/RealtimeRedisConfig.java` (Create) | Subscribe Redis `ws:broadcast` → hub |
| `realtime/AlertBroadcaster.java` (Create) | AFTER_COMMIT → Redis publish |
| `ScanService.java`, `FaceScanService.java`, `AccessSecurityService.java` (Modify) | Gọi `AlertService` sau khi ghi event |

Frontend (`frontend/src/`):

| File | Trách nhiệm |
|---|---|
| `api/alerts.ts` (Create) | Kiểu + gọi REST cảnh báo + nhãn |
| `realtime/realtime.ts` (Create) | Một kết nối WS dùng chung, tự nối lại |
| `realtime/useRealtime.ts` (Create) | Hook đăng ký handler theo `type` |
| `components/realtime/AlertToasts.tsx` (Create) | Toast cảnh báo mới cho 3 vai trò |
| `pages/security/CanhBaoTab.tsx` (Create) | Tab Cảnh báo của SECURITY |
| `components/Layout.tsx`, `components/useNavBadges.ts`, `App.tsx` (Modify) | Mở kết nối, toast, menu, badge, route |

---

### Task 1: Bảng `security_alert`, entity và repository

**Files:**
- Create: `backend/access-service/src/main/resources/db/migration/V8__canh_bao.sql`
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/SecurityAlert.java`
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/SecurityAlertRepository.java`
- Test: `backend/access-service/src/test/java/vn/edu/srp/access/SecurityAlertPersistenceTest.java`

**Interfaces:**
- Produces:
  - `SecurityAlert(String loai, String mucDo, AccessEvent e, Instant now)`; `void lapLai(Instant now)`; getters `getId() getLoai() getMucDo() getDinhDanh() getTenDoiTuong() getCanHo() getCong() getMoTa() getAccessEventId() getSoLan() getLanDau() getLanCuoi() getTrangThai() getIncidentId() getNguoiXuLy() getXuLyLuc() getGhiChu()`; hằng `MOI`, `DA_XU_LY`, `DA_CHUYEN_SU_CO`.
  - `SecurityAlertRepository`: `List<SecurityAlert> timDeGop(String loai, String dinhDanh, String cong, Instant tu)`; `List<SecurityAlert> findByTrangThaiOrderByLanCuoiDesc(String trangThai, Pageable p)`; `long countByTrangThai(String)`; `int chotTuMoi(UUID id, String trangThaiMoi, UUID nguoi, Instant luc, String ghiChu, UUID incidentId)`; `int xoaCuHon(Instant moc)`.

- [ ] **Step 1: Viết test persistence (fail vì chưa có bảng/entity)**

```java
package vn.edu.srp.access;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Chot bang security_alert (V8): CHECK, truy van gop 60 giay (ke ca cong null) va cap nhat
 * co dieu kien "chi tu MOI". Chay tren Postgres that, transaction cuon lai sau moi test.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class SecurityAlertPersistenceTest {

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

    @Autowired SecurityAlertRepository alerts;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void sach() { alerts.deleteAllInBatch(); }

    private static AccessEvent matLa(String gate) {
        return AccessEvent.faceScan(null, null, null, "IN", "DENIED", "khong nhan ra", 0.1f, gate, null);
    }

    @Test
    void luuVaDocLaiDuCot() {
        Instant now = Instant.now();
        AccessEvent e = matLa("CONG_CHINH");
        SecurityAlert a = alerts.saveAndFlush(new SecurityAlert("NGUOI_LA", "CAO", e, now));

        SecurityAlert doc = alerts.findById(a.getId()).orElseThrow();
        assertThat(doc.getDinhDanh()).isEqualTo("UNKNOWN");
        assertThat(doc.getCong()).isEqualTo("CONG_CHINH");
        assertThat(doc.getMoTa()).isEqualTo("khong nhan ra");
        assertThat(doc.getAccessEventId()).isEqualTo(e.getId());
        assertThat(doc.getSoLan()).isEqualTo(1);
        assertThat(doc.getTrangThai()).isEqualTo(SecurityAlert.MOI);
    }

    @Test
    void checkChanLoaiLa() {
        UUID id = UUID.randomUUID();
        assertThatThrownBy(() -> jdbc.update("""
                insert into access.security_alert (id, loai, muc_do, dinh_danh, mo_ta, access_event_id,
                  so_lan, lan_dau, lan_cuoi, trang_thai)
                values (?, 'BAY_BA', 'CAO', 'x', 'x', ?, 1, now(), now(), 'MOI')""", id, id))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void timDeGopTheoCuaSoVaCongNull() {
        Instant now = Instant.now();
        alerts.saveAndFlush(new SecurityAlert("NGUOI_LA", "CAO", matLa(null), now.minusSeconds(30)));
        alerts.saveAndFlush(new SecurityAlert("NGUOI_LA", "CAO", matLa("CONG_PHU"), now.minusSeconds(90)));

        assertThat(alerts.timDeGop("NGUOI_LA", "UNKNOWN", null, now.minusSeconds(60))).hasSize(1);
        // Ngoai cua so 60s thi khong gop.
        assertThat(alerts.timDeGop("NGUOI_LA", "UNKNOWN", "CONG_PHU", now.minusSeconds(60))).isEmpty();
        // Khac cong thi khong gop.
        assertThat(alerts.timDeGop("NGUOI_LA", "UNKNOWN", "CONG_CHINH", now.minusSeconds(60))).isEmpty();
    }

    @Test
    void timDeGopBoQuaCanhBaoDaXuLy() {
        Instant now = Instant.now();
        SecurityAlert a = alerts.saveAndFlush(new SecurityAlert("NGUOI_LA", "CAO", matLa("G"), now));
        alerts.chotTuMoi(a.getId(), SecurityAlert.DA_XU_LY, UUID.randomUUID(), now, null, null);

        assertThat(alerts.timDeGop("NGUOI_LA", "UNKNOWN", "G", now.minusSeconds(60))).isEmpty();
    }

    @Test
    void chotTuMoiChiThanhCongMotLan() {
        Instant now = Instant.now();
        SecurityAlert a = alerts.saveAndFlush(new SecurityAlert("NGUOI_LA", "CAO", matLa("G"), now));
        UUID nguoi = UUID.randomUUID();

        assertThat(alerts.chotTuMoi(a.getId(), SecurityAlert.DA_XU_LY, nguoi, now, "da kiem", null)).isEqualTo(1);
        assertThat(alerts.chotTuMoi(a.getId(), SecurityAlert.DA_XU_LY, nguoi, now, "lan 2", null)).isEqualTo(0);

        SecurityAlert doc = alerts.findById(a.getId()).orElseThrow();
        assertThat(doc.getTrangThai()).isEqualTo(SecurityAlert.DA_XU_LY);
        assertThat(doc.getGhiChu()).isEqualTo("da kiem");
        assertThat(doc.getNguoiXuLy()).isEqualTo(nguoi);
    }

    @Test
    void danhSachVaDemTheoTrangThai() {
        Instant now = Instant.now();
        alerts.saveAndFlush(new SecurityAlert("NGUOI_LA", "CAO", matLa("A"), now.minusSeconds(10)));
        alerts.saveAndFlush(new SecurityAlert("NGUOI_LA", "CAO", matLa("B"), now));

        assertThat(alerts.countByTrangThai(SecurityAlert.MOI)).isEqualTo(2);
        assertThat(alerts.findByTrangThaiOrderByLanCuoiDesc(SecurityAlert.MOI, PageRequest.of(0, 50)))
                .extracting(SecurityAlert::getCong).containsExactly("B", "A");
    }

    @Test
    void xoaCuHonChiXoaDongQuaHan() {
        Instant now = Instant.now();
        alerts.saveAndFlush(new SecurityAlert("NGUOI_LA", "CAO", matLa("A"), now.minusSeconds(100 * 86400L)));
        alerts.saveAndFlush(new SecurityAlert("NGUOI_LA", "CAO", matLa("B"), now));

        assertThat(alerts.xoaCuHon(now.minusSeconds(90 * 86400L))).isEqualTo(1);
        assertThat(alerts.findAll()).extracting(SecurityAlert::getCong).containsExactly("B");
    }
}
```

- [ ] **Step 2: Chạy test — phải FAIL** (`-Dtest=SecurityAlertPersistenceTest`): lỗi biên dịch "cannot find symbol SecurityAlert".

- [ ] **Step 3: Viết migration `V8__canh_bao.sql`**

```sql
-- Canh bao tu dong (spec 2026-10-06): may sinh tu access_event DENIED do he thong quyet dinh.
-- KHONG co FK toi access_event: nhat ky ra vao bi xoa sau 30 ngay, canh bao giu 90 ngay.
CREATE TABLE security_alert (
    id               UUID PRIMARY KEY,
    loai             VARCHAR(30)  NOT NULL,
    muc_do           VARCHAR(20)  NOT NULL,
    dinh_danh        VARCHAR(120) NOT NULL,
    ten_doi_tuong    VARCHAR(150),
    can_ho           VARCHAR(50),
    cong             VARCHAR(50),
    mo_ta            TEXT         NOT NULL,
    access_event_id  UUID         NOT NULL,
    so_lan           INT          NOT NULL DEFAULT 1,
    lan_dau          TIMESTAMPTZ  NOT NULL,
    lan_cuoi         TIMESTAMPTZ  NOT NULL,
    trang_thai       VARCHAR(20)  NOT NULL,
    incident_id      UUID,
    nguoi_xu_ly      UUID,
    xu_ly_luc        TIMESTAMPTZ,
    ghi_chu          VARCHAR(500),
    CONSTRAINT security_alert_loai CHECK (loai IN ('NGUOI_LA', 'XE_CHUA_DANG_KY', 'KHONG_DU_QUYEN')),
    CONSTRAINT security_alert_muc_do CHECK (muc_do IN ('CAO', 'TRUNG_BINH')),
    CONSTRAINT security_alert_trang_thai CHECK (trang_thai IN ('MOI', 'DA_XU_LY', 'DA_CHUYEN_SU_CO')),
    CONSTRAINT security_alert_so_lan CHECK (so_lan >= 1)
);

CREATE INDEX idx_security_alert_trang_thai ON security_alert (trang_thai, lan_cuoi DESC);
CREATE INDEX idx_security_alert_gop ON security_alert (loai, dinh_danh, cong, lan_cuoi DESC);
```

- [ ] **Step 4: Viết entity `SecurityAlert.java`**

```java
package vn.edu.srp.access;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Canh bao do may sinh khi he thong tu choi o cong (bang security_alert — V8).
 *
 * <p>Khac {@link SecurityIncident}: su co do bao ve tu ghi va dieu tra; canh bao thi nhieu,
 * lap lai va chi can "da xu ly" hoac "chuyen thanh su co". Lap lai trong 60 giay duoc gop
 * vao mot dong bang {@link #lapLai} thay vi tao dong moi.
 */
@Entity
@Table(name = "security_alert")
public class SecurityAlert {

    public static final String MOI = "MOI";
    public static final String DA_XU_LY = "DA_XU_LY";
    public static final String DA_CHUYEN_SU_CO = "DA_CHUYEN_SU_CO";

    @Id private UUID id;
    @Column(nullable = false) private String loai;
    @Column(name = "muc_do", nullable = false) private String mucDo;
    @Column(name = "dinh_danh", nullable = false) private String dinhDanh;
    @Column(name = "ten_doi_tuong") private String tenDoiTuong;
    @Column(name = "can_ho") private String canHo;
    @Column(name = "cong") private String cong;
    @Column(name = "mo_ta", nullable = false, columnDefinition = "TEXT") private String moTa;
    @Column(name = "access_event_id", nullable = false) private UUID accessEventId;
    @Column(name = "so_lan", nullable = false) private int soLan;
    @Column(name = "lan_dau", nullable = false) private Instant lanDau;
    @Column(name = "lan_cuoi", nullable = false) private Instant lanCuoi;
    @Column(name = "trang_thai", nullable = false) private String trangThai;
    @Column(name = "incident_id") private UUID incidentId;
    @Column(name = "nguoi_xu_ly") private UUID nguoiXuLy;
    @Column(name = "xu_ly_luc") private Instant xuLyLuc;
    @Column(name = "ghi_chu") private String ghiChu;

    protected SecurityAlert() { }

    public SecurityAlert(String loai, String mucDo, AccessEvent e, Instant now) {
        this.id = UUID.randomUUID();
        this.loai = loai;
        this.mucDo = mucDo;
        this.dinhDanh = e.getIdentifier();
        this.tenDoiTuong = e.getSubjectName();
        this.canHo = e.getApartmentCode();
        this.cong = e.getGate();
        // mo_ta NOT NULL; event tu choi gan nhu luon co ly do, nhung khong de mot dong thieu
        // ly do lam vo ca luong canh bao.
        this.moTa = e.getNote() == null || e.getNote().isBlank() ? "Bi tu choi tai cong" : e.getNote();
        this.accessEventId = e.getId();
        this.soLan = 1;
        this.lanDau = now;
        this.lanCuoi = now;
        this.trangThai = MOI;
    }

    /** Cung doi tuong, cung cong, con MOI va trong 60 giay: tang dem thay vi tao dong moi. */
    public void lapLai(Instant now) {
        this.soLan += 1;
        this.lanCuoi = now;
    }

    public UUID getId() { return id; }
    public String getLoai() { return loai; }
    public String getMucDo() { return mucDo; }
    public String getDinhDanh() { return dinhDanh; }
    public String getTenDoiTuong() { return tenDoiTuong; }
    public String getCanHo() { return canHo; }
    public String getCong() { return cong; }
    public String getMoTa() { return moTa; }
    public UUID getAccessEventId() { return accessEventId; }
    public int getSoLan() { return soLan; }
    public Instant getLanDau() { return lanDau; }
    public Instant getLanCuoi() { return lanCuoi; }
    public String getTrangThai() { return trangThai; }
    public UUID getIncidentId() { return incidentId; }
    public UUID getNguoiXuLy() { return nguoiXuLy; }
    public Instant getXuLyLuc() { return xuLyLuc; }
    public String getGhiChu() { return ghiChu; }
}
```

- [ ] **Step 5: Viết `SecurityAlertRepository.java`**

```java
package vn.edu.srp.access;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

interface SecurityAlertRepository extends JpaRepository<SecurityAlert, UUID> {

    /**
     * Ung vien de gop: cung loai + dinh danh + cong (null khop null), con MOI, lan_cuoi trong
     * cua so. JPQL chu khong native: native khong an default_schema cua Hibernate trong test.
     */
    @Query("""
            select a from SecurityAlert a
            where a.loai = :loai and a.dinhDanh = :dinhDanh
              and ((:cong is null and a.cong is null) or a.cong = :cong)
              and a.trangThai = 'MOI' and a.lanCuoi >= :tu
            order by a.lanCuoi desc""")
    List<SecurityAlert> timDeGop(@Param("loai") String loai, @Param("dinhDanh") String dinhDanh,
                                 @Param("cong") String cong, @Param("tu") Instant tu);

    List<SecurityAlert> findByTrangThaiOrderByLanCuoiDesc(String trangThai, Pageable pageable);

    long countByTrangThai(String trangThai);

    /**
     * Chot canh bao CHI KHI con MOI. Hai bao ve bam cung luc thi dung mot nguoi duoc 1, nguoi
     * kia duoc 0 — service doi 0 thanh 409. clearAutomatically de lan doc sau thay gia tri moi.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update SecurityAlert a set a.trangThai = :trangThaiMoi, a.nguoiXuLy = :nguoi,
              a.xuLyLuc = :luc, a.ghiChu = :ghiChu, a.incidentId = :incidentId
            where a.id = :id and a.trangThai = 'MOI'""")
    int chotTuMoi(@Param("id") UUID id, @Param("trangThaiMoi") String trangThaiMoi,
                  @Param("nguoi") UUID nguoi, @Param("luc") Instant luc,
                  @Param("ghiChu") String ghiChu, @Param("incidentId") UUID incidentId);

    @Modifying
    @Query("delete from SecurityAlert a where a.lanCuoi < :moc")
    int xoaCuHon(@Param("moc") Instant moc);
}
```

- [ ] **Step 6: Chạy test — phải PASS 7/7** (`-Dtest=SecurityAlertPersistenceTest`). Nếu `timDeGop` lỗi kiểu tham số null trên Postgres (`could not determine data type of parameter`), đổi điều kiện thành `((cast(:cong as string) is null and a.cong is null) or a.cong = :cong)` rồi chạy lại.

- [ ] **Step 7: Commit**

```bash
git add backend/access-service/src/main/resources/db/migration/V8__canh_bao.sql \
  backend/access-service/src/main/java/vn/edu/srp/access/SecurityAlert.java \
  backend/access-service/src/main/java/vn/edu/srp/access/SecurityAlertRepository.java \
  backend/access-service/src/test/java/vn/edu/srp/access/SecurityAlertPersistenceTest.java
git commit -m "feat:[BE][Access] Bang security_alert cho canh bao tu dong (V8)"
```

---

### Task 2: `AlertClassifier`

**Files:**
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/AlertClassifier.java`
- Test: `backend/access-service/src/test/java/vn/edu/srp/access/AlertClassifierTest.java`

**Interfaces:**
- Consumes: `AccessEvent` factories `faceScan(...)`, `refuse(...)`, `allow(...)`, constructor 9 tham số; hằng package-private trong `AccessEvent`.
- Produces: `@Component AlertClassifier`; `record PhanLoai(String loai, String mucDo)`; `Optional<PhanLoai> phanLoai(AccessEvent e)`.

- [ ] **Step 1: Viết test**

```java
package vn.edu.srp.access;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Bang phan loai o spec 2026-10-06 muc 3, tung dong mot. */
class AlertClassifierTest {

    private final AlertClassifier classifier = new AlertClassifier();
    private static final UUID BAO_VE = UUID.randomUUID();

    @Test
    void choPhepThiKhongCanhBao() {
        AccessEvent e = AccessEvent.faceScan("r1", "A", "A1-101", "IN", "ALLOWED", null, 0.9f, "G", null);
        assertThat(classifier.phanLoai(e)).isEmpty();
    }

    @Test
    void matKhongNhanRaLaNguoiLaMucCao() {
        AccessEvent e = AccessEvent.faceScan(null, null, null, "IN", "DENIED", "diem thap", 0.1f, "G", null);
        assertThat(classifier.phanLoai(e)).contains(new AlertClassifier.PhanLoai("NGUOI_LA", "CAO"));
    }

    @Test
    void matCuDanDaBietBiTuChoiLaKhongDuQuyen() {
        AccessEvent e = AccessEvent.faceScan("r1", "A", "A1-101", "IN", "DENIED", "het hieu luc", 0.9f, "G", null);
        assertThat(classifier.phanLoai(e)).contains(new AlertClassifier.PhanLoai("KHONG_DU_QUYEN", "TRUNG_BINH"));
    }

    @Test
    void baoVeTuBamTuChoiMatThiKhongCanhBao() {
        AccessEvent e = AccessEvent.faceScan("r1", "A", "A1-101", "IN", "DENIED",
                "bao ve tu choi sau khi doi chieu", 0.5f, "G", BAO_VE);
        assertThat(classifier.phanLoai(e)).isEmpty();
    }

    @Test
    void quetMaKhachBiTuChoiLaKhongDuQuyen() {
        AccessEvent e = AccessEvent.refuse("ABC", null, null, "IN", "G", BAO_VE, "khong tim thay ma");
        assertThat(classifier.phanLoai(e)).contains(new AlertClassifier.PhanLoai("KHONG_DU_QUYEN", "TRUNG_BINH"));
    }

    @Test
    void xacMinhBienSoTuChoiLaXeChuaDangKy() {
        AccessEvent e = new AccessEvent("VEHICLE", "Phuong tien chua xac minh", "51H-99999", null,
                "MANUAL", "IN", "DENIED", "Khong tim thay", BAO_VE);
        assertThat(classifier.phanLoai(e)).contains(new AlertClassifier.PhanLoai("XE_CHUA_DANG_KY", "TRUNG_BINH"));
    }

    @Test
    void xacMinhCccdTuChoiLaKhongDuQuyen() {
        AccessEvent e = new AccessEvent("RESIDENT", "Cu dan chua xac minh", "079123456789", null,
                "MANUAL", "IN", "DENIED", "Khong tim thay", BAO_VE);
        assertThat(classifier.phanLoai(e)).contains(new AlertClassifier.PhanLoai("KHONG_DU_QUYEN", "TRUNG_BINH"));
    }

    @Test
    void doiTuongKhacKhongCanhBao() {
        AccessEvent e = new AccessEvent("STAFF", "Nhan vien", "NV01", null,
                "MANUAL", "IN", "DENIED", "x", BAO_VE);
        assertThat(classifier.phanLoai(e)).isEmpty();
    }
}
```

- [ ] **Step 2: Chạy `-Dtest=AlertClassifierTest` — FAIL** (thiếu class).

- [ ] **Step 3: Viết `AlertClassifier.java`**

```java
package vn.edu.srp.access;

import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Event DENIED nao thanh canh bao, loai gi (spec 2026-10-06 muc 3). Ham thuan, khong cham DB.
 *
 * <p>Chi nhanh xac nhan khuon mat (/face/confirm) la BAO VE TU QUYET — event FACE_SCAN co
 * operator_id. Xac minh tay (/access-events/verify) cung co operator_id nhung DENIED o do
 * do he thong tra cuu ra, nen van canh bao.
 */
@Component
public class AlertClassifier {

    public record PhanLoai(String loai, String mucDo) { }

    static final PhanLoai NGUOI_LA = new PhanLoai("NGUOI_LA", "CAO");
    static final PhanLoai XE_CHUA_DANG_KY = new PhanLoai("XE_CHUA_DANG_KY", "TRUNG_BINH");
    static final PhanLoai KHONG_DU_QUYEN = new PhanLoai("KHONG_DU_QUYEN", "TRUNG_BINH");

    public Optional<PhanLoai> phanLoai(AccessEvent e) {
        if (!AccessEvent.DECISION_DENIED.equals(e.getDecision())) return Optional.empty();

        if (AccessEvent.ACCESS_METHOD_FACE_SCAN.equals(e.getAccessMethod())) {
            if (e.getOperatorId() != null) return Optional.empty();
            return Optional.of(AccessEvent.IDENTIFIER_UNKNOWN.equals(e.getIdentifier()) ? NGUOI_LA : KHONG_DU_QUYEN);
        }
        if (AccessEvent.ACCESS_METHOD_GATE_SCAN.equals(e.getAccessMethod())) return Optional.of(KHONG_DU_QUYEN);
        if ("VEHICLE".equals(e.getSubjectType())) return Optional.of(XE_CHUA_DANG_KY);
        if ("RESIDENT".equals(e.getSubjectType())) return Optional.of(KHONG_DU_QUYEN);
        return Optional.empty();
    }
}
```

- [ ] **Step 4: Chạy `-Dtest=AlertClassifierTest` — PASS 8/8.**

- [ ] **Step 5: Commit**

```bash
git add backend/access-service/src/main/java/vn/edu/srp/access/AlertClassifier.java \
  backend/access-service/src/test/java/vn/edu/srp/access/AlertClassifierTest.java
git commit -m "feat:[BE][Access] Phan loai event tu choi thanh canh bao"
```

---

### Task 3: `AlertService` (ghi, gộp, outbox, xử lý, chuyển sự cố, dọn 90 ngày)

**Files:**
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/dto/AlertResponse.java`
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/SecurityAlertEvent.java`
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/AlertChanged.java`
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/AlertService.java`
- Test: `backend/access-service/src/test/java/vn/edu/srp/access/AlertServiceTest.java`

**Interfaces:**
- Consumes: Task 1 (`SecurityAlert`, `SecurityAlertRepository`), Task 2 (`AlertClassifier`), `SecurityIncidentRepository`, `SecurityIncident(title, incidentType, severity, location, description, reporterId)`, `vn.edu.srp.common.outbox.OutboxRecorder.record(DomainEvent)` (yêu cầu transaction đang mở), `AccessApiException(HttpStatus, String)`.
- Produces:
  - `record AlertResponse(UUID id, String loai, String mucDo, String dinhDanh, String tenDoiTuong, String canHo, String cong, String moTa, UUID accessEventId, int soLan, Instant lanDau, Instant lanCuoi, String trangThai, UUID incidentId, Instant xuLyLuc, String ghiChu)` + `static AlertResponse from(SecurityAlert a)`.
  - `record AlertChanged(String type, AlertResponse data)`; hằng `AlertChanged.MOI = "canh-bao.moi"`, `AlertChanged.CAP_NHAT = "canh-bao.cap-nhat"`.
  - `AlertService`: `Optional<AlertResponse> tuEvent(AccessEvent e)` (`@Transactional`), `void tuEventAnToan(AccessEvent e)` (không bao giờ ném), `List<AlertResponse> danhSach(String trangThai, int page, int size)`, `long demMoi()`, `AlertResponse xuLy(UUID id, String ghiChu, UUID nguoi)`, `AlertResponse chuyenSuCo(UUID id, String ghiChu, UUID nguoi)`, `int donCanhBaoQuaHan()`.

- [ ] **Step 1: Viết test (DataJpaTest, ghi lại Spring event bằng `@RecordApplicationEvents`)**

```java
package vn.edu.srp.access;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.util.ReflectionTestUtils;
import vn.edu.srp.access.dto.AlertResponse;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({AlertService.class, AlertClassifier.class, OutboxRecorder.class})
@ImportAutoConfiguration(JacksonAutoConfiguration.class)
@RecordApplicationEvents
class AlertServiceTest {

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

    @Autowired AlertService service;
    @Autowired SecurityAlertRepository alerts;
    @Autowired SecurityIncidentRepository incidents;
    @Autowired JdbcTemplate jdbc;
    @Autowired ApplicationEvents springEvents;

    private static final UUID BAO_VE = UUID.randomUUID();

    @BeforeEach
    void sach() {
        alerts.deleteAllInBatch();
        jdbc.update("delete from access.outbox where topic = 'security.alerts'");
    }

    private static AccessEvent matLa(String gate) {
        return AccessEvent.faceScan(null, null, null, "IN", "DENIED", "khong nhan ra", 0.1f, gate, null);
    }

    private int soOutbox(String eventType) {
        return jdbc.queryForObject("select count(*) from access.outbox where topic = 'security.alerts' and event_type = ?",
                Integer.class, eventType);
    }

    @Test
    void eventChoPhepKhongTaoGi() {
        AccessEvent ok = AccessEvent.faceScan("r1", "A", "A1-101", "IN", "ALLOWED", null, 0.9f, "G", null);
        assertThat(service.tuEvent(ok)).isEmpty();
        assertThat(alerts.count()).isZero();
        assertThat(springEvents.stream(AlertChanged.class)).isEmpty();
    }

    @Test
    void nguoiLaTaoCanhBaoGhiOutboxVaPhatSuKien() {
        AlertResponse r = service.tuEvent(matLa("CONG_CHINH")).orElseThrow();

        assertThat(r.loai()).isEqualTo("NGUOI_LA");
        assertThat(r.mucDo()).isEqualTo("CAO");
        assertThat(r.soLan()).isEqualTo(1);
        assertThat(alerts.count()).isEqualTo(1);
        assertThat(soOutbox("alert.raised")).isEqualTo(1);
        assertThat(springEvents.stream(AlertChanged.class))
                .singleElement().satisfies(e -> {
                    assertThat(e.type()).isEqualTo(AlertChanged.MOI);
                    assertThat(e.data().id()).isEqualTo(r.id());
                });
    }

    @Test
    void lapLaiTrong60GiayThiGopVaoMotDong() {
        AlertResponse dau = service.tuEvent(matLa("G")).orElseThrow();
        AlertResponse sau = service.tuEvent(matLa("G")).orElseThrow();

        assertThat(sau.id()).isEqualTo(dau.id());
        assertThat(sau.soLan()).isEqualTo(2);
        assertThat(alerts.count()).isEqualTo(1);
        assertThat(soOutbox("alert.repeated")).isEqualTo(1);
    }

    @Test
    void khacCongThiKhongGop() {
        service.tuEvent(matLa("G1"));
        service.tuEvent(matLa("G2"));
        assertThat(alerts.count()).isEqualTo(2);
    }

    @Test
    void xuLyChuyenMoiSangDaXuLyVaLanHaiBi409() {
        AlertResponse r = service.tuEvent(matLa("G")).orElseThrow();

        AlertResponse xong = service.xuLy(r.id(), "  da kiem tra camera  ", BAO_VE);
        assertThat(xong.trangThai()).isEqualTo(SecurityAlert.DA_XU_LY);
        assertThat(xong.ghiChu()).isEqualTo("da kiem tra camera");
        assertThat(springEvents.stream(AlertChanged.class)).extracting(AlertChanged::type)
                .containsExactly(AlertChanged.MOI, AlertChanged.CAP_NHAT);

        assertThatThrownBy(() -> service.xuLy(r.id(), null, BAO_VE))
                .isInstanceOf(AccessApiException.class)
                .satisfies(ex -> assertThat(((AccessApiException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void xuLyIdKhongCoThi404() {
        assertThatThrownBy(() -> service.xuLy(UUID.randomUUID(), null, BAO_VE))
                .isInstanceOf(AccessApiException.class)
                .satisfies(ex -> assertThat(((AccessApiException) ex).getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void chuyenSuCoTaoIncidentVaLienKet() {
        AlertResponse r = service.tuEvent(matLa("CONG_CHINH")).orElseThrow();

        AlertResponse xong = service.chuyenSuCo(r.id(), "nghi dot nhap", BAO_VE);

        assertThat(xong.trangThai()).isEqualTo(SecurityAlert.DA_CHUYEN_SU_CO);
        assertThat(xong.incidentId()).isNotNull();
        SecurityIncident inc = incidents.findById(xong.incidentId()).orElseThrow();
        assertThat(inc.getIncidentType()).isEqualTo("NGUOI_LA");
        assertThat(inc.getSeverity()).isEqualTo("HIGH");
        assertThat(inc.getLocation()).isEqualTo("CONG_CHINH");
        assertThat(inc.getDescription()).contains("khong nhan ra").contains("nghi dot nhap");
        assertThat(inc.getReporterId()).isEqualTo(BAO_VE);
    }

    @Test
    void chuyenSuCoKhiDaXuLyThi409VaKhongTaoIncident() {
        AlertResponse r = service.tuEvent(matLa("G")).orElseThrow();
        service.xuLy(r.id(), null, BAO_VE);
        long truoc = incidents.count();

        assertThatThrownBy(() -> service.chuyenSuCo(r.id(), null, BAO_VE))
                .isInstanceOf(AccessApiException.class);
        assertThat(incidents.count()).isEqualTo(truoc);
    }

    @Test
    void danhSachTrangThaiSaiThi400() {
        assertThatThrownBy(() -> service.danhSach("LUNG_TUNG", 0, 50))
                .isInstanceOf(AccessApiException.class)
                .satisfies(ex -> assertThat(((AccessApiException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void danhSachVaDemMoi() {
        service.tuEvent(matLa("G1"));
        service.tuEvent(matLa("G2"));
        assertThat(service.danhSach("MOI", 0, 50)).hasSize(2);
        assertThat(service.demMoi()).isEqualTo(2);
    }

    @Test
    void tuEventAnToanKhongNemKhiGhiHong() {
        // Ep loi bang dinh danh vuot 120 ky tu (dinh_danh VARCHAR(120)).
        AccessEvent hong = AccessEvent.faceScan("x".repeat(200), "A", null, "IN", "DENIED", "x", 0.9f, "G", null);
        assertThatCode(() -> service.tuEventAnToan(hong)).doesNotThrowAnyException();
    }

    @Test
    void donCanhBaoQuaHan90Ngay() {
        ReflectionTestUtils.setField(service, "soNgayGiu", 90);
        alerts.saveAndFlush(new SecurityAlert("NGUOI_LA", "CAO", matLa("A"), Instant.now().minusSeconds(91 * 86400L)));
        alerts.saveAndFlush(new SecurityAlert("NGUOI_LA", "CAO", matLa("B"), Instant.now()));

        assertThat(service.donCanhBaoQuaHan()).isEqualTo(1);
        assertThat(alerts.count()).isEqualTo(1);
    }
}
```

Ghi chú test `tuEventAnToanKhongNemKhiGhiHong`: event ở đây không được lưu nên cột `identifier` của `access_event` không vướng; `dinh_danh` VARCHAR(120) làm INSERT `security_alert` hỏng → `tuEventAnToan` phải nuốt. Vì test chạy trong transaction của `@DataJpaTest`, `TransactionTemplate` tham gia transaction đó và đánh dấu rollback-only; đây là test cuối cùng chạm DB trong method nên không ảnh hưởng assertion. Nếu Spring báo `UnexpectedRollbackException` khi kết thúc test, thêm `@Transactional(propagation = Propagation.NOT_SUPPORTED)` cho riêng method test này.

- [ ] **Step 2: Chạy `-Dtest=AlertServiceTest` — FAIL** (thiếu class).

- [ ] **Step 3: Viết `dto/AlertResponse.java`**

```java
package vn.edu.srp.access.dto;

import vn.edu.srp.access.SecurityAlert;

import java.time.Instant;
import java.util.UUID;

/** Mot canh bao tra cho FE va day qua WebSocket. Khong lo nguoi_xu_ly (UUID noi bo). */
public record AlertResponse(UUID id, String loai, String mucDo, String dinhDanh, String tenDoiTuong,
                            String canHo, String cong, String moTa, UUID accessEventId, int soLan,
                            Instant lanDau, Instant lanCuoi, String trangThai, UUID incidentId,
                            Instant xuLyLuc, String ghiChu) {

    public static AlertResponse from(SecurityAlert a) {
        return new AlertResponse(a.getId(), a.getLoai(), a.getMucDo(), a.getDinhDanh(), a.getTenDoiTuong(),
                a.getCanHo(), a.getCong(), a.getMoTa(), a.getAccessEventId(), a.getSoLan(),
                a.getLanDau(), a.getLanCuoi(), a.getTrangThai(), a.getIncidentId(),
                a.getXuLyLuc(), a.getGhiChu());
    }
}
```

- [ ] **Step 4: Viết `SecurityAlertEvent.java` và `AlertChanged.java`**

```java
package vn.edu.srp.access;

import vn.edu.srp.common.event.DomainEvent;
import vn.edu.srp.common.event.Topics;

import java.time.Instant;

/**
 * Canh bao len {@code security.alerts} qua outbox. Chua co consumer ngoai: la seam de tach
 * notification-service ve sau va de truy vet (kien truc muc 5.3, ADR-0010).
 */
public record SecurityAlertEvent(String aggregateId, String eventType, Summary data) implements DomainEvent {

    public static final String RAISED = "alert.raised";
    public static final String REPEATED = "alert.repeated";

    record Summary(String loai, String mucDo, String dinhDanh, String canHo, String cong,
                   int soLan, Instant lanCuoi) { }

    static SecurityAlertEvent of(SecurityAlert a, String eventType) {
        return new SecurityAlertEvent(a.getId().toString(), eventType, new Summary(a.getLoai(), a.getMucDo(),
                a.getDinhDanh(), a.getCanHo(), a.getCong(), a.getSoLan(), a.getLanCuoi()));
    }

    @Override
    public String topic() {
        return Topics.SECURITY_ALERTS;
    }
}
```

```java
package vn.edu.srp.access;

import vn.edu.srp.access.dto.AlertResponse;

/**
 * Spring event noi bo khi canh bao doi (moi / lap lai / da chot). AlertBroadcaster nghe sau
 * khi commit va day len WebSocket. {@code type} chinh la truong type cua ban tin WS.
 */
public record AlertChanged(String type, AlertResponse data) {
    public static final String MOI = "canh-bao.moi";
    public static final String CAP_NHAT = "canh-bao.cap-nhat";
}
```

- [ ] **Step 5: Viết `AlertService.java`**

```java
package vn.edu.srp.access;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import vn.edu.srp.access.dto.AlertResponse;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Canh bao tu dong (spec 2026-10-06). Moi nguon ghi access_event goi {@link #tuEvent} ngay
 * sau khi ghi; day la MOT diem moc duy nhat — phan bien so (C) cam vao cung cho nay.
 */
@Service
public class AlertService {

    private static final Logger log = LoggerFactory.getLogger(AlertService.class);
    static final long CUA_SO_GOP_GIAY = 60;
    private static final Set<String> TRANG_THAI = Set.of(SecurityAlert.MOI, SecurityAlert.DA_XU_LY,
            SecurityAlert.DA_CHUYEN_SU_CO);
    private static final Map<String, String> TIEU_DE = Map.of(
            "NGUOI_LA", "Nguoi la tai cong",
            "XE_CHUA_DANG_KY", "Xe chua dang ky",
            "KHONG_DU_QUYEN", "Khong du quyen truy cap");

    private final SecurityAlertRepository alerts;
    private final SecurityIncidentRepository incidents;
    private final AlertClassifier classifier;
    private final OutboxRecorder outbox;
    private final ApplicationEventPublisher publisher;
    private final TransactionTemplate tx;

    @Value("${access.alert-retention-days:90}")
    private int soNgayGiu;

    AlertService(SecurityAlertRepository alerts, SecurityIncidentRepository incidents, AlertClassifier classifier,
                 OutboxRecorder outbox, ApplicationEventPublisher publisher, PlatformTransactionManager txManager) {
        this.alerts = alerts;
        this.incidents = incidents;
        this.classifier = classifier;
        this.outbox = outbox;
        this.publisher = publisher;
        this.tx = new TransactionTemplate(txManager);
    }

    /**
     * Phan loai, gop hoac tao, ghi outbox, phat AlertChanged. Goi trong transaction cua nguoi
     * goi neu co (verify) — loi o day rollback ca event, giu dung bao dam outbox.
     */
    @Transactional
    public Optional<AlertResponse> tuEvent(AccessEvent e) {
        Optional<AlertClassifier.PhanLoai> pl = classifier.phanLoai(e);
        if (pl.isEmpty()) return Optional.empty();

        Instant now = Instant.now();
        Optional<SecurityAlert> cu = alerts.timDeGop(pl.get().loai(), e.getIdentifier(), e.getGate(),
                now.minusSeconds(CUA_SO_GOP_GIAY)).stream().findFirst();
        SecurityAlert a;
        String eventType;
        if (cu.isPresent()) {
            a = cu.get();
            a.lapLai(now);
            eventType = SecurityAlertEvent.REPEATED;
        } else {
            a = new SecurityAlert(pl.get().loai(), pl.get().mucDo(), e, now);
            eventType = SecurityAlertEvent.RAISED;
        }
        alerts.saveAndFlush(a);
        outbox.record(SecurityAlertEvent.of(a, eventType));
        AlertResponse dto = AlertResponse.from(a);
        publisher.publishEvent(new AlertChanged(AlertChanged.MOI, dto));
        return Optional.of(dto);
    }

    /**
     * Cho quet mat va quet ma khach: hai luong do ghi event NGOAI transaction. Quyet dinh
     * DENIED da nam trong access_event, kiosk khong duoc vo vi mot buoc phu — loi chi log.
     * Dung TransactionTemplate vi goi {@link #tuEvent} tu ben trong lop se bo qua proxy.
     */
    public void tuEventAnToan(AccessEvent e) {
        try {
            tx.executeWithoutResult(s -> tuEvent(e));
        } catch (RuntimeException ex) {
            log.error("Khong ghi duoc canh bao cho access_event {}: {}", e.getId(), ex.toString());
        }
    }

    @Transactional(readOnly = true)
    public List<AlertResponse> danhSach(String trangThai, int page, int size) {
        String tt = trangThai == null || trangThai.isBlank() ? SecurityAlert.MOI : trangThai.trim().toUpperCase();
        if (!TRANG_THAI.contains(tt)) throw new AccessApiException(HttpStatus.BAD_REQUEST, "trang thai canh bao khong hop le");
        int s = Math.min(Math.max(size, 1), 200);
        return alerts.findByTrangThaiOrderByLanCuoiDesc(tt, PageRequest.of(Math.max(page, 0), s))
                .stream().map(AlertResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public long demMoi() {
        return alerts.countByTrangThai(SecurityAlert.MOI);
    }

    @Transactional
    public AlertResponse xuLy(UUID id, String ghiChu, UUID nguoi) {
        timHoac404(id);
        if (alerts.chotTuMoi(id, SecurityAlert.DA_XU_LY, nguoi, Instant.now(), sach(ghiChu), null) == 0) {
            throw new AccessApiException(HttpStatus.CONFLICT, "canh bao da duoc xu ly");
        }
        return phatCapNhat(id);
    }

    @Transactional
    public AlertResponse chuyenSuCo(UUID id, String ghiChu, UUID nguoi) {
        SecurityAlert a = timHoac404(id);
        if (!SecurityAlert.MOI.equals(a.getTrangThai())) {
            throw new AccessApiException(HttpStatus.CONFLICT, "canh bao da duoc xu ly");
        }
        String gc = sach(ghiChu);
        String moTa = a.getMoTa() + " · dinh danh " + a.getDinhDanh() + " · lap " + a.getSoLan() + " lan"
                + (gc == null ? "" : " · " + gc);
        SecurityIncident inc = incidents.save(new SecurityIncident(TIEU_DE.get(a.getLoai()), a.getLoai(),
                "CAO".equals(a.getMucDo()) ? "HIGH" : "MEDIUM",
                a.getCong() == null ? "Khong ro" : a.getCong(), moTa, nguoi));
        // Thua cuoc dua voi nguoi bam "da xu ly" cung luc: nem 409, transaction rollback ca incident.
        if (alerts.chotTuMoi(id, SecurityAlert.DA_CHUYEN_SU_CO, nguoi, Instant.now(), gc, inc.getId()) == 0) {
            throw new AccessApiException(HttpStatus.CONFLICT, "canh bao da duoc xu ly");
        }
        return phatCapNhat(id);
    }

    /** 3h40 sang, sau don nhat ky ra vao (3h30). Gio Viet Nam, xem AccessRetentionService. */
    @Scheduled(cron = "0 40 3 * * *", zone = "Asia/Ho_Chi_Minh")
    @Transactional
    public int donCanhBaoQuaHan() {
        Instant moc = Instant.now().minus(soNgayGiu, ChronoUnit.DAYS);
        int soDong = alerts.xoaCuHon(moc);
        log.info("Don canh bao: xoa {} dong co lan_cuoi truoc {} (han luu tru {} ngay)", soDong, moc, soNgayGiu);
        return soDong;
    }

    private SecurityAlert timHoac404(UUID id) {
        return alerts.findById(id).orElseThrow(() -> new AccessApiException(HttpStatus.NOT_FOUND, "khong tim thay canh bao"));
    }

    private AlertResponse phatCapNhat(UUID id) {
        AlertResponse dto = AlertResponse.from(timHoac404(id));
        publisher.publishEvent(new AlertChanged(AlertChanged.CAP_NHAT, dto));
        return dto;
    }

    private static String sach(String s) {
        if (s == null || s.isBlank()) return null;
        String t = s.trim();
        return t.length() > 500 ? t.substring(0, 500) : t;
    }
}
```

- [ ] **Step 6: Chạy `-Dtest=AlertServiceTest` — PASS 12/12.** Nếu `@ImportAutoConfiguration(JacksonAutoConfiguration.class)` không đủ để có `ObjectMapper` cho `OutboxRecorder`, thay bằng một `@TestConfiguration` nội trong test khai báo `@Bean ObjectMapper objectMapper() { return new ObjectMapper().findAndRegisterModules(); }`.

- [ ] **Step 7: Commit**

```bash
git add backend/access-service/src/main/java/vn/edu/srp/access/dto/AlertResponse.java \
  backend/access-service/src/main/java/vn/edu/srp/access/SecurityAlertEvent.java \
  backend/access-service/src/main/java/vn/edu/srp/access/AlertChanged.java \
  backend/access-service/src/main/java/vn/edu/srp/access/AlertService.java \
  backend/access-service/src/test/java/vn/edu/srp/access/AlertServiceTest.java
git commit -m "feat:[BE][Access] AlertService: gop canh bao, outbox security.alerts, xu ly va chuyen su co"
```

---

### Task 4: Cắm vào 3 nguồn + REST `/security/alerts`

**Files:**
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/AlertController.java`
- Modify: `backend/access-service/src/main/java/vn/edu/srp/access/ScanService.java` (constructor + `refuseAndRecord`)
- Modify: `backend/access-service/src/main/java/vn/edu/srp/access/FaceScanService.java` (constructor + `ghiNeuChuaTrung`)
- Modify: `backend/access-service/src/main/java/vn/edu/srp/access/AccessSecurityService.java` (constructor + `verify`)
- Modify tests: `ScanServiceTest.java`, `GateInsidePersistenceTest.java`, `ScanConcurrencyTest.java` (thêm `@MockitoBean AlertService`), `FaceScanServiceTest.java` (constructor + test mới), `AccessSecurityServiceTest.java` (`@Mock AlertService` + test mới)
- Test: `backend/access-service/src/test/java/vn/edu/srp/access/AlertControllerTest.java`

**Interfaces:**
- Consumes: Task 3 `AlertService` (`tuEvent`, `tuEventAnToan`, `danhSach`, `demMoi`, `xuLy`, `chuyenSuCo`), `AlertResponse`.
- Produces: REST
  - `GET /security/alerts?trangThai=MOI&page=0&size=50` → `List<AlertResponse>`
  - `GET /security/alerts/dem-moi` → `{"soLuong": n}`
  - `PATCH /security/alerts/{id}/xu-ly` body `{"ghiChu": string|null}` + header `X-User-Id` → `AlertResponse`
  - `POST /security/alerts/{id}/chuyen-su-co` body `{"ghiChu": string|null}` + header `X-User-Id` → `AlertResponse`

- [ ] **Step 1: Viết test controller (WebMvcTest) — FAIL**

```java
package vn.edu.srp.access;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import vn.edu.srp.access.dto.AlertResponse;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AlertController.class)
class AlertControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean AlertService service;

    private static final UUID ID = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();

    private static AlertResponse mau(String trangThai) {
        Instant t = Instant.parse("2026-10-06T03:00:00Z");
        return new AlertResponse(ID, "NGUOI_LA", "CAO", "UNKNOWN", "KHONG XAC DINH", null, "CONG_CHINH",
                "khong nhan ra", UUID.randomUUID(), 2, t, t, trangThai, null, null, null);
    }

    @Test
    void danhSachMacDinhMoi() throws Exception {
        when(service.danhSach("MOI", 0, 50)).thenReturn(List.of(mau("MOI")));
        mvc.perform(get("/security/alerts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].loai").value("NGUOI_LA"))
                .andExpect(jsonPath("$[0].soLan").value(2));
    }

    @Test
    void demMoi() throws Exception {
        when(service.demMoi()).thenReturn(3L);
        mvc.perform(get("/security/alerts/dem-moi"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.soLuong").value(3));
    }

    @Test
    void xuLyTruyenGhiChuVaNguoiBam() throws Exception {
        when(service.xuLy(eq(ID), eq("da kiem"), eq(USER))).thenReturn(mau("DA_XU_LY"));
        mvc.perform(patch("/security/alerts/{id}/xu-ly", ID).header("X-User-Id", USER)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"ghiChu\":\"da kiem\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trangThai").value("DA_XU_LY"));
    }

    @Test
    void xuLyKhongBodyVanDuoc() throws Exception {
        when(service.xuLy(eq(ID), eq(null), eq(USER))).thenReturn(mau("DA_XU_LY"));
        mvc.perform(patch("/security/alerts/{id}/xu-ly", ID).header("X-User-Id", USER))
                .andExpect(status().isOk());
    }

    @Test
    void chuyenSuCoXungDotTra409() throws Exception {
        when(service.chuyenSuCo(eq(ID), eq(null), eq(USER)))
                .thenThrow(new AccessApiException(HttpStatus.CONFLICT, "canh bao da duoc xu ly"));
        mvc.perform(post("/security/alerts/{id}/chuyen-su-co", ID).header("X-User-Id", USER)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict());
    }
}
```

Chạy `-Dtest=AlertControllerTest` — FAIL (thiếu `AlertController`). Nếu `@WebMvcTest` kéo theo bean khác của ứng dụng gây lỗi khởi động (vd. `@EnableJpaRepositories` trên lớp Application), thêm `@MockitoBean` cho bean được báo thiếu hoặc chuyển sang `MockMvcBuilders.standaloneSetup(new AlertController(service)).setControllerAdvice(new AccessExceptionHandler()).build()` với `service = mock(AlertService.class)` — giữ nguyên các assertion.

- [ ] **Step 2: Viết `AlertController.java`**

```java
package vn.edu.srp.access;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.access.dto.AlertResponse;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Canh bao tu dong (spec 2026-10-06 muc 6). Gateway: /api/v1/access/** chi SECURITY. */
@RestController
@RequestMapping("/security/alerts")
public class AlertController {

    /** Body tuy chon cua hai lenh chot. */
    record GhiChuRequest(String ghiChu) { }

    private final AlertService service;

    AlertController(AlertService service) { this.service = service; }

    @GetMapping
    List<AlertResponse> danhSach(@RequestParam(defaultValue = "MOI") String trangThai,
                                 @RequestParam(defaultValue = "0") int page,
                                 @RequestParam(defaultValue = "50") int size) {
        return service.danhSach(trangThai, page, size);
    }

    @GetMapping("/dem-moi")
    Map<String, Long> demMoi() { return Map.of("soLuong", service.demMoi()); }

    @PatchMapping("/{id}/xu-ly")
    AlertResponse xuLy(@PathVariable UUID id, @RequestHeader("X-User-Id") UUID nguoi,
                       @RequestBody(required = false) GhiChuRequest body) {
        return service.xuLy(id, body == null ? null : body.ghiChu(), nguoi);
    }

    @PostMapping("/{id}/chuyen-su-co")
    AlertResponse chuyenSuCo(@PathVariable UUID id, @RequestHeader("X-User-Id") UUID nguoi,
                             @RequestBody(required = false) GhiChuRequest body) {
        return service.chuyenSuCo(id, body == null ? null : body.ghiChu(), nguoi);
    }
}
```

Chạy `-Dtest=AlertControllerTest` — PASS 5/5.

- [ ] **Step 3: Viết test cho 3 nguồn — FAIL**

Trong `FaceScanServiceTest.java`: thêm field `@Mock AlertService alerts;` cạnh `@Mock AccessEventRepository events;`, đổi dòng 52 thành `service = spy(new FaceScanService(events, 2000, alerts));`, thêm import tĩnh `org.mockito.ArgumentMatchers.argThat` (nếu chưa có), và thêm hai test vào khu "chong lap" (dùng các helper sẵn có `aiTraVe`, `mat`, `ANH`, `MA_CU_DAN`):

```java
    @Test
    void denied_tu_dong_goi_canh_bao_voi_dung_event_da_ghi() {
        when(events.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        aiTraVe(mat(null, 0.0, 0.99));

        service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        verify(alerts).tuEventAnToan(argThat(e -> "DENIED".equals(e.getDecision())
                && AccessEvent.IDENTIFIER_UNKNOWN.equals(e.getIdentifier())));
    }

    @Test
    void bao_ve_tu_choi_van_qua_canh_bao_classifier_tu_bo_qua() {
        when(events.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));
        String pendingId = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN").get(0).pendingId();

        service.xacNhan(UUID.fromString(pendingId), false, UUID.randomUUID());

        // Moi dong ghi deu qua tuEventAnToan; AlertClassifier moi la noi bo qua quyet dinh cua bao ve.
        verify(alerts).tuEventAnToan(argThat(e -> e.getOperatorId() != null && "DENIED".equals(e.getDecision())));
    }
```

`when`/`any`/`verify` đã được import trong file (file dùng `verify(events)...`, `any()`); nếu `when` chưa có thì thêm `import static org.mockito.Mockito.when;`.

Trong `AccessSecurityServiceTest.java`: thêm `@Mock AlertService alerts;` (để `@InjectMocks` truyền vào constructor mới), và test:

```java
    @Test
    void verifyBienSoTuChoiGoiCanhBaoTrongCungTransaction() {
        AccessSecurityService spyService = spy(service);
        doReturn(List.of()).when(spyService).vehicleLookup("51H-99999");
        when(events.save(any(AccessEvent.class))).thenAnswer(inv -> inv.getArgument(0));

        spyService.verify(new AccessDto.VerifyRequest("VEHICLE", "", "51H-99999", "", "MANUAL", "IN",
                "ALLOWED", ""), UUID.randomUUID());

        verify(alerts).tuEvent(argThat(e -> "DENIED".equals(e.getDecision()) && "VEHICLE".equals(e.getSubjectType())));
    }
```

Thứ tự tham số `VerifyRequest`: `subjectType, subjectName, identifier, apartmentCode, accessMethod, direction, decision, note` (khớp `VerifyAccessInput` ở FE); `vehicleLookup(String)` là `public` và `verifyVehicle` gọi chính nó (`AccessSecurityService.java:182`) nên stub qua spy được. Thêm import tĩnh `spy`, `doReturn`, `argThat` nếu file chưa có.

Trong `ScanServiceTest.java`, `GateInsidePersistenceTest.java`, `ScanConcurrencyTest.java`: thêm field

```java
    @org.springframework.test.context.bean.override.mockito.MockitoBean AlertService alerts;
```

và trong `ScanServiceTest.java` thêm test:

```java
    @Test
    void tuChoiGoiCanhBaoVoiEventDaLuu() {
        scanService.scan("KHONGCOMA", "IN", "CONG_CHINH", GUARD_ID);
        org.mockito.Mockito.verify(alerts).tuEventAnToan(org.mockito.ArgumentMatchers.argThat(e ->
                "DENIED".equals(e.getDecision()) && accessEvents.existsById(e.getId())));
    }
```

Chạy `-Dtest='FaceScanServiceTest,AccessSecurityServiceTest,ScanServiceTest'` — FAIL (constructor/không gọi).

- [ ] **Step 4: Sửa 3 nguồn**

`ScanService.java`:

```java
    private final VisitorReadRepository visitors;
    private final AccessEventRepository events;
    private final AlertService alerts;

    ScanService(VisitorReadRepository visitors, AccessEventRepository events, AlertService alerts) {
        this.visitors = visitors;
        this.events = events;
        this.alerts = alerts;
    }
```

và trong `refuseAndRecord`:

```java
        AccessEvent saved = events.saveAndFlush(AccessEvent.refuse(code, fullName, apartmentCode, direction, gate, guardId, reason));
        alerts.tuEventAnToan(saved);
        return ScanResult.refuse(reason, fullName, apartmentCode);
```

`FaceScanService.java` — thêm field `private final AlertService alerts;`, constructor:

```java
    FaceScanService(AccessEventRepository events,
                    @Value("${residence.lookup-timeout-ms:2000}") int residenceTimeoutMs,
                    AlertService alerts) {
        this.events = events;
        this.alerts = alerts;
        // ... giu nguyen phan tao residenceClient ...
```

và trong `ghiNeuChuaTrung`, giữ khối try/catch nhưng lấy event đã lưu, gọi cảnh báo SAU khối try (lỗi cảnh báo không được kích hoạt `khoiPhucDanhDau`):

```java
        AccessEvent saved;
        try {
            saved = events.saveAndFlush(AccessEvent.faceScan(ma,
                    hoSo == null ? null : hoSo.fullName(),
                    hoSo == null ? null : hoSo.apartmentCode(),
                    direction, decision, lyDo, diem, gate, operatorId));
        } catch (RuntimeException e) {
            khoiPhucDanhDau(ma, gate, direction, quyet.trangThaiCu());
            throw e;   // FAIL-CLOSED: kiosk phai thay loi, khong duoc nuot
        }
        // Sau khoi try: canh bao hong KHONG duoc coi la ghi nhat ky hong (tuEventAnToan khong nem).
        alerts.tuEventAnToan(saved);
```

(giữ nguyên comment "hoSo den tu bo dem..." bên trong try.) Nếu trong test `events.saveAndFlush` là mock trả `null`, `tuEventAnToan(null)` vẫn an toàn vì mock `alerts` — nhưng bản thật sẽ NPE trong log; thêm `if (saved != null)` là không cần ở mã thật (JPA không trả null), nên để test stub `saveAndFlush` trả về đối số: `when(events.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0))` nếu test mới cần.

`AccessSecurityService.java` — thêm field + constructor:

```java
    private final AlertService alerts;

    AccessSecurityService(AccessEventRepository events, SecurityIncidentRepository incidents,
                          SecurityCameraRepository cameras, AlertService alerts) {
        this.events = events;
        this.incidents = incidents;
        this.cameras = cameras;
        this.alerts = alerts;
    }
```

và cuối `verify`:

```java
        AccessEvent saved = events.save(new AccessEvent(subjectType, subjectName,
                request.identifier().trim(), apartmentCode, accessMethod, direction,
                decision, note, operatorId));
        // Cung transaction voi event (verify la @Transactional): loi canh bao rollback ca hai.
        alerts.tuEvent(saved);
        return eventDto(saved);
```

- [ ] **Step 5: Chạy toàn bộ test access-service** (bỏ `-Dtest`): PASS, tổng = 128 + 7 + 8 + 12 + 5 + test mới ở bước 3. Không test cũ nào đỏ.

- [ ] **Step 6: Commit**

```bash
git add backend/access-service/src
git commit -m "feat:[BE][Access] Sinh canh bao tu quet mat, quet ma khach, xac minh tay; API /security/alerts"
```

---

### Task 5: WebSocket `/ws/realtime` + Redis `ws:broadcast`

**Files:**
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/realtime/RealtimeHub.java`
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/realtime/WebSocketConfig.java`
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/realtime/RealtimeRedisConfig.java`
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/realtime/AlertBroadcaster.java`
- Test: `backend/access-service/src/test/java/vn/edu/srp/access/realtime/RealtimeHubTest.java`
- Test: `backend/access-service/src/test/java/vn/edu/srp/access/realtime/RealtimeIntegrationTest.java`

**Interfaces:**
- Consumes: `AlertChanged(type, data)` (Task 3), `AlertService.tuEvent` (Task 3).
- Produces: `RealtimeHub.guiTatCa(String json)`, `RealtimeHub.soKetNoi()`; hằng `RealtimeRedisConfig.KENH = "ws:broadcast"`; bản tin WS `{"type": "...", "data": {...AlertResponse}}`.

- [ ] **Step 1: Viết unit test hub — FAIL**

```java
package vn.edu.srp.access.realtime;

import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RealtimeHubTest {

    private static WebSocketSession phien(String id) {
        WebSocketSession s = mock(WebSocketSession.class);
        when(s.getId()).thenReturn(id);
        when(s.isOpen()).thenReturn(true);
        return s;
    }

    @Test
    void guiToiMoiPhienDangMo() throws Exception {
        RealtimeHub hub = new RealtimeHub();
        WebSocketSession a = phien("a"), b = phien("b");
        hub.afterConnectionEstablished(a);
        hub.afterConnectionEstablished(b);

        hub.guiTatCa("{\"type\":\"x\"}");

        verify(a).sendMessage(new TextMessage("{\"type\":\"x\"}"));
        verify(b).sendMessage(new TextMessage("{\"type\":\"x\"}"));
    }

    @Test
    void phienLoiBiBoRaKhongChanPhienKhac() throws Exception {
        RealtimeHub hub = new RealtimeHub();
        WebSocketSession hong = phien("hong"), tot = phien("tot");
        doThrow(new IOException("dut")).when(hong).sendMessage(any());
        hub.afterConnectionEstablished(hong);
        hub.afterConnectionEstablished(tot);

        hub.guiTatCa("{}");

        verify(tot).sendMessage(new TextMessage("{}"));
        assertThat(hub.soKetNoi()).isEqualTo(1);
    }

    @Test
    void dongPhienThiBoKhoiDanhSach() throws Exception {
        RealtimeHub hub = new RealtimeHub();
        WebSocketSession a = phien("a");
        hub.afterConnectionEstablished(a);
        hub.afterConnectionClosed(a, CloseStatus.NORMAL);
        assertThat(hub.soKetNoi()).isZero();
    }
}
```

Lưu ý: hub bọc session bằng `ConcurrentWebSocketSessionDecorator`; decorator gọi `sendMessage` của session gốc nên `verify` trên mock vẫn đúng.

- [ ] **Step 2: Viết `RealtimeHub.java`**

```java
package vn.edu.srp.access.realtime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Giu cac WebSocket session cua instance nay va phat mot ban tin toi tat ca.
 *
 * <p>Xac thuc da xong o gateway (/ws/** = ADMIN/MANAGER/SECURITY, token qua ?access_token).
 * Ca ba vai tro deu nhan canh bao nen khong loc theo vai tro o day. Client khong gui gi;
 * tin client gui len bi bo qua.
 *
 * <p>ConcurrentWebSocketSessionDecorator: gui dong thoi an toan, va mot client cham (qua 5s
 * hoac don qua 512KB) bi dong thay vi chan ca vong gui.
 */
@Component
public class RealtimeHub extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(RealtimeHub.class);
    private static final int GIOI_HAN_GUI_MS = 5_000;
    private static final int GIOI_HAN_BUFFER = 512 * 1024;

    private final Map<String, WebSocketSession> phien = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        phien.put(session.getId(), new ConcurrentWebSocketSessionDecorator(session, GIOI_HAN_GUI_MS, GIOI_HAN_BUFFER));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        phien.remove(session.getId());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        // Kenh mot chieu server -> client.
    }

    public void guiTatCa(String json) {
        TextMessage tin = new TextMessage(json);
        phien.forEach((id, s) -> {
            try {
                if (s.isOpen()) s.sendMessage(tin);
                else phien.remove(id);
            } catch (Exception e) {
                log.debug("Bo phien WS {}: {}", id, e.toString());
                phien.remove(id);
                try { s.close(CloseStatus.SESSION_NOT_RELIABLE); } catch (Exception ignored) { }
            }
        });
    }

    public int soKetNoi() { return phien.size(); }
}
```

Chạy `-Dtest=RealtimeHubTest` — PASS 3/3.

- [ ] **Step 3: Viết `WebSocketConfig.java`, `RealtimeRedisConfig.java`, `AlertBroadcaster.java`**

```java
package vn.edu.srp.access.realtime;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * /ws/realtime — KHONG dung /ws tron: gateway chi doc ?access_token khi path bat dau "/ws/"
 * (SecurityConfig.bearerTokenConverter), /ws tron se 401. Route access-ws khong StripPrefix.
 */
@Configuration
@EnableWebSocket
class WebSocketConfig implements WebSocketConfigurer {

    private final RealtimeHub hub;

    WebSocketConfig(RealtimeHub hub) { this.hub = hub; }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        // Cung origin qua nginx/Vite; token da duoc gateway xac thuc.
        registry.addHandler(hub, "/ws/realtime").setAllowedOriginPatterns("*");
    }
}
```

```java
package vn.edu.srp.access.realtime;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

import java.nio.charset.StandardCharsets;

/**
 * Fan-out qua Redis pub/sub (kien truc muc 5.1, 6.5): moi instance access-service subscribe
 * ws:broadcast va day xuong cac session CUA MINH. Mot instance cung di vong qua Redis — de
 * them instance khong phai sua ma.
 */
@Configuration
public class RealtimeRedisConfig {

    public static final String KENH = "ws:broadcast";

    @Bean
    RedisMessageListenerContainer wsBroadcastListener(RedisConnectionFactory cf, RealtimeHub hub) {
        RedisMessageListenerContainer c = new RedisMessageListenerContainer();
        c.setConnectionFactory(cf);
        c.addMessageListener((message, pattern) ->
                hub.guiTatCa(new String(message.getBody(), StandardCharsets.UTF_8)), new ChannelTopic(KENH));
        return c;
    }
}
```

```java
package vn.edu.srp.access.realtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import vn.edu.srp.access.AlertChanged;

import java.util.Map;

/**
 * Sau khi canh bao COMMIT thi publish len Redis. AFTER_COMMIT: khong bao gio day mot canh bao
 * ma transaction cua no roi rollback. Redis chet chi mat realtime (canh bao van trong DB,
 * FE tai lai khi noi lai) — log WARN, khong nem.
 */
@Component
class AlertBroadcaster {

    private static final Logger log = LoggerFactory.getLogger(AlertBroadcaster.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper json;

    AlertBroadcaster(StringRedisTemplate redis, ObjectMapper json) {
        this.redis = redis;
        this.json = json;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void phat(AlertChanged e) {
        try {
            redis.convertAndSend(RealtimeRedisConfig.KENH,
                    json.writeValueAsString(Map.of("type", e.type(), "data", e.data())));
        } catch (Exception ex) {
            log.warn("Khong day duoc canh bao {} len Redis: {}", e.data().id(), ex.toString());
        }
    }
}
```

- [ ] **Step 4: Viết test tích hợp — chạy và PASS**

```java
package vn.edu.srp.access.realtime;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import vn.edu.srp.access.AccessEvent;
import vn.edu.srp.access.AlertService;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Duong di that: tuEvent -> commit -> Redis ws:broadcast -> RealtimeHub -> client WebSocket.
 * Can Postgres (DB nhap TEST_DB_URL), Redis va Kafka cua docker-compose.infra.yml; thieu
 * Redis thi bo qua thay vi do.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RealtimeIntegrationTest {

    private static final String REDIS_HOST = System.getenv().getOrDefault("TEST_REDIS_HOST", "localhost");
    private static final int REDIS_PORT = Integer.parseInt(System.getenv().getOrDefault("TEST_REDIS_PORT", "56379"));

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv().getOrDefault("TEST_DB_URL", "jdbc:postgresql://localhost:55432/srp"));
        r.add("spring.datasource.username", () -> System.getenv().getOrDefault("TEST_DB_USER", "access_user"));
        r.add("spring.datasource.password", () -> System.getenv().getOrDefault("TEST_DB_PASSWORD", "access_dev"));
        r.add("spring.datasource.hikari.maximum-pool-size", () -> "5");
        r.add("spring.data.redis.host", () -> REDIS_HOST);
        r.add("spring.data.redis.port", () -> REDIS_PORT);
        r.add("spring.kafka.listener.auto-startup", () -> "false");
    }

    @BeforeAll
    static void canRedis() {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(REDIS_HOST, REDIS_PORT), 500);
        } catch (Exception e) {
            assumeTrue(false, "Khong co Redis o " + REDIS_HOST + ":" + REDIS_PORT);
        }
    }

    @LocalServerPort int port;
    @Autowired AlertService alerts;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate jdbc;

    @Test
    void canhBaoMoiDenDuocClientWebSocket() throws Exception {
        BlockingQueue<String> nhan = new LinkedBlockingQueue<>();
        WebSocketSession s = new StandardWebSocketClient().execute(new TextWebSocketHandler() {
            @Override
            protected void handleTextMessage(WebSocketSession session, TextMessage message) {
                nhan.add(message.getPayload());
            }
        }, "ws://localhost:" + port + "/ws/realtime").get(5, TimeUnit.SECONDS);
        try {
            // Gate rieng moi lan chay de khong gop vao canh bao cu trong DB nhap.
            String gate = "IT_" + System.nanoTime();
            var r = tx.execute(st -> alerts.tuEvent(AccessEvent.faceScan(null, null, null, "IN", "DENIED",
                    "khong nhan ra", 0.1f, gate, null))).orElseThrow();

            String tin = nhan.poll(5, TimeUnit.SECONDS);
            assertThat(tin).isNotNull().contains("\"type\":\"canh-bao.moi\"")
                    .contains("\"loai\":\"NGUOI_LA\"").contains(r.id().toString());

            jdbc.update("delete from access.security_alert where id = ?", r.id());
        } finally {
            s.close();
        }
    }
}
```

Nếu `TransactionTemplate` không có sẵn bean, khai báo `@Autowired PlatformTransactionManager tm;` và tạo `new TransactionTemplate(tm)` trong test. `AccessEvent.faceScan` phải là `public` (đã là public static) — test ở package khác nên cần đúng như vậy. Nếu context không lên vì Mongo/mail health, thêm `r.add("management.health.mongo.enabled", () -> "false")`.

Chạy `-Dtest='RealtimeHubTest,RealtimeIntegrationTest'` — PASS 4/4 (infra docker đang chạy).

- [ ] **Step 5: Chạy toàn bộ test access-service — PASS, không đỏ.**

- [ ] **Step 6: Commit**

```bash
git add backend/access-service/src
git commit -m "feat:[BE][Access] WebSocket /ws/realtime, fan-out canh bao qua Redis ws:broadcast"
```

---

### Task 6: FE — kết nối realtime dùng chung + toast cảnh báo

**Repo:** `frontend/` (nhánh `feat/fe-canh-bao-tu-dong`). Lệnh kiểm: `cd frontend && npm run build && npm run lint`.

**Files:**
- Create: `frontend/src/api/alerts.ts`
- Create: `frontend/src/realtime/realtime.ts`
- Create: `frontend/src/realtime/useRealtime.ts`
- Create: `frontend/src/components/realtime/AlertToasts.tsx`
- Modify: `frontend/src/components/Layout.tsx`

**Interfaces:**
- Produces:
  - `alertsApi.list(trangThai?)`, `.demMoi()`, `.xuLy(id, ghiChu)`, `.chuyenSuCo(id, ghiChu)`; `type SecurityAlert`, `ALERT_LABEL`.
  - `openRealtime(): () => void`; `subscribeRealtime(handler, onReconnect?): () => void`; `type RealtimeMessage = { type: string; data: unknown }`.
  - `useRealtime(type: string, handler: (data: unknown) => void, onReconnect?: () => void): void`.
  - `REALTIME_ALERT_NEW = 'canh-bao.moi'`, `REALTIME_ALERT_UPDATE = 'canh-bao.cap-nhat'`.

- [ ] **Step 1: `src/api/alerts.ts`**

```ts
import { apiFetch } from './client';

export type AlertType = 'NGUOI_LA' | 'XE_CHUA_DANG_KY' | 'KHONG_DU_QUYEN';
export type AlertStatus = 'MOI' | 'DA_XU_LY' | 'DA_CHUYEN_SU_CO';

/** Cảnh báo do máy sinh ở cổng (access-service, spec 2026-10-06). */
export interface SecurityAlert {
  id: string;
  loai: AlertType;
  mucDo: 'CAO' | 'TRUNG_BINH';
  dinhDanh: string;
  tenDoiTuong: string | null;
  canHo: string | null;
  cong: string | null;
  moTa: string;
  accessEventId: string;
  soLan: number;
  lanDau: string;
  lanCuoi: string;
  trangThai: AlertStatus;
  incidentId: string | null;
  xuLyLuc: string | null;
  ghiChu: string | null;
}

export const ALERT_LABEL: Record<AlertType, string> = {
  NGUOI_LA: 'Người lạ',
  XE_CHUA_DANG_KY: 'Xe chưa đăng ký',
  KHONG_DU_QUYEN: 'Không đủ quyền',
};

const ghiChuBody = (ghiChu: string) => ({ ghiChu: ghiChu.trim() || null });

export const alertsApi = {
  list: (trangThai: AlertStatus = 'MOI') =>
    apiFetch<SecurityAlert[]>(`/access/security/alerts?trangThai=${trangThai}`),
  demMoi: () => apiFetch<{ soLuong: number }>('/access/security/alerts/dem-moi'),
  xuLy: (id: string, ghiChu: string) =>
    apiFetch<SecurityAlert>(`/access/security/alerts/${id}/xu-ly`, { method: 'PATCH', body: ghiChuBody(ghiChu) }),
  chuyenSuCo: (id: string, ghiChu: string) =>
    apiFetch<SecurityAlert>(`/access/security/alerts/${id}/chuyen-su-co`, { method: 'POST', body: ghiChuBody(ghiChu) }),
};
```

- [ ] **Step 2: `src/realtime/realtime.ts`**

```ts
import { tokens } from '../api/tokens';

export type RealtimeMessage = { type: string; data: unknown };
type Handler = (msg: RealtimeMessage) => void;

export const REALTIME_ALERT_NEW = 'canh-bao.moi';
export const REALTIME_ALERT_UPDATE = 'canh-bao.cap-nhat';

/** Lùi dần khi mất kết nối; trần 10 giây. */
const DELAYS = [1000, 2000, 5000, 10000];

const handlers = new Set<Handler>();
const reconnectHandlers = new Set<() => void>();
let socket: WebSocket | null = null;
let users = 0;
let retry = 0;
let timer: number | undefined;

/**
 * Một kết nối WebSocket duy nhất cho cả ứng dụng (spec 2026-10-06 mục 8).
 *
 * Trình duyệt không đặt được header Authorization cho WebSocket nên token đi qua
 * `?access_token` — gateway chỉ đọc tham số này khi đường dẫn bắt đầu bằng `/ws/`.
 * Mỗi lần nối lại đọc token MỚI từ localStorage: access token sống 15 phút, apiFetch tự
 * làm mới ở nơi khác và ghi đè vào đó.
 */
function connect() {
  const token = tokens.access();
  if (!token) { schedule(); return; }
  const proto = window.location.protocol === 'https:' ? 'wss' : 'ws';
  const ws = new WebSocket(`${proto}://${window.location.host}/ws/realtime?access_token=${encodeURIComponent(token)}`);
  socket = ws;
  ws.onopen = () => {
    const daNoiLai = retry > 0;
    retry = 0;
    // Trong lúc rớt mạng có thể đã lỡ bản tin — báo các màn tải lại danh sách.
    if (daNoiLai) reconnectHandlers.forEach(h => h());
  };
  ws.onmessage = (e) => {
    try {
      const msg = JSON.parse(e.data as string) as RealtimeMessage;
      handlers.forEach(h => h(msg));
    } catch { /* bản tin hỏng: bỏ qua */ }
  };
  ws.onclose = () => {
    if (socket !== ws) return;
    socket = null;
    if (users > 0) schedule();
  };
}

function schedule() {
  const delay = DELAYS[Math.min(retry, DELAYS.length - 1)];
  retry += 1;
  window.clearTimeout(timer);
  timer = window.setTimeout(() => { if (users > 0 && !socket) connect(); }, delay);
}

/** Layout gọi khi vai trò có quyền nhận realtime; trả về hàm đóng. */
export function openRealtime(): () => void {
  users += 1;
  if (users === 1 && !socket) connect();
  return () => {
    users -= 1;
    if (users > 0) return;
    window.clearTimeout(timer);
    const s = socket;
    socket = null;
    retry = 0;
    s?.close();
  };
}

export function subscribeRealtime(handler: Handler, onReconnect?: () => void): () => void {
  handlers.add(handler);
  if (onReconnect) reconnectHandlers.add(onReconnect);
  return () => {
    handlers.delete(handler);
    if (onReconnect) reconnectHandlers.delete(onReconnect);
  };
}
```

- [ ] **Step 3: `src/realtime/useRealtime.ts`**

```ts
import { useEffect, useRef } from 'react';
import { subscribeRealtime } from './realtime';

/**
 * Nghe một loại bản tin realtime. Handler giữ trong ref nên component không phải memo hóa,
 * và không đăng ký lại mỗi lần render.
 */
export function useRealtime(type: string, handler: (data: unknown) => void, onReconnect?: () => void) {
  const handlerRef = useRef(handler);
  const reconnectRef = useRef(onReconnect);
  handlerRef.current = handler;
  reconnectRef.current = onReconnect;

  useEffect(() => subscribeRealtime(
    msg => { if (msg.type === type) handlerRef.current(msg.data); },
    () => reconnectRef.current?.(),
  ), [type]);
}
```

Nếu oxlint báo lỗi gán `ref.current` trong render (rule `react-hooks/refs` hoặc tương đương), chuyển hai dòng gán vào `useEffect(() => { handlerRef.current = handler; reconnectRef.current = onReconnect; })` không deps.

- [ ] **Step 4: `src/components/realtime/AlertToasts.tsx`**

```tsx
import { useState } from 'react';
import { ShieldAlert, X } from 'lucide-react';
import { ALERT_LABEL, type SecurityAlert } from '../../api/alerts';
import { REALTIME_ALERT_NEW, REALTIME_ALERT_UPDATE } from '../../realtime/realtime';
import { useRealtime } from '../../realtime/useRealtime';
import { NAV_BADGES_REFRESH } from '../useNavBadges';

const HIEN_MS = 8000;
const TOI_DA = 3;

/**
 * Toast góc phải dưới khi có cảnh báo MỚI (soLan = 1) — lần gộp lặp lại không bật toast nữa
 * để một người lạ đứng trước camera không xả hàng loạt. Mọi bản tin cảnh báo đều yêu cầu
 * menu đếm lại huy hiệu.
 */
export function AlertToasts() {
  const [items, setItems] = useState<SecurityAlert[]>([]);

  const dong = (id: string) => setItems(cur => cur.filter(a => a.id !== id));

  useRealtime(REALTIME_ALERT_NEW, (data) => {
    window.dispatchEvent(new Event(NAV_BADGES_REFRESH));
    const a = data as SecurityAlert;
    if (a.soLan !== 1) return;
    setItems(cur => [a, ...cur.filter(x => x.id !== a.id)].slice(0, TOI_DA));
    window.setTimeout(() => dong(a.id), HIEN_MS);
  });
  useRealtime(REALTIME_ALERT_UPDATE, () => window.dispatchEvent(new Event(NAV_BADGES_REFRESH)));

  if (items.length === 0) return null;
  return (
    <div role="status" aria-live="polite" style={{ position: 'fixed', right: 16, bottom: 16, zIndex: 1000, display: 'grid', gap: 8, width: 'min(360px, calc(100vw - 32px))' }}>
      {items.map(a => {
        const mau = a.mucDo === 'CAO' ? 'var(--danger-color)' : 'var(--warning-color)';
        return (
          <div key={a.id} className="glass-panel" style={{ padding: '.75rem .9rem', borderLeft: `4px solid ${mau}`, display: 'flex', gap: '.6rem', alignItems: 'flex-start' }}>
            <ShieldAlert className="w-5 h-5" style={{ color: mau, flexShrink: 0 }} />
            <div style={{ flex: 1, minWidth: 0 }}>
              <b style={{ color: mau }}>{ALERT_LABEL[a.loai]}</b>
              <div style={{ fontSize: '.85rem' }}>{a.tenDoiTuong ?? a.dinhDanh}{a.canHo ? ` · ${a.canHo}` : ''}</div>
              <small style={{ color: 'var(--text-muted)' }}>{a.cong ?? 'Không rõ cổng'} · {new Date(a.lanCuoi).toLocaleTimeString('vi-VN')}</small>
            </div>
            <button className="btn-icon" aria-label="Đóng" onClick={() => dong(a.id)}><X className="w-4 h-4" /></button>
          </div>
        );
      })}
    </div>
  );
}
```

- [ ] **Step 5: Sửa `Layout.tsx`** — import và mở kết nối cho 3 vai trò, render toast:

```tsx
import { useEffect } from 'react'; // gộp vào import react hiện có nếu đã có
import { openRealtime } from '../realtime/realtime';
import { AlertToasts } from './realtime/AlertToasts';
```

Ngay sau dòng `const badges = useNavBadges(roles, location.pathname);`:

```tsx
  // Realtime cảnh báo cổng (spec 2026-10-06): một kết nối cho cả app, chỉ 3 vai trò gateway mở /ws/**.
  const nhanRealtime = isGuard || roles.includes('MANAGER') || roles.includes('ADMIN');
  useEffect(() => (nhanRealtime ? openRealtime() : undefined), [nhanRealtime]);
```

và trong `<main className="main-content">`, ngay sau `{showEmergency && <EmergencyAlertBar canAct={isGuard} />}`:

```tsx
        {nhanRealtime && <AlertToasts />}
```

- [ ] **Step 6: `npm run build && npm run lint` — không lỗi.**

- [ ] **Step 7: Commit (repo frontend)**

```bash
cd frontend
git add src/api/alerts.ts src/realtime src/components/realtime src/components/Layout.tsx
git commit -m "feat:[FE][CanhBao] Ket noi WebSocket dung chung va toast canh bao cong"
```

---

### Task 7: FE — tab Cảnh báo cho SECURITY

**Files:**
- Create: `frontend/src/pages/security/CanhBaoTab.tsx`
- Modify: `frontend/src/App.tsx` (route `security/canh-bao`)
- Modify: `frontend/src/components/Layout.tsx` (mục con menu)
- Modify: `frontend/src/components/useNavBadges.ts` (đếm `/security/canh-bao`)

**Interfaces:**
- Consumes: Task 6 `alertsApi`, `ALERT_LABEL`, `SecurityAlert`, `useRealtime`, `REALTIME_ALERT_NEW`, `REALTIME_ALERT_UPDATE`; `useSecurityOutlet`, `errorText`, `timeText`, `panelStyle`, `h2Style` từ `pages/security/shared.ts`; `NAV_BADGES_REFRESH`.

- [ ] **Step 1: `CanhBaoTab.tsx`**

```tsx
import { useCallback, useEffect, useState } from 'react';
import { ShieldAlert } from 'lucide-react';
import { ALERT_LABEL, alertsApi, type SecurityAlert } from '../../api/alerts';
import { REALTIME_ALERT_NEW, REALTIME_ALERT_UPDATE } from '../../realtime/realtime';
import { useRealtime } from '../../realtime/useRealtime';
import { NAV_BADGES_REFRESH } from '../../components/useNavBadges';
import { errorText, h2Style, panelStyle, timeText, useSecurityOutlet } from './shared';

/**
 * Cảnh báo máy sinh tại cổng (spec 2026-10-06 mục 8). Danh sách MOI cập nhật tại chỗ theo
 * bản tin realtime; nối lại WebSocket hoặc bấm Làm mới thì tải lại toàn bộ.
 */
export function CanhBaoTab() {
  const { refreshKey, notify } = useSecurityOutlet();
  const [items, setItems] = useState<SecurityAlert[]>([]);
  const [ghiChu, setGhiChu] = useState<Record<string, string>>({});
  const [busy, setBusy] = useState<string | null>(null);

  const load = useCallback(async () => {
    try { setItems(await alertsApi.list('MOI')); }
    catch (err) { notify(errorText(err), 'error'); }
  }, [notify]);

  // eslint-disable-next-line react-hooks/exhaustive-deps -- nạp lại theo refreshKey
  useEffect(() => { void load(); }, [refreshKey]);

  useRealtime(REALTIME_ALERT_NEW, (data) => {
    const a = data as SecurityAlert;
    setItems(cur => [a, ...cur.filter(x => x.id !== a.id)]);
  }, () => void load());
  useRealtime(REALTIME_ALERT_UPDATE, (data) => {
    const a = data as SecurityAlert;
    if (a.trangThai !== 'MOI') setItems(cur => cur.filter(x => x.id !== a.id));
  });

  async function chot(a: SecurityAlert, cach: 'xuLy' | 'chuyenSuCo') {
    setBusy(a.id);
    try {
      await (cach === 'xuLy' ? alertsApi.xuLy(a.id, ghiChu[a.id] ?? '') : alertsApi.chuyenSuCo(a.id, ghiChu[a.id] ?? ''));
      setItems(cur => cur.filter(x => x.id !== a.id));
      window.dispatchEvent(new Event(NAV_BADGES_REFRESH));
      notify(cach === 'xuLy' ? 'Đã đánh dấu xử lý cảnh báo.' : 'Đã chuyển cảnh báo thành sự cố.');
    } catch (err) {
      notify(errorText(err), 'error');
      void load();
    } finally { setBusy(null); }
  }

  return <section className="glass-panel" style={panelStyle}>
    <h2 style={h2Style}><ShieldAlert className="w-4 h-4" style={{ color: 'var(--danger-color)' }} /> Cảnh báo chưa xử lý</h2>
    <p style={{ color: 'var(--text-muted)', fontSize: '.85rem', marginBottom: '1rem' }}>Hệ thống tự sinh khi từ chối ở cổng: người lạ, xe chưa đăng ký, không đủ quyền. Lặp lại trong 60 giây được gộp thành một dòng.</p>
    {items.length === 0 && <p style={{ color: 'var(--text-muted)', fontSize: '.85rem' }}>Không có cảnh báo mới.</p>}
    <div style={{ display: 'grid', gap: '.75rem' }}>
      {items.map(a => {
        const mau = a.mucDo === 'CAO' ? 'var(--danger-color)' : 'var(--warning-color)';
        return <div key={a.id} style={{ borderLeft: `4px solid ${mau}`, padding: '.7rem .9rem', background: 'var(--surface-color, transparent)', borderRadius: 8, display: 'grid', gap: '.45rem' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', gap: '.5rem', flexWrap: 'wrap' }}>
            <b style={{ color: mau }}>{ALERT_LABEL[a.loai]}{a.soLan > 1 ? ` · ${a.soLan} lần` : ''}</b>
            <small style={{ color: 'var(--text-muted)' }}>{a.cong ?? 'Không rõ cổng'} · {timeText(a.lanCuoi)}</small>
          </div>
          <div style={{ fontSize: '.875rem' }}>{a.tenDoiTuong ?? a.dinhDanh}{a.canHo ? ` · ${a.canHo}` : ''} — {a.moTa}</div>
          <div style={{ display: 'flex', gap: '.5rem', flexWrap: 'wrap' }}>
            <input className="form-input" style={{ flex: '1 1 200px' }} placeholder="Ghi chú (không bắt buộc)" value={ghiChu[a.id] ?? ''} onChange={e => setGhiChu(g => ({ ...g, [a.id]: e.target.value }))} />
            <button className="btn btn-secondary" disabled={busy === a.id} onClick={() => void chot(a, 'xuLy')}>Đã xử lý</button>
            <button className="btn btn-secondary" disabled={busy === a.id} onClick={() => void chot(a, 'chuyenSuCo')}>Chuyển thành sự cố</button>
          </div>
        </div>;
      })}
    </div>
  </section>;
}
```

Nếu `var(--surface-color)` không tồn tại trong `index.css`, dùng biến nền panel thực có (tra `grep -n -- '--surface' src/index.css`).

- [ ] **Step 2: Route trong `App.tsx`** — import `import { CanhBaoTab } from './pages/security/CanhBaoTab';` và thêm sau `<Route index element={<TongQuanTab />} />`:

```tsx
          <Route path="canh-bao" element={<CanhBaoTab />} />
```

- [ ] **Step 3: Menu trong `Layout.tsx`** — thêm `BellRing` vào import lucide-react hiện có và chèn vào `securityChildren` ngay sau mục Tổng quan:

```tsx
    { path: '/security/canh-bao', label: 'Cảnh báo', icon: BellRing },
```

- [ ] **Step 4: Huy hiệu trong `useNavBadges.ts`** — import `import { alertsApi } from '../api/alerts';` và trong khối `if (roles.includes('SECURITY')) {` thêm:

```ts
    // Cảnh báo cổng chưa xử lý; còn được làm mới ngay khi có bản tin realtime (AlertToasts).
    c['/security/canh-bao'] = async () => (await alertsApi.demMoi()).soLuong;
```

- [ ] **Step 5: `npm run build && npm run lint` — không lỗi.**

- [ ] **Step 6: Commit (repo frontend)**

```bash
cd frontend
git add src/pages/security/CanhBaoTab.tsx src/App.tsx src/components/Layout.tsx src/components/useNavBadges.ts
git commit -m "feat:[FE][CanhBao] Tab Canh bao cho bao ve: xu ly, chuyen su co, huy hieu"
```

---

### Task 8: Kiểm chứng E2E + cập nhật tài liệu

**Files:**
- Modify: `docs/chuc-nang-theo-vai-tro.md` (thêm mục 14 "Cảnh báo tự động")

- [ ] **Step 1: Dựng hệ thống, access-service chạy trên DB nháp**

```bash
cd /Users/mac/smart-apartment-platform
.claude/skills/run-smart-apartment-platform/dev.sh down
.claude/skills/run-smart-apartment-platform/dev.sh up --rebuild
# Thay access-service do dev.sh dung (dang tro DB srp chung) bang ban tro DB nhap:
kill $(lsof -ti tcp:8083 -sTCP:LISTEN)
(cd backend && DB_NAME=srp_canhbao_test REDIS_PORT=56379 nohup ./mvnw -q -pl access-service spring-boot:run > /tmp/access-canhbao.log 2>&1 &)
until curl -sf localhost:8083/actuator/health >/dev/null; do sleep 2; done; echo access UP
```

Nếu dev.sh đặt biến Redis/DB qua `.env`, đọc `.env` và truyền đúng tên biến mà `application.yml` của access dùng (`DB_NAME`, `REDIS_HOST`, `REDIS_PORT`).

- [ ] **Step 2: Kiểm REST + WebSocket qua gateway bằng script**

```bash
GW=http://localhost:8080
TOK=$(curl -s -X POST $GW/api/v1/identity/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"test.security","password":"TestSrp@2026"}' | jq -r .accessToken)
# Mot ma khach khong ton tai -> tu choi -> canh bao KHONG_DU_QUYEN
curl -s -X POST $GW/api/v1/access/security/gate/scan -H "Authorization: Bearer $TOK" \
  -H 'Content-Type: application/json' -d '{"code":"KHONGTONTAI1","direction":"IN","gate":"CONG_CHINH"}'
curl -s $GW/api/v1/access/security/alerts -H "Authorization: Bearer $TOK" | jq '.[0] | {loai, soLan, cong}'
curl -s $GW/api/v1/access/security/alerts/dem-moi -H "Authorization: Bearer $TOK"
# /ws/realtime qua gateway: 101 Switching Protocols
curl -s -o /dev/null -w '%{http_code}\n' -H 'Connection: Upgrade' -H 'Upgrade: websocket' \
  -H 'Sec-WebSocket-Version: 13' -H 'Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==' \
  "$GW/ws/realtime?access_token=$TOK"
```

Mong đợi: loại `KHONG_DU_QUYEN`, `dem-moi` ≥ 1, mã WS `101`. Tài khoản `test.manager` gọi `/alerts` → `403` (gateway), nhưng WS → `101`.

- [ ] **Step 3: E2E trình duyệt** — hai cửa sổ: `test.security` mở `/security/canh-bao`, `test.manager` mở `/dashboard`. Ở cửa sổ bảo vệ, tab Khách thăm quét mã sai `KHONGTONTAI2` → cả hai cửa sổ hiện toast trong ≤ 2 giây; tab Cảnh báo có dòng mới, huy hiệu tăng. Bấm "Chuyển thành sự cố" → dòng biến mất, tab Sự cố có phiếu mới loại `KHONG_DU_QUYEN`. Chụp màn hình bằng skill `run-smart-apartment-platform` (Playwright) nếu cần làm bằng chứng.

- [ ] **Step 4: Cập nhật `docs/chuc-nang-theo-vai-tro.md`** — thêm cuối file:

```markdown
---

## 14. Cảnh báo tự động (cập nhật 2026-10-06)

Theo spec [`2026-10-06-canh-bao-tu-dong-design.md`](superpowers/specs/2026-10-06-canh-bao-tu-dong-design.md). Mọi lượt bị **hệ thống** từ chối ở cổng sinh một cảnh báo; lặp lại cùng đối tượng, cùng cổng trong 60 giây được gộp (`so_lan`).

| Nguồn | Loại |
|---|---|
| Quét mặt không nhận ra | `NGUOI_LA` (mức cao) |
| Quét mặt cư dân bị từ chối, quét mã khách bị từ chối, xác minh CCCD tay bị từ chối | `KHONG_DU_QUYEN` |
| Xác minh biển số tay bị từ chối | `XE_CHUA_DANG_KY` |

| Vai trò | Làm được gì |
|---|---|
| `SECURITY` | Tab **Cảnh báo** (`/security/canh-bao`): danh sách cảnh báo mới cập nhật realtime, **Đã xử lý** hoặc **Chuyển thành sự cố**; huy hiệu menu; toast. |
| `MANAGER` / `ADMIN` | Nhận toast realtime. Chưa có màn xem lịch sử cảnh báo (phần A). |

Realtime: WebSocket `/ws/realtime` qua gateway (`?access_token`), access-service phát tán qua Redis `ws:broadcast`. Cảnh báo cũng ghi outbox lên Kafka `security.alerts` (chưa có consumer ngoài). Giữ 90 ngày.
```

- [ ] **Step 5: Commit (repo backend)**

```bash
git add docs/chuc-nang-theo-vai-tro.md
git commit -m "docs: Cap nhat chuc nang theo vai tro: canh bao tu dong"
```

- [ ] **Step 6: Trả access-service về cấu hình thường** — `kill $(lsof -ti tcp:8083 -sTCP:LISTEN)`; báo người dùng rằng DB `srp` dùng chung CHƯA chạy V8 (chỉ `srp_canhbao_test` có), nên khi merge nhánh này phải chạy access một lần lên `srp`.
