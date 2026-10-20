# Tuần tra — Sprint 4: Ngoài ca chỉ xem — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Bảo vệ không có phân công đang trong ca chỉ xem được: mọi request ghi của họ tới access-service và các phần residence của bảo vệ (khách, giao hàng, upload ảnh) bị gateway chặn `403`; khẩn cấp được miễn; giao diện báo "Ngoài ca trực — chỉ xem" và khóa nút ghi.

**Architecture:** access-service thêm `TrongCaService` (bất kỳ phân công nào của người gọi đang trong ca theo Q1) + cờ `patrol.enforce-shift`, phơi ra `GET /internal/patrol/trong-ca/{userId}` (cho gateway, ngoài không gọi được vì `/api/v1/access/internal/**` = denyAll) và `GET /security/patrol/me/trong-ca` (cho giao diện). Gateway thêm `ShiftGuardFilter` (GlobalFilter, chạy sau `JwtClaimsRelayFilter`) gọi endpoint nội bộ qua `TrongCaClient` (WebClient, cache 30 giây/người). Frontend thêm hook `useTrongCa()` + banner, nối vào `SecurityLayout` (outlet context `chiXem`), `/quet-mat`, `/cameras`.

**Tech Stack:** Spring Boot 3.5 / JDK 21; Spring Cloud Gateway (WebFlux, WebClient); React + TypeScript + Vite.

Spec: `docs/superpowers/specs/2026-10-20-tuan-tra-ca-truc-design.md` (Q5 — đã cập nhật cho sprint này; §9 Sprint 4).

## Global Constraints

- Worktree backend: `/Users/mac/smart-apartment-platform/.claude/worktrees/feat+tuan-tra`; frontend: `/Users/mac/smart-apartment-platform/.claude/worktrees/fe-tuan-tra`. Nhánh `feat/tuan-tra`. KHÔNG `cd` về checkout chính. Không có migration mới.
- **KHÔNG chạy test hay service của worktree trên DB chung `srp`.** Test access-service luôn có `TEST_DB_URL=jdbc:postgresql://localhost:55432/srp_tuantra_test` (từ `backend/`, `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q ...`). `srp` phải vẫn ở access version `11`.
- **Q5 (nguyên văn quyết định):**
  - Phạm vi chặn: request có method KHÔNG phải GET/HEAD/OPTIONS, đường dẫn bắt đầu bằng `/api/v1/access/`, `/api/v1/residence/visitors`, `/api/v1/residence/parcels`, hoặc đúng `/api/v1/residence/files/upload`.
  - Đối tượng: người có vai trò `SECURITY` và KHÔNG có `ADMIN`/`MANAGER` (đọc header `X-Roles`, danh sách phân tách dấu phẩy, do `JwtClaimsRelayFilter` đặt). Không có `X-User-Id` → không chặn (xác thực đã lo ở tầng trước).
  - Chặn khi `batBuoc && !dangTrongCa` → `403` ProblemDetail, detail `"ban khong trong ca truc, chi xem duoc"`.
  - **Khẩn cấp `/api/v1/residence/emergencies/**` được miễn.**
  - Không hỏi được access-service (lỗi mạng, timeout 2 giây, 5xx) → `503`, detail `"khong kiem tra duoc ca truc, thu lai sau"`. Lỗi của chính request phía sau KHÔNG được biến thành 503.
  - "Đang trong ca" = có phân công `ngay` trong `[hôm nay − 1, hôm nay + 1]` mà `CaTrucClock.dangTrongCa` đúng (Q1, dư 15').
  - Cờ: `patrol.enforce-shift: ${PATROL_ENFORCE_SHIFT:true}` ở access-service. Cờ chỉ điều khiển khóa chung này; kiểm tra theo ca cụ thể của tuần tra/bàn giao (Q2, Q4) giữ nguyên.
  - Cache kết quả ở gateway 30 giây mỗi người.
- Commit: `feat:[BE][Patrol] ...`, `feat:[BE][Gateway] ...`, `feat:[FE][Patrol] ...`, `chore:[Infra] ...`; KHÔNG Co-Authored-By hay "Generated with Claude Code".

---

### Task 1: access-service — TrongCaService, cờ, hai endpoint

**Files:**
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/TrongCaService.java`
- Create: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/TrongCaController.java`
- Modify: `backend/access-service/src/main/java/vn/edu/srp/access/patrol/TuanTraDto.java` (thêm record `TrongCa`)
- Modify: `backend/access-service/src/main/resources/application.yml` (khối `patrol:` có sẵn — thêm `enforce-shift`)
- Test: `backend/access-service/src/test/java/vn/edu/srp/access/patrol/TrongCaServiceTest.java`, `TrongCaControllerTest.java`

**Interfaces:**
- Produces: `TuanTraDto.TrongCa(boolean dangTrongCa, boolean batBuoc)`; `TrongCaService.kiem(UUID baoVeId): TuanTraDto.TrongCa`; `GET /internal/patrol/trong-ca/{userId}` và `GET /security/patrol/me/trong-ca` (header `X-User-Id`) cùng trả JSON `{"dangTrongCa":..,"batBuoc":..}`.

- [ ] **Step 1: Thêm record** vào `TuanTraDto`:

```java
    /** Q5: batBuoc = patrol.enforce-shift; khoa ghi khi batBuoc && !dangTrongCa. */
    public record TrongCa(boolean dangTrongCa, boolean batBuoc) { }
```

- [ ] **Step 2: Viết test service**

```java
package vn.edu.srp.access.patrol;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TrongCaServiceTest {

    PhanCongRepository phanCong = mock(PhanCongRepository.class);
    CaTrucRepository ca = mock(CaTrucRepository.class);
    static final UUID BAO_VE = UUID.randomUUID();
    static final LocalDate NGAY = LocalDate.of(2026, 10, 20);
    CaTruc sang = new CaTruc("Sang", LocalTime.of(6, 0), LocalTime.of(14, 0));
    CaTruc dem = new CaTruc("Dem", LocalTime.of(22, 0), LocalTime.of(6, 0));

    TrongCaService luc(int ngay, int gio, int phut, boolean batBuoc) {
        ZonedDateTime t = ZonedDateTime.of(2026, 10, ngay, gio, phut, 0, 0, CaTrucClock.VN);
        CaTrucClock clock = new CaTrucClock(Clock.fixed(t.toInstant(), CaTrucClock.VN), Duration.ofMinutes(15));
        when(ca.findAll()).thenReturn(List.of(sang, dem));
        return new TrongCaService(phanCong, ca, clock, batBuoc);
    }

    @Test
    void coPhanCongDangChayLaTrongCa() {
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE, NGAY.minusDays(1), NGAY.plusDays(1)))
                .thenReturn(List.of(new PhanCong(NGAY, sang.getId(), UUID.randomUUID(), BAO_VE, "A")));
        assertThat(luc(20, 10, 0, true).kiem(BAO_VE)).isEqualTo(new TuanTraDto.TrongCa(true, true));
    }

    @Test
    void caDemHomQuaVanTinhLuc3GioSang() {
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE, NGAY, NGAY.plusDays(2)))
                .thenReturn(List.of(new PhanCong(NGAY, dem.getId(), UUID.randomUUID(), BAO_VE, "A")));
        assertThat(luc(21, 3, 0, true).kiem(BAO_VE).dangTrongCa()).isTrue();
    }

    @Test
    void khongCoPhanCongNaoLaNgoaiCa() {
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE, NGAY.minusDays(1), NGAY.plusDays(1)))
                .thenReturn(List.of());
        assertThat(luc(20, 10, 0, true).kiem(BAO_VE)).isEqualTo(new TuanTraDto.TrongCa(false, true));
    }

    @Test
    void phanCongChuaToiGioLaNgoaiCa() {
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE, NGAY.minusDays(1), NGAY.plusDays(1)))
                .thenReturn(List.of(new PhanCong(NGAY, sang.getId(), UUID.randomUUID(), BAO_VE, "A")));
        assertThat(luc(20, 4, 0, true).kiem(BAO_VE).dangTrongCa()).isFalse();
    }

    @Test
    void coTatThiBatBuocFalse() {
        when(phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(BAO_VE, NGAY.minusDays(1), NGAY.plusDays(1)))
                .thenReturn(List.of());
        assertThat(luc(20, 10, 0, false).kiem(BAO_VE)).isEqualTo(new TuanTraDto.TrongCa(false, false));
    }
}
```

- [ ] **Step 3: Chạy, xác nhận fail** — `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service -Dtest=TrongCaServiceTest` → FAIL `cannot find symbol: class TrongCaService`.

- [ ] **Step 4: Viết `TrongCaService.java`**

```java
package vn.edu.srp.access.patrol;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Q5: bao ve co dang trong BAT KY ca nao khong (Q1, du 15'). Gateway hoi qua endpoint noi bo de
 * khoa thao tac ghi ngoai ca; giao dien hoi qua /security/patrol/me/trong-ca de hien banner.
 */
@Service
public class TrongCaService {

    private final PhanCongRepository phanCong;
    private final CaTrucRepository ca;
    private final CaTrucClock clock;
    private final boolean batBuoc;

    TrongCaService(PhanCongRepository phanCong, CaTrucRepository ca, CaTrucClock clock,
                   @Value("${patrol.enforce-shift:true}") boolean batBuoc) {
        this.phanCong = phanCong;
        this.ca = ca;
        this.clock = clock;
        this.batBuoc = batBuoc;
    }

    @Transactional(readOnly = true)
    public TuanTraDto.TrongCa kiem(UUID baoVeId) {
        LocalDate homNay = clock.homNay();
        Map<UUID, CaTruc> caTheoId = ca.findAll().stream().collect(Collectors.toMap(CaTruc::getId, Function.identity()));
        // Tu hom qua (ca dem dang chay) toi ngay mai (ca bat dau sau nua dem, da vao khoang du).
        boolean dangTrongCa = phanCong.findByBaoVeIdAndNgayBetweenOrderByNgayAsc(baoVeId, homNay.minusDays(1), homNay.plusDays(1))
                .stream()
                .anyMatch(p -> {
                    CaTruc c = caTheoId.get(p.getCaTrucId());
                    return c != null && clock.dangTrongCa(p.getNgay(), c.getGioBatDau(), c.getGioKetThuc());
                });
        return new TuanTraDto.TrongCa(dangTrongCa, batBuoc);
    }
}
```

- [ ] **Step 5: Chạy, xác nhận pass** (như Step 3).

- [ ] **Step 6: Viết test controller**

```java
package vn.edu.srp.access.patrol;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import vn.edu.srp.access.AccessExceptionHandler;

import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TrongCaControllerTest {

    TrongCaService service = mock(TrongCaService.class);
    MockMvc mvc;
    static final UUID USER = UUID.randomUUID();

    @BeforeEach
    void dung() {
        mvc = MockMvcBuilders.standaloneSetup(new TrongCaController(service))
                .setControllerAdvice(new AccessExceptionHandler()).build();
        when(service.kiem(USER)).thenReturn(new TuanTraDto.TrongCa(true, true));
    }

    @Test
    void noiBoTheoDuongDan() throws Exception {
        mvc.perform(get("/internal/patrol/trong-ca/{id}", USER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dangTrongCa").value(true))
                .andExpect(jsonPath("$.batBuoc").value(true));
    }

    @Test
    void cuaToiTheoHeader() throws Exception {
        mvc.perform(get("/security/patrol/me/trong-ca").header("X-User-Id", USER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dangTrongCa").value(true));
    }
}
```

- [ ] **Step 7: Viết `TrongCaController.java`**

```java
package vn.edu.srp.access.patrol;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Q5. /internal/** chi gateway goi thang toi access-service (qua gateway la /api/v1/access/internal/**
 * = denyAll). /security/patrol/me/trong-ca cho giao dien bao ve hien banner "chi xem".
 */
@RestController
public class TrongCaController {

    private final TrongCaService service;

    TrongCaController(TrongCaService service) {
        this.service = service;
    }

    @GetMapping("/internal/patrol/trong-ca/{userId}")
    TuanTraDto.TrongCa noiBo(@PathVariable UUID userId) {
        return service.kiem(userId);
    }

    @GetMapping("/security/patrol/me/trong-ca")
    TuanTraDto.TrongCa cuaToi(@RequestHeader("X-User-Id") UUID userId) {
        return service.kiem(userId);
    }
}
```

- [ ] **Step 8: Thêm cờ** — trong `application.yml` access-service, khối `patrol:` có sẵn, thêm dòng (giữ thụt lề hai khoảng trắng như các khóa cùng cấp):

```yaml
  # Q5: khoa thao tac ghi cua bao ve ngoai ca (gateway hoi). false khi dev/demo khong can phan cong.
  enforce-shift: ${PATROL_ENFORCE_SHIFT:true}
```

- [ ] **Step 9: Chạy toàn bộ access-service** — `TEST_DB_URL=jdbc:postgresql://localhost:55432/srp_tuantra_test JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl access-service` → 0 failure; `srp` vẫn `11`.

- [ ] **Step 10: Commit**

```bash
git add backend/access-service/src/main/java/vn/edu/srp/access/patrol/TrongCaService.java \
        backend/access-service/src/main/java/vn/edu/srp/access/patrol/TrongCaController.java \
        backend/access-service/src/main/java/vn/edu/srp/access/patrol/TuanTraDto.java \
        backend/access-service/src/main/resources/application.yml \
        backend/access-service/src/test/java/vn/edu/srp/access/patrol/TrongCaServiceTest.java \
        backend/access-service/src/test/java/vn/edu/srp/access/patrol/TrongCaControllerTest.java
git commit -m "feat:[BE][Patrol] Kiem bao ve dang trong ca va co patrol.enforce-shift"
```

---

### Task 2: Gateway — ShiftGuardFilter

**Files:**
- Create: `backend/api-gateway/src/main/java/vn/edu/srp/gateway/filter/HoiTrongCa.java`
- Create: `backend/api-gateway/src/main/java/vn/edu/srp/gateway/filter/TrongCaClient.java`
- Create: `backend/api-gateway/src/main/java/vn/edu/srp/gateway/filter/ShiftGuardFilter.java`
- Modify: `backend/api-gateway/src/main/resources/application.yml` (thêm `patrol.access-uri`)
- Modify: `backend/api-gateway/src/test/java/vn/edu/srp/gateway/GatewayErrorTest.java` (bean `HoiTrongCa` giả, luôn trong ca)
- Modify: `docker-compose.yml`, `.env.example` (`PATROL_ENFORCE_SHIFT` cho access-service)
- Test: `backend/api-gateway/src/test/java/vn/edu/srp/gateway/filter/ShiftGuardFilterTest.java`

**Interfaces:**
- Consumes: Task 1 `GET /internal/patrol/trong-ca/{userId}` → `{dangTrongCa, batBuoc}`; headers `X-User-Id`, `X-Roles` do `JwtClaimsRelayFilter` (order `HIGHEST_PRECEDENCE + 1`) đặt; `ProblemResponse.write(response, status, detail)`.
- Produces: `HoiTrongCa` (functional interface `Mono<HoiTrongCa.KetQua> hoi(String userId)`, `record KetQua(boolean dangTrongCa, boolean batBuoc)`), bean `TrongCaClient implements HoiTrongCa`, `ShiftGuardFilter` (GlobalFilter, order `HIGHEST_PRECEDENCE + 2`).

- [ ] **Step 1: Viết `HoiTrongCa.java`**

```java
package vn.edu.srp.gateway.filter;

import reactor.core.publisher.Mono;

/** Hoi access-service: nguoi nay co dang trong ca khong (spec Q5). Tach interface de test thay duoc. */
@FunctionalInterface
public interface HoiTrongCa {

    record KetQua(boolean dangTrongCa, boolean batBuoc) { }

    Mono<KetQua> hoi(String userId);
}
```

- [ ] **Step 2: Viết test filter**

```java
package vn.edu.srp.gateway.filter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

import reactor.core.publisher.Mono;

class ShiftGuardFilterTest {

    private final AtomicInteger forwarded = new AtomicInteger();
    private final GatewayFilterChain chain = exchange -> {
        forwarded.incrementAndGet();
        return Mono.empty();
    };

    private MockServerWebExchange chay(HoiTrongCa hoi, MockServerHttpRequest req) {
        MockServerWebExchange ex = MockServerWebExchange.from(req);
        new ShiftGuardFilter(hoi).filter(ex, chain).block();
        return ex;
    }

    private static MockServerHttpRequest.BodyBuilder post(String path, String roles) {
        return MockServerHttpRequest.post(path).header("X-User-Id", "u1").header("X-Roles", roles);
    }

    private static final HoiTrongCa NGOAI_CA = id -> Mono.just(new HoiTrongCa.KetQua(false, true));
    private static final HoiTrongCa TRONG_CA = id -> Mono.just(new HoiTrongCa.KetQua(true, true));

    @Test
    @DisplayName("bao ve ngoai ca ghi vao access -> 403, khong chuyen tiep")
    void ngoaiCaGhiAccessBiChan() {
        var ex = chay(NGOAI_CA, post("/api/v1/access/security/incidents", "SECURITY").build());
        assertThat(ex.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(forwarded.get()).isZero();
    }

    @Test
    @DisplayName("bao ve ngoai ca ghi khach, giao hang, upload anh -> 403")
    void ngoaiCaGhiResidenceCuaBaoVeBiChan() {
        for (String p : new String[]{"/api/v1/residence/visitors", "/api/v1/residence/parcels/x/hand-over",
                "/api/v1/residence/files/upload"}) {
            assertThat(chay(NGOAI_CA, post(p, "SECURITY").build()).getResponse().getStatusCode())
                    .as(p).isEqualTo(HttpStatus.FORBIDDEN);
        }
        assertThat(forwarded.get()).isZero();
    }

    @Test
    @DisplayName("khan cap duoc mien")
    void khanCapDuocMien() {
        chay(NGOAI_CA, post("/api/v1/residence/emergencies/x/acknowledge", "SECURITY").build());
        assertThat(forwarded.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("GET luon qua, trong ca thi qua, co tat thi qua")
    void cacTruongHopDuocQua() {
        chay(NGOAI_CA, MockServerHttpRequest.get("/api/v1/access/security/incidents")
                .header("X-User-Id", "u1").header("X-Roles", "SECURITY").build());
        chay(TRONG_CA, post("/api/v1/access/security/incidents", "SECURITY").build());
        chay(id -> Mono.just(new HoiTrongCa.KetQua(false, false)), post("/api/v1/access/security/incidents", "SECURITY").build());
        assertThat(forwarded.get()).isEqualTo(3);
    }

    @Test
    @DisplayName("quan ly, admin, va nguoi kiem nhiem SECURITY+MANAGER khong bi chan")
    void vaiTroKhacKhongBiChan() {
        chay(NGOAI_CA, post("/api/v1/access/security/incidents", "MANAGER").build());
        chay(NGOAI_CA, post("/api/v1/residence/visitors", "SECURITY,MANAGER").build());
        assertThat(forwarded.get()).isEqualTo(2);
    }

    @Test
    @DisplayName("khong hoi duoc access-service -> 503, khong chuyen tiep")
    void loiHoiTra503() {
        var ex = chay(id -> Mono.error(new IllegalStateException("access chet")),
                post("/api/v1/access/security/incidents", "SECURITY").build());
        assertThat(ex.getResponse().getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(forwarded.get()).isZero();
    }

    @Test
    @DisplayName("loi cua chinh request phia sau KHONG bi bien thanh 503")
    void loiPhiaSauGiuNguyen() {
        GatewayFilterChain hong = exchange -> Mono.error(new IllegalArgumentException("phia sau"));
        MockServerWebExchange ex = MockServerWebExchange.from(post("/api/v1/access/security/incidents", "SECURITY").build());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new ShiftGuardFilter(TRONG_CA).filter(ex, hong).block())
                .hasMessageContaining("phia sau");
    }
}
```

- [ ] **Step 3: Chạy, xác nhận fail** — `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl api-gateway -Dtest=ShiftGuardFilterTest` → FAIL `cannot find symbol: class ShiftGuardFilter`.

- [ ] **Step 4: Viết `ShiftGuardFilter.java`**

```java
package vn.edu.srp.gateway.filter;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import reactor.core.publisher.Mono;
import vn.edu.srp.gateway.ProblemResponse;

/**
 * Q5 — bao ve ngoai ca chi xem. Chan request GHI cua nguoi CHI co vai tro SECURITY toi access va
 * cac phan residence cua bao ve (khach, giao hang, upload anh) khi khong co ca dang truc.
 * Khan cap duoc mien (viec cuu nguoi). Chay SAU JwtClaimsRelayFilter de doc X-User-Id/X-Roles
 * da duoc dat lai tu JWT (client khong gia mao duoc).
 */
@Component
public class ShiftGuardFilter implements GlobalFilter, Ordered {

    private static final Set<HttpMethod> DOC = Set.of(HttpMethod.GET, HttpMethod.HEAD, HttpMethod.OPTIONS);
    private static final List<String> PHAM_VI = List.of(
            "/api/v1/access/", "/api/v1/residence/visitors", "/api/v1/residence/parcels");
    private static final String UPLOAD = "/api/v1/residence/files/upload";

    private final HoiTrongCa hoiTrongCa;

    public ShiftGuardFilter(HoiTrongCa hoiTrongCa) {
        this.hoiTrongCa = hoiTrongCa;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        var req = exchange.getRequest();
        String path = req.getPath().value();
        String userId = req.getHeaders().getFirst("X-User-Id");
        if (DOC.contains(req.getMethod()) || !thuocPhamVi(path) || userId == null
                || !chiLaBaoVe(req.getHeaders().getFirst("X-Roles"))) {
            return chain.filter(exchange);
        }
        // Boc Optional de loi khi HOI (khong phai loi cua request phia sau) moi thanh 503.
        return hoiTrongCa.hoi(userId)
                .map(Optional::of)
                .onErrorResume(e -> Mono.just(Optional.empty()))
                .defaultIfEmpty(Optional.empty())
                .flatMap(kq -> {
                    if (kq.isEmpty()) {
                        return ProblemResponse.write(exchange.getResponse(), HttpStatus.SERVICE_UNAVAILABLE,
                                "khong kiem tra duoc ca truc, thu lai sau");
                    }
                    HoiTrongCa.KetQua k = kq.get();
                    if (k.batBuoc() && !k.dangTrongCa()) {
                        return ProblemResponse.write(exchange.getResponse(), HttpStatus.FORBIDDEN,
                                "ban khong trong ca truc, chi xem duoc");
                    }
                    return chain.filter(exchange);
                });
    }

    private static boolean thuocPhamVi(String path) {
        return path.equals(UPLOAD) || PHAM_VI.stream().anyMatch(path::startsWith);
    }

    /** Nguoi kiem nhiem ADMIN/MANAGER khong bi khoa. */
    private static boolean chiLaBaoVe(String roles) {
        if (roles == null) return false;
        Set<String> r = Arrays.stream(roles.split(",")).map(String::trim).collect(Collectors.toSet());
        return r.contains("SECURITY") && !r.contains("ADMIN") && !r.contains("MANAGER");
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 2;
    }
}
```

- [ ] **Step 5: Chạy, xác nhận pass** (như Step 3).

- [ ] **Step 6: Viết `TrongCaClient.java`**

```java
package vn.edu.srp.gateway.filter;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import reactor.core.publisher.Mono;

/**
 * Goi thang access-service (khong qua gateway) GET /internal/patrol/trong-ca/{userId}.
 * Cache 30 giay moi nguoi: moi thao tac ghi cua bao ve khong phai cho them mot luot goi.
 */
@Component
public class TrongCaClient implements HoiTrongCa {

    private static final Duration TTL = Duration.ofSeconds(30);
    private static final Duration TIMEOUT = Duration.ofSeconds(2);

    private record Muc(Instant hetHan, KetQua ketQua) { }

    private final WebClient web;
    private final Map<String, Muc> cache = new ConcurrentHashMap<>();

    public TrongCaClient(WebClient.Builder builder,
                         @Value("${patrol.access-uri:http://localhost:8083}") String accessUri) {
        this.web = builder.baseUrl(accessUri).build();
    }

    @Override
    public Mono<KetQua> hoi(String userId) {
        Muc m = cache.get(userId);
        if (m != null && m.hetHan().isAfter(Instant.now())) {
            return Mono.just(m.ketQua());
        }
        return web.get().uri("/internal/patrol/trong-ca/{id}", userId)
                .retrieve()
                .bodyToMono(KetQua.class)
                .timeout(TIMEOUT)
                .doOnNext(k -> cache.put(userId, new Muc(Instant.now().plus(TTL), k)));
    }
}
```

- [ ] **Step 7: Cấu hình** — `backend/api-gateway/src/main/resources/application.yml`, thêm ở mức gốc cuối file:

```yaml
# Q5: gateway hoi access-service bao ve co dang trong ca khong (goi thang, khong qua route).
patrol:
  access-uri: ${SERVICE_ACCESS_URI:http://localhost:8083}
```

`docker-compose.yml` — trong `environment:` của `access-service` thêm `PATROL_ENFORCE_SHIFT: ${PATROL_ENFORCE_SHIFT:-true}` (theo đúng kiểu viết các biến khác trong khối đó). `.env.example` — thêm:

```
# Q5 tuan tra: true = bao ve ngoai ca chi xem (gateway chan ghi). Dat false khi dev/demo chua xep lich truc.
PATROL_ENFORCE_SHIFT=true
```

- [ ] **Step 8: Cố định `GatewayErrorTest`** — test này dựng cả context; nếu không thay, `TrongCaClient` sẽ gọi cổng 8083 thật (có thể đang chạy dev) và các test "bảo vệ ghi ... không bị 401/403" thành không ổn định. Trong lớp `@TestConfiguration` có sẵn của `GatewayErrorTest` (lớp chứa bean `ReactiveJwtDecoder`), thêm:

```java
        /** Q5 khong phai doi tuong cua bo test nay: coi moi bao ve dang trong ca. */
        @Bean
        @org.springframework.context.annotation.Primary
        vn.edu.srp.gateway.filter.HoiTrongCa luonTrongCa() {
            return id -> Mono.just(new vn.edu.srp.gateway.filter.HoiTrongCa.KetQua(true, true));
        }
```

- [ ] **Step 9: Chạy toàn bộ api-gateway** — `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o -q test -pl api-gateway` → BUILD SUCCESS. Nếu context báo hai bean `HoiTrongCa` trùng mà không chọn được, xác nhận `@Primary` đã đặt đúng chỗ.

- [ ] **Step 10: Commit** (hai commit)

```bash
git add backend/api-gateway
git commit -m "feat:[BE][Gateway] Bao ve ngoai ca chi xem: chan ghi, mien khan cap, 503 khi khong hoi duoc"
git add docker-compose.yml .env.example
git commit -m "chore:[Infra] PATROL_ENFORCE_SHIFT cho access-service"
```

---

### Task 3: Frontend — useTrongCa, banner, khóa nút ghi

**Files (trong `fe-tuan-tra`):**
- Modify: `src/api/patrol.ts` (kiểu `TrongCa`, `patrolGuardApi.trongCa()`)
- Create: `src/auth/useTrongCa.ts`
- Create: `src/components/NgoaiCaBanner.tsx`
- Modify: `src/pages/security/SecurityLayout.tsx`, `src/pages/security/shared.ts` (outlet thêm `chiXem: boolean`)
- Modify các nơi ghi của bảo vệ (bảng dưới), `src/pages/QuetMatPage.tsx`, `src/pages/CameraManagementPage.tsx`

**Interfaces:**
- Consumes: Task 1 `GET /api/v1/access/security/patrol/me/trong-ca` → `{dangTrongCa, batBuoc}`; `useAuth()` (`user.roles`).
- Produces: `useTrongCa(): { chiXem: boolean }`; `NgoaiCaBanner`; `SecurityOutlet.chiXem`.

- [ ] **Step 1: API + hook + banner**

`src/api/patrol.ts` — thêm:

```ts
/** Q5: `chiXem` ở giao diện = batBuoc && !dangTrongCa. */
export interface TrongCa { dangTrongCa: boolean; batBuoc: boolean }
```
và trong `patrolGuardApi` thêm `trongCa: () => apiFetch<TrongCa>(`${ME}/trong-ca`),`.

`src/auth/useTrongCa.ts`:

```ts
import { useEffect, useState } from 'react';
import { useAuth } from './useAuth';
import { patrolGuardApi } from '../api/patrol';

const CHU_KY_MS = 60_000;

/**
 * Bảo vệ ngoài ca chỉ xem (spec Q5). Chỉ người CHỈ có SECURITY mới bị khóa; lỗi khi hỏi thì
 * không khóa giao diện — gateway vẫn chặn thật, đây chỉ để nút hiện đúng trạng thái.
 */
export function useTrongCa(): { chiXem: boolean } {
  const { user } = useAuth();
  const roles = user?.roles ?? [];
  const apDung = roles.includes('SECURITY') && !roles.includes('ADMIN') && !roles.includes('MANAGER');
  const [chiXem, setChiXem] = useState(false);

  useEffect(() => {
    if (!apDung) { setChiXem(false); return; }
    let huy = false;
    const tai = async () => {
      try {
        const k = await patrolGuardApi.trongCa();
        if (!huy) setChiXem(k.batBuoc && !k.dangTrongCa);
      } catch {
        if (!huy) setChiXem(false);
      }
    };
    void tai();
    const id = window.setInterval(() => void tai(), CHU_KY_MS);
    return () => { huy = true; window.clearInterval(id); };
  }, [apDung]);

  return { chiXem };
}
```

`src/components/NgoaiCaBanner.tsx`:

```tsx
import { Lock } from 'lucide-react';

/** Banner chung cho mọi màn hình bảo vệ khi ngoài ca. */
export function NgoaiCaBanner() {
  return (
    <div role="status" className="badge badge-warning" style={{ display: 'flex', alignItems: 'center', gap: '.5rem', padding: '.6rem .9rem', fontSize: '.85rem' }}>
      <Lock className="w-4 h-4" /> Ngoài ca trực — chỉ xem. Các thao tác ghi bị khóa cho tới khi bạn vào ca (khẩn cấp vẫn tiếp nhận được).
    </div>
  );
}
```

- [ ] **Step 2: SecurityLayout + outlet** — trong `src/pages/security/shared.ts`, thêm `chiXem: boolean` vào kiểu `SecurityOutlet`. Trong `SecurityLayout.tsx`: `const { chiXem } = useTrongCa();`, hiển thị `{chiXem && <NgoaiCaBanner />}` ngay dưới tiêu đề/thanh làm mới, và thêm `chiXem` vào object truyền cho `<Outlet context={...} />`.

- [ ] **Step 3: Khóa nút ghi** — với mỗi nơi dưới đây, lấy `chiXem` (tab trong `SecurityLayout`: `const { chiXem } = useSecurityOutlet();` — nhiều tab đã gọi hook này cho `refreshKey`, chỉ thêm `chiXem` vào destructuring; trang ngoài layout: `const { chiXem } = useTrongCa();` và render `{chiXem && <NgoaiCaBanner />}` đầu trang), rồi thêm `|| chiXem` vào `disabled` của nút kích hoạt thao tác ghi (nút submit form, nút hành động trên dòng). Không khóa ô nhập/lọc/tìm kiếm (đọc). Không đụng `EmergencyAlertBar` (miễn).

| Nơi | Thao tác ghi (từ khảo sát) |
|---|---|
| `src/pages/security/KhachTab.tsx` | quét mã cổng (~:89), tạo khách vãng lai (~:104), duyệt/từ chối (~:132, ~:139), hủy (~:203) |
| `src/pages/security/GiaoHangTab.tsx` | ghi nhận đơn (~:79), giao cho cư dân (~:93), hủy (~:96) |
| `src/pages/security/CanhBaoTab.tsx` | xử lý / chuyển thành sự cố (~:39) |
| `src/pages/security/CuaTab.tsx` | chốt quét mặt (~:94), mở cửa (~:113, ~:151), sửa/bật tắt cửa (~:125, ~:135, ~:155) |
| `src/pages/security/TraCuuTab.tsx` | xác minh ra/vào (~:84) |
| `src/pages/security/SuCoTab.tsx` | tạo sự cố (~:25), cập nhật trạng thái (~:34) |
| `src/pages/QuetMatPage.tsx` | bắt đầu quét (vòng `identify` ~:304 ghi nhật ký — khóa nút bắt đầu quét), chốt cho vào/từ chối (~:388) |
| `src/pages/CameraManagementPage.tsx` | thêm/sửa (~:112), xóa (~:239) |

`TuanTraTab` đã tự khóa theo ca của phân công (Q2/Q4) — không sửa.

- [ ] **Step 4: Kiểm kiểu + build** — `npx tsc -b && npx vite build`, không `error TS`.

- [ ] **Step 5: Commit**

```bash
git add src
git commit -m "feat:[FE][Patrol] Ngoai ca chi xem: banner va khoa nut ghi tren man hinh bao ve"
```

---

### Task 4: Kiểm chứng đầu-cuối

- [ ] **Step 1:** Dựng stack worktree như sprint 3 Task 6 Step 1 (access-service của worktree trên `srp_tuantra_test`, `dev.sh up` cho phần còn lại — gateway của worktree có `ShiftGuardFilter`). `SMOKE PASS`.
- [ ] **Step 2: Ngoài ca** (đảm bảo `test.security` không có phân công phủ giờ hiện tại trong DB nháp):

```bash
G=localhost:8080/api/v1; J='Content-Type: application/json'; p(){ perl -e 'select undef,undef,undef,0.35'; }
login(){ curl -s -X POST localhost:8080/api/v1/identity/auth/login -H "$J" -d "{\"username\":\"$1\",\"password\":\"$2\"}" | jq -r .accessToken; }
S="Authorization: Bearer $(login test.security TestSrp@2026)"; p
curl -s $G/access/security/patrol/me/trong-ca -H "$S"; echo; p
curl -s -o /dev/null -w 'GET su co -> %{http_code}\n' $G/access/security/incidents -H "$S"; p
curl -s -w '\nPOST su co -> %{http_code}\n' -X POST $G/access/security/incidents -H "$S" -H "$J" -d '{"title":"x","incidentType":"KHAC","severity":"THAP","location":"x","description":"x"}'; p
curl -s -o /dev/null -w 'POST khach -> %{http_code}\n' -X POST $G/residence/visitors -H "$S" -H "$J" -d '{}'; p
curl -s -o /dev/null -w 'khan cap (mien, id gia) -> %{http_code}\n' -X POST $G/residence/emergencies/00000000-0000-0000-0000-000000000000/acknowledge -H "$S"; p
M="Authorization: Bearer $(login test.manager TestSrp@2026)"; p
curl -s -o /dev/null -w 'manager POST khach -> %{http_code}\n' -X POST $G/residence/visitors -H "$M" -H "$J" -d '{}'
```
Expected: `{"dangTrongCa":false,"batBuoc":true}`; GET `200`; POST sự cố `403` với detail `ban khong trong ca truc, chi xem duoc`; POST khách `403`; khẩn cấp KHÔNG `403` (404/400 vì id giả); manager POST khách không phải `403` do ca (400 vì body rỗng).
- [ ] **Step 3: Vào ca** — tạo khu vực + ca phủ giờ hiện tại + phân công `test.security` (như sprint 2 Task 12 Step 2), chờ tối đa 30 giây (cache gateway), POST sự cố lại → `201`/`200`.
- [ ] **Step 4: Cờ tắt** — dừng access-service của worktree, chạy lại với `PATROL_ENFORCE_SHIFT=false` (cùng lệnh khởi động có thêm biến), chờ 30 giây, xóa phân công vừa tạo (hoặc dùng tài khoản không có lịch) → POST sự cố không còn `403`.
- [ ] **Step 5: access-service chết** — dừng access-service, POST khách (residence) → `503` detail `khong kiem tra duoc ca truc, thu lai sau` (sau khi cache 30 giây hết hạn).
- [ ] **Step 6: Giao diện** — chạy lại access-service (cờ bật, không phân công), `SRP_USER=test.security SRP_PASS=TestSrp@2026 node .claude/skills/run-smart-apartment-platform/ui.mjs /security/su-co /tmp/srp-dev/shots/ngoai-ca.png`; mở ảnh: có banner "Ngoài ca trực — chỉ xem", nút tạo sự cố bị vô hiệu.
- [ ] **Step 7:** Trả lại bộ chạy chính, `smoke` PASS, push cả hai worktree (porcelain rỗng).
