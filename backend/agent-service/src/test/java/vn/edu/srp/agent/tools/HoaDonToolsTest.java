package vn.edu.srp.agent.tools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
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

class HoaDonToolsTest {

    static final String INV = "/api/v1/billing/invoices";
    /** Billing loc theo can/ky: tool chi con mot request cho moi lan tim. */
    static final java.net.URI A1_KY10 = java.net.URI.create(INV + "?size=1&page=0&apartmentCode=A1-101&period=2026-10");

    PendingActionStore store = mock(PendingActionStore.class);
    GatewayClient gw = mock(GatewayClient.class);
    ObjectMapper om = new ObjectMapper();
    HoaDonTools tools = new HoaDonTools(store, gw);
    TurnContext turn = new TurnContext(new RequestUser(UUID.randomUUID(), Set.of("MANAGER"), Set.of(), "Bearer x"), "c1", 10);
    ToolContext ctx = new ToolContext(Map.of(ToolSupport.CONTEXT_KEY, turn));
    UUID hdId = UUID.randomUUID();

    @BeforeEach
    void setUp() throws Exception {
        when(store.save(any(), anyLong())).thenAnswer(i -> {
            PendingAction p = i.getArgument(0);
            return new ActionCard(p.id(), p.tieuDe(), p.dongMoTa(), Instant.now().plusSeconds(600));
        });
        when(gw.get(any(), eq("/api/v1/billing/fee-types"))).thenReturn(om.readTree("""
                [{"code":"MANAGEMENT","name":"Phí quản lý","unit":"tháng","unitPrice":0,"active":true},
                 {"code":"ELECTRIC","name":"Tiền điện","unit":"kWh","unitPrice":3500,"active":true},
                 {"code":"PARKING","name":"Gửi xe","unit":"xe","unitPrice":100000,"active":false}]"""));
        when(gw.get(any(), eq(A1_KY10))).thenReturn(om.readTree("""
                {"items":[{"id":"%s","code":"INV-2026-0001","apartmentCode":"A1-101","period":"2026-10","status":"UNPAID",
                  "dueDate":"2026-10-15","totalAmount":1850000,"items":[],"payments":[{"amount":500000}]}],
                 "page":0,"size":1,"total":1,"pages":1}""".formatted(hdId)));
    }

    private PendingAction the() {
        var a = ArgumentCaptor.forClass(PendingAction.class);
        verify(store).save(a.capture(), anyLong());
        return a.getValue();
    }

    private void khongTaoThe(String out) {
        assertThat(out).contains("thieuThongTin");
        assertThat(turn.cards()).isEmpty();
        verify(store, never()).save(any(), anyLong());
    }

    // ---------------------------------------------------------------- doc

    @Test
    void traHoaDonLocTheoCanVaTinhConNo() throws Exception {
        when(gw.get(any(), eq(java.net.URI.create(INV + "?size=50&page=0&apartmentCode=a1-101&period=2026-10"))))
                .thenReturn(om.readTree("""
                {"items":[{"id":"%s","code":"INV-2026-0001","apartmentCode":"A1-101","period":"2026-10","status":"UNPAID",
                  "dueDate":"2026-10-15","totalAmount":1850000,"items":[],"payments":[{"amount":500000}]}],
                 "page":0,"size":50,"total":73,"pages":2}""".formatted(hdId)));
        JsonNode out = om.readTree(tools.traHoaDon("a1-101", "2026-10", null, ctx));
        // soHoaDon la TONG billing bao (total), khong phai so dong cua trang.
        assertThat(out.path("soHoaDon").asInt()).isEqualTo(73);
        assertThat(out.path("ghiChu").asText()).contains("50");
        JsonNode h = out.path("hoaDon").get(0);
        assertThat(h.path("id").asText()).isEqualTo(hdId.toString());
        assertThat(h.path("daThu").asLong()).isEqualTo(500000);
        assertThat(h.path("conNo").asLong()).isEqualTo(1350000);
    }

    @Test
    void traHoaDonTrangThaiSaiKhongGoiApi() {
        String out = tools.traHoaDon(null, null, "UNPAID,LINH_TINH", ctx);
        assertThat(out).contains("thieuThongTin");
        verify(gw, never()).get(any(), any(java.net.URI.class));
    }

    // ---------------------------------------------------------------- tao hoa don

    @Test
    void taoHoaDonSoanPostDungBody() {
        String out = tools.soanTaoHoaDon("C3-305", "2026-11", "2026-11-15", List.of(
                new HoaDonTools.Khoan("MANAGEMENT", null, 1_850_000L, null, null, null),
                new HoaDonTools.Khoan("electric", null, null, new BigDecimal("100"), new BigDecimal("150"), null)), "Kỳ đầu", ctx);
        assertThat(out).contains("đang chờ người dùng bấm Xác nhận");
        PendingAction a = the();
        assertThat(a.method()).isEqualTo("POST");
        assertThat(a.path()).isEqualTo(INV);
        assertThat(a.body().path("apartmentCode").asText()).isEqualTo("C3-305");
        assertThat(a.body().path("period").asText()).isEqualTo("2026-11");
        assertThat(a.body().path("dueDate").asText()).isEqualTo("2026-11-15");
        assertThat(a.body().path("note").asText()).isEqualTo("Kỳ đầu");
        JsonNode items = a.body().path("items");
        assertThat(items).hasSize(2);
        assertThat(items.get(0).path("feeTypeCode").asText()).isEqualTo("MANAGEMENT");
        assertThat(items.get(0).path("name").asText()).isEqualTo("Phí quản lý");
        assertThat(items.get(0).path("amount").asLong()).isEqualTo(1_850_000L);
        assertThat(items.get(1).path("feeTypeCode").asText()).isEqualTo("ELECTRIC");
        assertThat(items.get(1).path("chiSoMoi").decimalValue()).isEqualByComparingTo("150");
        assertThat(items.get(1).has("donGia")).isFalse();
        String dong = String.join("|", a.dongMoTa());
        assertThat(dong).contains("1.850.000đ").contains("50 kWh × 3.500đ = 175.000đ").contains("Tổng (dự kiến): 2.025.000đ");
    }

    @Test
    void taoHoaDonCanDaCoHoaDonKyDoKhongTaoThe() {
        khongTaoThe(tools.soanTaoHoaDon("A1-101", "2026-10", "2026-10-15",
                List.of(new HoaDonTools.Khoan("MANAGEMENT", null, 100L, null, null, null)), null, ctx));
    }

    @Test
    void taoHoaDonLoaiPhiDaTatHoacThieuChiSoKhongTaoThe() {
        String tat = tools.soanTaoHoaDon("C3-305", "2026-11", "2026-11-15",
                List.of(new HoaDonTools.Khoan("PARKING", null, 100000L, null, null, null)), null, ctx);
        String chiSo = tools.soanTaoHoaDon("C3-305", "2026-11", "2026-11-15",
                List.of(new HoaDonTools.Khoan("ELECTRIC", null, null, new BigDecimal("100"), null, null)), null, ctx);
        String ky = tools.soanTaoHoaDon("C3-305", "2026-13", "2026-11-15",
                List.of(new HoaDonTools.Khoan("MANAGEMENT", null, 1L, null, null, null)), null, ctx);
        assertThat(List.of(tat, chiSo, ky)).allSatisfy(o -> assertThat(o).contains("thieuThongTin"));
        verify(store, never()).save(any(), anyLong());
    }

    // ---------------------------------------------------------------- sua hoa don

    @Test
    void suaHoaDonTheoCanKySoanPatch() {
        tools.soanSuaHoaDon(null, "A1-101", "2026-10", "2026-10-30", "Gia hạn theo đề nghị", null, ctx);
        PendingAction a = the();
        assertThat(a.method()).isEqualTo("PATCH");
        assertThat(a.path()).isEqualTo(INV + "/" + hdId);
        assertThat(a.body().path("dueDate").asText()).isEqualTo("2026-10-30");
        assertThat(a.body().path("note").asText()).isEqualTo("Gia hạn theo đề nghị");
        assertThat(a.body().has("status")).isFalse();
        assertThat(String.join("|", a.dongMoTa())).contains("1.850.000đ").contains("15/10/2026 → 30/10/2026");
    }

    @Test
    void huyHoaDonTheoIdSoanPatchCancelled() throws Exception {
        when(gw.get(any(), eq(INV + "/" + hdId))).thenReturn(om.readTree(
                "{\"id\":\"" + hdId + "\",\"code\":\"INV-2026-0001\",\"apartmentCode\":\"A1-101\",\"period\":\"2026-10\",\"status\":\"OVERDUE\",\"totalAmount\":1850000}"));
        tools.soanSuaHoaDon(hdId.toString(), null, null, null, null, true, ctx);
        PendingAction a = the();
        assertThat(a.path()).isEqualTo(INV + "/" + hdId);
        assertThat(a.body().path("status").asText()).isEqualTo("CANCELLED");
        assertThat(a.tieuDe()).isEqualTo("Hủy hóa đơn");
    }

    @Test
    void suaHoaDonIdSaiHoacDaThanhToanKhongTaoThe() {
        String idSai = tools.soanSuaHoaDon("../fee-types/X", null, null, null, null, true, ctx);
        String daTra = tools.soanSuaHoaDon(null, "B2-202", "2026-10", null, null, true, ctx);
        String khongGi = tools.soanSuaHoaDon(null, "A1-101", "2026-10", null, null, null, ctx);
        assertThat(List.of(idSai, daTra, khongGi)).allSatisfy(o -> assertThat(o).contains("thieuThongTin"));
        verify(store, never()).save(any(), anyLong());
    }

    // ---------------------------------------------------------------- phat hanh, tu dong

    @Test
    void ghiNhanThanhToanTrongSoTienLaTraHetConNo() {
        tools.soanGhiNhanThanhToan(null, "A1-101", "2026-10", null, ctx);
        PendingAction a = the();
        assertThat(a.method()).isEqualTo("POST");
        assertThat(a.path()).isEqualTo(INV + "/" + hdId + "/payments");
        assertThat(a.body().path("amount").asLong()).isEqualTo(1350000);
        assertThat(String.join("|", a.dongMoTa())).contains("1.350.000đ (trả hết)");
    }

    @Test
    void ghiNhanThanhToanVuotConNoHoacDaTraKhongTaoThe() {
        khongTaoThe(tools.soanGhiNhanThanhToan(null, "A1-101", "2026-10", 2_000_000L, ctx));
        khongTaoThe(tools.soanGhiNhanThanhToan(null, "B2-202", "2026-10", null, ctx));
        khongTaoThe(tools.soanGhiNhanThanhToan(null, "A1-101", "2026-10", 0L, ctx));
    }

    @Test
    void phatHanhHangLoatSoanPostGenerate() {
        tools.soanPhatHanhHoaDon("2026-11", "2026-11-15", "A1-101, A1-102,A1-101", ctx);
        PendingAction a = the();
        assertThat(a.method()).isEqualTo("POST");
        assertThat(a.path()).isEqualTo(INV + "/generate");
        assertThat(a.body().path("period").asText()).isEqualTo("2026-11");
        assertThat(a.body().path("dueDate").asText()).isEqualTo("2026-11-15");
        assertThat(a.body().path("apartmentCodes")).hasSize(2);
    }

    @Test
    void phatHanhMoiCanKhongGuiDanhSachVaThieuHanThiKhongTaoThe() {
        khongTaoThe(tools.soanPhatHanhHoaDon("2026-11", null, null, ctx));
    }

    @Test
    void phatHanhMoiCanBoTruongApartmentCodes() {
        tools.soanPhatHanhHoaDon("2026-11", "2026-11-15", " ", ctx);
        assertThat(the().body().has("apartmentCodes")).isFalse();
    }

    @Test
    void chayTuDongSoanPostRunNow() throws Exception {
        when(gw.get(any(), eq(INV + "/auto-runs"))).thenReturn(om.readTree("[{\"period\":\"2020-01\",\"error\":null}]"));
        tools.soanChayHoaDonTuDong(ctx);
        PendingAction a = the();
        assertThat(a.method()).isEqualTo("POST");
        assertThat(a.path()).isEqualTo(INV + "/auto-runs/run-now");
        assertThat(a.body()).isNull();
    }

    @Test
    void chayTuDongKyNayDaChayThiKhongTaoThe() throws Exception {
        String ky = YearMonth.now(ZoneId.of("Asia/Ho_Chi_Minh")).toString();
        when(gw.get(any(), eq(INV + "/auto-runs"))).thenReturn(om.readTree(
                "[{\"period\":\"" + ky + "\",\"createdCount\":40,\"skippedCount\":2,\"error\":null}]"));
        khongTaoThe(tools.soanChayHoaDonTuDong(ctx));
    }

    // ---------------------------------------------------------------- don gia

    @Test
    void suaDonGiaSoanPutGiuTruongCu() {
        tools.soanSuaDonGia("electric", 3800L, null, null, null, ctx);
        PendingAction a = the();
        assertThat(a.method()).isEqualTo("PUT");
        assertThat(a.path()).isEqualTo("/api/v1/billing/fee-types/ELECTRIC");
        assertThat(a.body().path("name").asText()).isEqualTo("Tiền điện");
        assertThat(a.body().path("unit").asText()).isEqualTo("kWh");
        assertThat(a.body().path("unitPrice").asLong()).isEqualTo(3800);
        assertThat(a.body().path("active").asBoolean()).isTrue();
        assertThat(String.join("|", a.dongMoTa())).contains("3.500đ/kWh → 3.800đ/kWh");
    }

    @Test
    void suaDonGiaMaLaHoacGiaAmKhongTaoThe() {
        String ma = tools.soanSuaDonGia("GAS", 1000L, null, null, null, ctx);
        String am = tools.soanSuaDonGia("ELECTRIC", -1L, null, null, null, ctx);
        assertThat(List.of(ma, am)).allSatisfy(o -> assertThat(o).contains("thieuThongTin"));
        verify(store, never()).save(any(), anyLong());
    }

    @Test
    void schemaKhoanPhiChoLlmCoTruongTuyChon() throws Exception {
        var cb = java.util.Arrays.stream(org.springframework.ai.support.ToolCallbacks.from(tools))
                .filter(c -> c.getToolDefinition().name().equals("soan_tao_hoa_don")).findFirst().orElseThrow();
        JsonNode khoan = om.readTree(cb.getToolDefinition().inputSchema()).path("properties").path("cacKhoan").path("items");
        assertThat(khoan.path("properties").has("chiSoCu")).isTrue();
        assertThat(khoan.path("required").toString()).contains("loaiPhi").doesNotContain("chiSoCu").doesNotContain("ten");
    }

    @Test
    void tienHienDauChamNghin() {
        assertThat(HoaDonTools.tien(1_850_000)).isEqualTo("1.850.000đ");
        assertThat(HoaDonTools.tien(0)).isEqualTo("0đ");
    }
}
