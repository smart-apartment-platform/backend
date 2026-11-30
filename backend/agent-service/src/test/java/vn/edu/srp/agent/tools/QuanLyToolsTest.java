package vn.edu.srp.agent.tools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.model.ToolContext;
import vn.edu.srp.agent.client.GatewayClient;
import vn.edu.srp.agent.dto.RequestUser;
import vn.edu.srp.agent.dto.ActionCard;
import vn.edu.srp.agent.entity.PendingAction;
import vn.edu.srp.agent.repository.PendingActionStore;

class QuanLyToolsTest {

    static final String BV1 = "11111111-1111-1111-1111-111111111111", BV2 = "22222222-2222-2222-2222-222222222222";
    static final String CA_SANG = "aaaaaaaa-0000-0000-0000-000000000001", KHU_S = "bbbbbbbb-0000-0000-0000-000000000001";
    static final String KHU_HAM = "bbbbbbbb-0000-0000-0000-000000000002";

    PendingActionStore store = mock(PendingActionStore.class);
    GatewayClient gw = mock(GatewayClient.class);
    ObjectMapper om = new ObjectMapper();
    QuanLyTools tools = new QuanLyTools(store, gw);
    TurnContext turn = new TurnContext(new RequestUser(UUID.randomUUID(), Set.of("MANAGER"), Set.of("PATROL_CONFIG"), "Bearer q"), "c1", 5);
    ToolContext ctx = new ToolContext(Map.of(ToolSupport.CONTEXT_KEY, turn));

    @BeforeEach
    void setUp() throws Exception {
        when(store.save(any(), anyLong())).thenAnswer(i -> {
            PendingAction p = i.getArgument(0);
            return new ActionCard(p.id(), p.tieuDe(), p.dongMoTa(), Instant.now().plusSeconds(600));
        });
        when(gw.get(any(), eq("/api/v1/identity/staff"))).thenReturn(om.readTree("""
                [{"id":"%s","fullName":"Lê Văn Bảo","roles":["SECURITY"]},
                 {"id":"%s","fullName":"Phạm Minh Vệ","roles":["SECURITY"]},
                 {"id":"33333333-3333-3333-3333-333333333333","fullName":"Trần Thu Quản","roles":["MANAGER"]}]""".formatted(BV1, BV2)));
        when(gw.get(any(), eq("/api/v1/access/security/patrol/admin/shifts"))).thenReturn(om.readTree("""
                [{"id":"%s","ten":"Ca sáng (seed)","gioBatDau":"06:00:00","gioKetThuc":"14:00:00","dangDung":true},
                 {"id":"aaaaaaaa-0000-0000-0000-000000000002","ten":"Ca chiều (seed)","gioBatDau":"14:00:00","gioKetThuc":"22:00:00","dangDung":true}]""".formatted(CA_SANG)));
        when(gw.get(any(), eq("/api/v1/access/security/patrol/admin/zones"))).thenReturn(om.readTree("""
                [{"id":"%s","ten":"Tòa S","dangDung":true},{"id":"%s","ten":"Hầm xe B1","dangDung":true}]""".formatted(KHU_S, KHU_HAM)));
    }

    private PendingAction theDaLuu() {
        var a = ArgumentCaptor.forClass(PendingAction.class);
        verify(store).save(a.capture(), anyLong());
        return a.getValue();
    }

    @Test
    void phanCongNhieuNgayTheoTenKhongDauGomMotTheVaBoQuaNgayDaCo() throws Exception {
        // 2026-11-16 la T2. Da co: T2 cung khu (bo qua), T4 o khu khac (trung ca, bo qua).
        when(gw.get(any(), startsWith("/api/v1/access/security/patrol/admin/assignments?from=2026-11-16&to=2026-11-22"))).thenReturn(om.readTree("""
                [{"id":"p1","ngay":"2026-11-16","caTrucId":"%1$s","khuVucId":"%2$s","khuVucTen":"Tòa S","baoVeId":"%3$s"},
                 {"id":"p2","ngay":"2026-11-18","caTrucId":"%1$s","khuVucId":"%4$s","khuVucTen":"Hầm xe B1","baoVeId":"%3$s"}]"""
                .formatted(CA_SANG, KHU_S, BV2, KHU_HAM)));

        String out = tools.soanPhanCongCaTruc("pham minh ve", "ca sang", "toa s", "2026-11-16", "2026-11-22", "T2,T4,T6,CN", ctx);

        assertThat(out).contains("đang chờ người dùng bấm Xác nhận");
        PendingAction a = theDaLuu();
        assertThat(a.loat()).extracting(PendingAction.Goi::moTa).containsExactly("20/11/2026", "22/11/2026");
        assertThat(a.loat()).allSatisfy(g -> {
            assertThat(g.method()).isEqualTo("POST");
            assertThat(g.path()).isEqualTo("/api/v1/access/security/patrol/admin/assignments");
            assertThat(g.body().path("baoVeId").asText()).isEqualTo(BV2);
            assertThat(g.body().path("baoVeTen").asText()).isEqualTo("Phạm Minh Vệ");
            assertThat(g.body().path("caTrucId").asText()).isEqualTo(CA_SANG);
            assertThat(g.body().path("khuVucId").asText()).isEqualTo(KHU_S);
        });
        assertThat(String.join("|", a.dongMoTa())).contains("Bỏ qua (đã có): 16/11/2026").contains("18/11/2026 (đang ở Hầm xe B1)");
    }

    @Test
    void tenMoHoThiHoiLaiKhongTaoThe() {
        String out = tools.soanPhanCongCaTruc("a", "Ca sáng", "Tòa S", "2026-11-16", null, null, ctx);
        assertThat(out).contains("thieuThongTin").contains("Có nhiều bảo vệ");
        verify(store, never()).save(any(), anyLong());
    }

    @Test
    void quanLyKhongPhaiBaoVeThiKhongNhan() {
        String out = tools.soanPhanCongCaTruc("Trần Thu Quản", "Ca sáng", "Tòa S", "2026-11-16", null, null, ctx);
        assertThat(out).contains("Không tìm thấy bảo vệ");
    }

    @Test
    void khoangNgayQuaDaiBiTuChoi() {
        String out = tools.soanPhanCongCaTruc("Lê Văn Bảo", "Ca sáng", "Tòa S", "2026-11-01", "2026-12-15", null, ctx);
        assertThat(out).contains("không quá 31 ngày");
        verify(store, never()).save(any(), anyLong());
    }

    @Test
    void huyPhanCongChiLayLuotCuaBaoVeDo() throws Exception {
        when(gw.get(any(), startsWith("/api/v1/access/security/patrol/admin/assignments?from=2026-11-16&to=2026-11-17"))).thenReturn(om.readTree("""
                [{"id":"p1","ngay":"2026-11-16","caTrucId":"%1$s","caTrucTen":"Ca sáng (seed)","khuVucTen":"Tòa S","baoVeId":"%2$s"},
                 {"id":"p2","ngay":"2026-11-17","caTrucId":"%1$s","caTrucTen":"Ca sáng (seed)","khuVucTen":"Tòa S","baoVeId":"%3$s"}]"""
                .formatted(CA_SANG, BV1, BV2)));
        tools.soanHuyPhanCongCa("Lê Văn Bảo", "2026-11-16", "2026-11-17", null, null, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.loat()).singleElement().satisfies(g -> {
            assertThat(g.method()).isEqualTo("DELETE");
            assertThat(g.path()).endsWith("/assignments/p1");
        });
    }

    @Test
    void huyPhanCongLocTheoKhuVuc() throws Exception {
        when(gw.get(any(), startsWith("/api/v1/access/security/patrol/admin/assignments?from=2026-11-22&to=2026-11-23"))).thenReturn(om.readTree("""
                [{"id":"p1","ngay":"2026-11-22","caTrucId":"%1$s","caTrucTen":"Ca sáng (seed)","khuVucId":"%2$s","khuVucTen":"Hầm xe B1","baoVeId":"%4$s"},
                 {"id":"p2","ngay":"2026-11-23","caTrucId":"%1$s","caTrucTen":"Ca sáng (seed)","khuVucId":"%3$s","khuVucTen":"Tòa S","baoVeId":"%4$s"}]"""
                .formatted(CA_SANG, KHU_HAM, KHU_S, BV2)));
        tools.soanHuyPhanCongCa("Phạm Minh Vệ", "2026-11-22", "2026-11-23", null, "ham xe", ctx);
        assertThat(theDaLuu().loat()).singleElement().satisfies(g -> assertThat(g.path()).endsWith("/assignments/p1"));
    }

    @Test
    void tuChoiKhachPhaiCoLyDo() {
        String out = tools.soanDuyetKhach(UUID.randomUUID().toString(), false, null, ctx);
        assertThat(out).contains("phải có lý do");
        verify(store, never()).save(any(), anyLong());
    }

    @Test
    void taoCaQuaDemGhiRoTrenThe() {
        tools.soanTaoCaTruc("Ca đêm", "22:00", "6:00", ctx);
        PendingAction a = theDaLuu();
        assertThat(a.body().path("gioKetThuc").asText()).isEqualTo("06:00");
        assertThat(String.join("|", a.dongMoTa())).contains("(qua đêm)");
    }

    @Test
    void docCacThu() {
        assertThat(QuanLyTools.cacThu("T2, thứ 4, CN")).containsExactlyInAnyOrder(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.SUNDAY);
        assertThat(QuanLyTools.cacThu("T9")).isNull();
        assertThat(QuanLyTools.cacThu(null)).hasSize(7);
    }
}
