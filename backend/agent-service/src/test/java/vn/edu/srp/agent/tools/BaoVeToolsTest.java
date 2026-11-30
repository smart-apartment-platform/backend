package vn.edu.srp.agent.tools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.model.ToolContext;
import vn.edu.srp.agent.client.GatewayClient;
import vn.edu.srp.agent.dto.RequestUser;
import vn.edu.srp.agent.dto.ActionCard;
import vn.edu.srp.agent.entity.PendingAction;
import vn.edu.srp.agent.repository.PendingActionStore;

class BaoVeToolsTest {

    static final String A = "/api/v1/access/security";
    static final String ME = A + "/patrol/me";
    static final String DON_MO = "/api/v1/residence/parcels?status=WAITING&status=REQUESTED&size=200";

    PendingActionStore store = mock(PendingActionStore.class);
    GatewayClient gw = mock(GatewayClient.class);
    ObjectMapper om = new ObjectMapper();
    BaoVeTools tools = new BaoVeTools(store, gw);
    TurnContext turn = new TurnContext(new RequestUser(UUID.randomUUID(), Set.of("SECURITY"), Set.of(), "Bearer x"), "c1", 20);
    ToolContext ctx = new ToolContext(Map.of(ToolSupport.CONTEXT_KEY, turn));

    // ------------------------------------------------------------ tien ich test

    private void luuThe() {
        when(store.save(any(), anyLong())).thenAnswer(i -> {
            PendingAction p = i.getArgument(0);
            return new ActionCard(p.id(), p.tieuDe(), p.dongMoTa(), Instant.now().plusSeconds(600));
        });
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

    private void tra(String path, String json) throws Exception {
        when(gw.get(any(), eq(path))).thenReturn(om.readTree(json));
    }

    private String dong(PendingAction p) {
        return String.join("|", p.dongMoTa());
    }

    private JsonNode caDangTruc(UUID pc, UUID d1, UUID d2, boolean trongCa, boolean daBanGiao) throws Exception {
        return om.readTree("""
                {"phanCong":{"id":"%s","ngay":"2026-11-11","caTrucTen":"Ca sáng","khuVucTen":"Sảnh A"},
                 "dangTrongCa":%s,"tongDiem":2,"daKiemTra":1,"daBanGiao":%s,
                 "diem":[{"diemId":"%s","ten":"Cổng chính","dangDung":true,"trangThai":"OK"},
                         {"diemId":"%s","ten":"Hầm xe","dangDung":true,"trangThai":null}]}
                """.formatted(pc, trongCa, daBanGiao, d1, d2));
    }

    // ------------------------------------------------------------ buu kien

    @Test
    void ghiNhanBuuKienMotNguoiKhopTaoTheDungBody() throws Exception {
        UUID rid = UUID.randomUUID();
        when(gw.get(any(), any(URI.class))).thenReturn(om.readTree(
                "[{\"residentId\":\"" + rid + "\",\"fullName\":\"Lê Văn A\",\"phone\":\"0901\",\"apartmentCode\":\"S1-101\"}]"));
        luuThe();
        tools.soanGhiNhanBuuKien("S1-101", null, 2, "Shopee", ctx);
        PendingAction p = the();
        assertThat(p.method()).isEqualTo("POST");
        assertThat(p.path()).isEqualTo("/api/v1/residence/parcels");
        assertThat(p.body().path("residentId").asText()).isEqualTo(rid.toString());
        assertThat(p.body().path("quantity").asInt()).isEqualTo(2);
        assertThat(p.body().path("note").asText()).isEqualTo("Shopee");
        assertThat(dong(p)).contains("Lê Văn A").contains("S1-101");
    }

    /** LLM gop ten + ma can thanh mot chuoi: API tim tra rong → tim theo ma can roi loc theo ten. */
    @Test
    void ghiNhanBuuKienTenKemMaCanVanTimRa() throws Exception {
        UUID an = UUID.randomUUID();
        when(gw.get(any(), any(URI.class))).thenAnswer(i -> {
            String q = java.net.URLDecoder.decode(i.getArgument(1, URI.class).getRawQuery(), java.nio.charset.StandardCharsets.UTF_8);
            return om.readTree(q.equals("query=S1-101")
                    ? "[{\"residentId\":\"" + an + "\",\"fullName\":\"Nguyễn Văn An\",\"apartmentCode\":\"S1-101\"},"
                      + "{\"residentId\":\"" + UUID.randomUUID() + "\",\"fullName\":\"Lê Thị B\",\"apartmentCode\":\"S1-101\"}]"
                    : "[]");
        });
        luuThe();
        tools.soanGhiNhanBuuKien("Nguyễn Văn An (căn S1-101)", null, 1, null, ctx);
        assertThat(the().body().path("residentId").asText()).isEqualTo(an.toString());
    }

    @Test
    void ghiNhanBuuKienNhieuNguoiKhopHoiLai() throws Exception {
        when(gw.get(any(), any(URI.class))).thenReturn(om.readTree(
                "[{\"residentId\":\"" + UUID.randomUUID() + "\",\"fullName\":\"Lê Văn A\",\"apartmentCode\":\"S1-101\"},"
                        + "{\"residentId\":\"" + UUID.randomUUID() + "\",\"fullName\":\"Lê Thị B\",\"apartmentCode\":\"S1-101\"}]"));
        String out = tools.soanGhiNhanBuuKien("S1-101", null, 1, null, ctx);
        khongTaoThe(out);
        assertThat(out).contains("Lê Văn A").contains("Lê Thị B");
        assertThat(tools.soanGhiNhanBuuKien("S1-101", null, 100, null, ctx)).contains("1 đến 99");
    }

    @Test
    void giaoBuuKienTheoMaCanGomMoiDon() throws Exception {
        UUID p1 = UUID.randomUUID(), p2 = UUID.randomUUID();
        tra(DON_MO, "{\"items\":[{\"id\":\"" + p1 + "\",\"residentName\":\"Lê Văn A\",\"apartmentCode\":\"S1-101\",\"quantity\":1,\"status\":\"WAITING\"},"
                + "{\"id\":\"" + p2 + "\",\"residentName\":\"Lê Văn A\",\"apartmentCode\":\"S1-101\",\"quantity\":2,\"status\":\"REQUESTED\"},"
                + "{\"id\":\"" + UUID.randomUUID() + "\",\"residentName\":\"Trần C\",\"apartmentCode\":\"S2-202\",\"quantity\":1,\"status\":\"WAITING\"}]}");
        luuThe();
        tools.soanGiaoBuuKien("s1-101", ctx);
        PendingAction p = the();
        assertThat(p.loat()).extracting(PendingAction.Goi::method).containsOnly("POST");
        assertThat(p.loat()).extracting(PendingAction.Goi::path).containsExactly(
                "/api/v1/residence/parcels/" + p1 + "/hand-over", "/api/v1/residence/parcels/" + p2 + "/hand-over");
    }

    @Test
    void giaoBuuKienKhongKhopKhongTaoThe() throws Exception {
        tra(DON_MO, "{\"items\":[]}");
        khongTaoThe(tools.soanGiaoBuuKien(UUID.randomUUID().toString(), ctx));
    }

    @Test
    void huyBuuKienChiDonDangCho() throws Exception {
        UUID p1 = UUID.randomUUID(), p2 = UUID.randomUUID();
        tra(DON_MO, "{\"items\":[{\"id\":\"" + p1 + "\",\"residentName\":\"A\",\"apartmentCode\":\"S1-101\",\"quantity\":1,\"status\":\"WAITING\"},"
                + "{\"id\":\"" + p2 + "\",\"residentName\":\"B\",\"apartmentCode\":\"S1-102\",\"quantity\":1,\"status\":\"REQUESTED\"}]}");
        luuThe();
        tools.soanHuyBuuKien(p1.toString(), ctx);
        PendingAction p = the();
        assertThat(p.method()).isEqualTo("POST");
        assertThat(p.path()).isEqualTo("/api/v1/residence/parcels/" + p1 + "/cancel");
        assertThat(p.body()).isNull();
    }

    @Test
    void huyBuuKienDaYeuCauMangLenHoacIdSaiKhongTaoThe() throws Exception {
        UUID p2 = UUID.randomUUID();
        tra(DON_MO, "{\"items\":[{\"id\":\"" + p2 + "\",\"status\":\"REQUESTED\"}]}");
        khongTaoThe(tools.soanHuyBuuKien(p2.toString(), ctx));
        khongTaoThe(tools.soanHuyBuuKien("../../identity/users", ctx));
    }

    // ------------------------------------------------------------ canh bao, khan cap

    @Test
    void xuLyCanhBaoHaiCach() throws Exception {
        UUID id = UUID.randomUUID();
        tra(A + "/alerts?trangThai=MOI&size=200", "[{\"id\":\"" + id + "\",\"loai\":\"NGUOI_LA\",\"mucDo\":\"CAO\",\"moTa\":\"Người lạ\",\"cong\":\"CONG_CHINH\",\"soLan\":3}]");
        luuThe();
        tools.soanXuLyCanhBao(id.toString(), false, "Đã kiểm tra", ctx);
        tools.soanXuLyCanhBao(id.toString(), true, null, ctx);
        var a = ArgumentCaptor.forClass(PendingAction.class);
        verify(store, org.mockito.Mockito.times(2)).save(a.capture(), anyLong());
        PendingAction xuLy = a.getAllValues().get(0), chuyen = a.getAllValues().get(1);
        assertThat(xuLy.method()).isEqualTo("PATCH");
        assertThat(xuLy.path()).isEqualTo(A + "/alerts/" + id + "/xu-ly");
        assertThat(xuLy.body().path("ghiChu").asText()).isEqualTo("Đã kiểm tra");
        assertThat(chuyen.method()).isEqualTo("POST");
        assertThat(chuyen.path()).isEqualTo(A + "/alerts/" + id + "/chuyen-su-co");
        assertThat(dong(chuyen)).contains("Người lạ").contains("CONG_CHINH");
    }

    @Test
    void xuLyCanhBaoKhongConMoiHoacGhiChuDaiKhongTaoThe() throws Exception {
        tra(A + "/alerts?trangThai=MOI&size=200", "[]");
        khongTaoThe(tools.soanXuLyCanhBao(UUID.randomUUID().toString(), false, null, ctx));
        khongTaoThe(tools.soanXuLyCanhBao(UUID.randomUUID().toString(), false, "x".repeat(BaoVeTools.GHI_CHU_CANH_BAO + 1), ctx));
        khongTaoThe(tools.soanXuLyCanhBao(UUID.randomUUID().toString(), null, null, ctx));
    }

    @Test
    void tiepNhanKhanCapChonCaMoiDuyNhat() throws Exception {
        UUID moi = UUID.randomUUID(), daNhan = UUID.randomUUID();
        tra("/api/v1/residence/emergencies/active", "[{\"id\":\"" + moi + "\",\"type\":\"FIRE\",\"status\":\"NEW\",\"apartmentCode\":\"S1-101\",\"createdAt\":\"2026-11-11T01:00:00Z\"},"
                + "{\"id\":\"" + daNhan + "\",\"type\":\"MEDICAL\",\"status\":\"ACKNOWLEDGED\",\"apartmentCode\":\"S2-202\",\"createdAt\":\"2026-11-11T00:00:00Z\"}]");
        luuThe();
        tools.soanXuLyKhanCap("TIEP_NHAN", null, null, ctx);
        PendingAction p = the();
        assertThat(p.method()).isEqualTo("POST");
        assertThat(p.path()).isEqualTo("/api/v1/residence/emergencies/" + moi + "/acknowledge");
        assertThat(dong(p)).contains("FIRE").contains("S1-101");
    }

    @Test
    void ketThucKhanCapGuiGhiChu() throws Exception {
        UUID daNhan = UUID.randomUUID();
        tra("/api/v1/residence/emergencies/active", "[{\"id\":\"" + daNhan + "\",\"type\":\"MEDICAL\",\"status\":\"ACKNOWLEDGED\",\"apartmentCode\":\"S2-202\"}]");
        luuThe();
        tools.soanXuLyKhanCap("ket_thuc", daNhan.toString(), "Đã đưa đi viện", ctx);
        PendingAction p = the();
        assertThat(p.path()).isEqualTo("/api/v1/residence/emergencies/" + daNhan + "/resolve");
        assertThat(p.body().path("note").asText()).isEqualTo("Đã đưa đi viện");
    }

    @Test
    void ketThucCaChuaTiepNhanKhongTaoThe() throws Exception {
        UUID moi = UUID.randomUUID();
        tra("/api/v1/residence/emergencies/active", "[{\"id\":\"" + moi + "\",\"status\":\"NEW\"}]");
        khongTaoThe(tools.soanXuLyKhanCap("KET_THUC", moi.toString(), null, ctx));
        khongTaoThe(tools.soanXuLyKhanCap("XOA", moi.toString(), null, ctx));
    }

    // ------------------------------------------------------------ cua, ra vao, nhan dien

    @Test
    void moCuaTheoTenTheGhiTenCua() throws Exception {
        UUID id = UUID.randomUUID();
        tra(A + "/doors", "[{\"id\":\"" + id + "\",\"ten\":\"Cửa sảnh A\",\"trangThai\":\"HOAT_DONG\",\"trucTuyen\":true,\"cameras\":[\"Cam sảnh\"]}]");
        luuThe();
        tools.soanMoCua("cua sanh a", "Khách quên thẻ", ctx);
        PendingAction p = the();
        assertThat(p.method()).isEqualTo("POST");
        assertThat(p.path()).isEqualTo(A + "/doors/" + id + "/open");
        assertThat(p.body().path("lyDo").asText()).isEqualTo("Khách quên thẻ");
        assertThat(dong(p)).contains("Cửa: Cửa sảnh A");
    }

    @Test
    void moCuaMatKetNoiKhongTaoThe() throws Exception {
        tra(A + "/doors", "[{\"id\":\"" + UUID.randomUUID() + "\",\"ten\":\"Cửa hầm\",\"trangThai\":\"HOAT_DONG\",\"trucTuyen\":false}]");
        khongTaoThe(tools.soanMoCua("Cửa hầm", null, ctx));
        khongTaoThe(tools.soanMoCua("Cửa không có", null, ctx));
    }

    @Test
    void ghiLuotRaVaoCuDanDeHeThongDoiChieu() {
        luuThe();
        tools.soanGhiLuotRaVao("resident", "012345678901", "in", null, null, null, null, ctx);
        PendingAction p = the();
        assertThat(p.method()).isEqualTo("POST");
        assertThat(p.path()).isEqualTo(A + "/access-events/verify");
        assertThat(p.body().path("subjectType").asText()).isEqualTo("RESIDENT");
        assertThat(p.body().path("identifier").asText()).isEqualTo("012345678901");
        assertThat(p.body().path("accessMethod").asText()).isEqualTo("ID_CARD");
        assertThat(p.body().path("direction").asText()).isEqualTo("IN");
        assertThat(p.body().path("decision").asText()).isEqualTo("ALLOWED");
        assertThat(dong(p)).contains("tự đối chiếu");
    }

    @Test
    void ghiLuotRaVaoSaiThamSoKhongTaoThe() {
        khongTaoThe(tools.soanGhiLuotRaVao("VISITOR", "ABC", "IN", null, null, null, null, ctx));
        khongTaoThe(tools.soanGhiLuotRaVao("STAFF", "NV01", "IN", null, null, true, null, ctx));
        khongTaoThe(tools.soanGhiLuotRaVao("STAFF", "NV01", "IN", "Minh", null, false, null, ctx));
        khongTaoThe(tools.soanGhiLuotRaVao("VEHICLE", "51A12345", "LEN", null, null, null, null, ctx));
    }

    @Test
    void chotNhanDienLuotDuyNhat() throws Exception {
        UUID pid = UUID.randomUUID();
        tra(A + "/face/pending", "[{\"pendingId\":\"" + pid + "\",\"subjectName\":\"Lê Văn A\",\"apartmentCode\":\"S1-101\",\"residentStatus\":\"MOVED_OUT\",\"gate\":\"CONG_CHINH\",\"direction\":\"IN\",\"similarity\":0.71,\"liveness\":0.9,\"lyDo\":\"độ giống thấp\"}]");
        luuThe();
        tools.soanChotNhanDien(true, null, ctx);
        PendingAction p = the();
        assertThat(p.method()).isEqualTo("POST");
        assertThat(p.path()).isEqualTo(A + "/face/confirm");
        assertThat(p.body().path("pendingId").asText()).isEqualTo(pid.toString());
        assertThat(p.body().path("allow").asBoolean()).isTrue();
        assertThat(dong(p)).contains("Lê Văn A").contains("MOVED_OUT").contains("độ giống thấp");
    }

    @Test
    void chotNhanDienNhieuLuotHoacThieuQuyetDinhKhongTaoThe() throws Exception {
        tra(A + "/face/pending", "[{\"pendingId\":\"" + UUID.randomUUID() + "\"},{\"pendingId\":\"" + UUID.randomUUID() + "\"}]");
        khongTaoThe(tools.soanChotNhanDien(true, null, ctx));
        khongTaoThe(tools.soanChotNhanDien(null, null, ctx));
    }

    @Test
    void khachVangLaiTaoTheDungBody() {
        luuThe();
        tools.soanKhachVangLai("Nguyễn B", "S1-101", "2026-11-11T09:00:00+07:00", "2026-11-11T11:00:00+07:00", "0909", "59A-12345", null, ctx);
        PendingAction p = the();
        assertThat(p.method()).isEqualTo("POST");
        assertThat(p.path()).isEqualTo("/api/v1/residence/visitors");
        assertThat(p.body().path("fullName").asText()).isEqualTo("Nguyễn B");
        assertThat(p.body().path("apartmentCode").asText()).isEqualTo("S1-101");
        assertThat(p.body().path("validFrom").asText()).isEqualTo("2026-11-11T02:00:00Z");
        assertThat(p.body().path("plateNumber").asText()).isEqualTo("59A-12345");
    }

    @Test
    void khachVangLaiThieuMaCanHoacSaiGioKhongTaoThe() {
        khongTaoThe(tools.soanKhachVangLai("Nguyễn B", " ", "2026-11-11T09:00:00+07:00", "2026-11-11T11:00:00+07:00", null, null, null, ctx));
        khongTaoThe(tools.soanKhachVangLai("Nguyễn B", "S1-101", "2026-11-11T11:00:00+07:00", "2026-11-11T09:00:00+07:00", null, null, null, ctx));
    }

    // ------------------------------------------------------------ ngoai ca

    @Test
    void baoVeNgoaiCaBiKhoaGhiThiBaoDungLyDo() throws Exception {
        tra(ME + "/trong-ca", "{\"dangTrongCa\":false,\"batBuoc\":true}");
        String out = tools.soanKhachVangLai("Nguyễn B", "S1-101", "2026-11-11T09:00:00+07:00", "2026-11-11T11:00:00+07:00", null, null, null, ctx);
        khongTaoThe(out);
        assertThat(out).contains("ngoài ca trực");
    }

    @Test
    void quanLyKhongBiKhoaCa() throws Exception {
        TurnContext ql = new TurnContext(new RequestUser(UUID.randomUUID(), Set.of("MANAGER"), Set.of("PARCEL_HANDLE"), "Bearer x"), "c1", 5);
        assertThat(tools.ngoaiCa(ql.user())).isNull();
        verify(gw, never()).get(any(), eq(ME + "/trong-ca"));
    }

    // ------------------------------------------------------------ tuan tra

    @Test
    void chamDiemTrongMacDinhMoiDiemChuaKiem() throws Exception {
        UUID pc = UUID.randomUUID(), d1 = UUID.randomUUID(), d2 = UUID.randomUUID();
        when(gw.get(any(), eq(ME + "/current"))).thenReturn(caDangTruc(pc, d1, d2, true, false));
        luuThe();
        tools.soanChamDiemTuanTra(null, null, ctx);
        PendingAction p = the();
        assertThat(p.method()).isEqualTo("PUT");
        assertThat(p.path()).isEqualTo(ME + "/assignments/" + pc + "/checkpoints/" + d2);
        assertThat(p.body().path("trangThai").asText()).isEqualTo("OK");
        assertThat(dong(p)).contains("Hầm xe").contains("Ca sáng");
    }

    @Test
    void chamNhieuDiemGomMotThe() throws Exception {
        UUID pc = UUID.randomUUID(), d1 = UUID.randomUUID(), d2 = UUID.randomUUID();
        when(gw.get(any(), eq(ME + "/current"))).thenReturn(caDangTruc(pc, d1, d2, true, false));
        luuThe();
        tools.soanChamDiemTuanTra("cong chinh, Hầm xe", "Bình thường", ctx);
        PendingAction p = the();
        assertThat(p.loat()).extracting(PendingAction.Goi::path).containsExactly(
                ME + "/assignments/" + pc + "/checkpoints/" + d1, ME + "/assignments/" + pc + "/checkpoints/" + d2);
        assertThat(p.loat().get(0).body().path("ghiChu").asText()).isEqualTo("Bình thường");
    }

    @Test
    void chamDiemNgoaiGioCaKhongTaoThe() throws Exception {
        when(gw.get(any(), eq(ME + "/current"))).thenReturn(caDangTruc(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), false, false));
        khongTaoThe(tools.soanChamDiemTuanTra(null, null, ctx));
    }

    @Test
    void banGiaoCaDangTruc() throws Exception {
        UUID pc = UUID.randomUUID();
        when(gw.get(any(), eq(ME + "/current"))).thenReturn(caDangTruc(pc, UUID.randomUUID(), UUID.randomUUID(), true, false));
        luuThe();
        tools.soanBanGiaoCa("Hầm xe đèn hỏng", ctx);
        PendingAction p = the();
        assertThat(p.method()).isEqualTo("POST");
        assertThat(p.path()).isEqualTo(ME + "/assignments/" + pc + "/handover");
        assertThat(p.body().path("ghiChu").asText()).isEqualTo("Hầm xe đèn hỏng");
        assertThat(dong(p)).contains("1/2 điểm");
    }

    @Test
    void banGiaoCaDaBanGiaoKhongTaoThe() throws Exception {
        when(gw.get(any(), eq(ME + "/current"))).thenReturn(caDangTruc(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), true, true));
        khongTaoThe(tools.soanBanGiaoCa(null, ctx));
    }

    @Test
    void nhanBanGiaoDuyNhat() throws Exception {
        UUID bg = UUID.randomUUID();
        tra(ME + "/handovers", "{\"daGiao\":[],\"choNhan\":[{\"id\":\"" + bg + "\",\"nguoiGiao\":\"Trần V\",\"caTruc\":\"Ca đêm\",\"khuVuc\":\"Sảnh A\",\"ngay\":\"2026-11-10\",\"giaoLuc\":\"2026-11-10T23:00:00Z\",\"coTheNhan\":true}]}");
        luuThe();
        tools.soanNhanBanGiao(null, ctx);
        PendingAction p = the();
        assertThat(p.method()).isEqualTo("POST");
        assertThat(p.path()).isEqualTo(ME + "/handovers/" + bg + "/receive");
        assertThat(dong(p)).contains("Trần V");
    }

    @Test
    void nhanBanGiaoKhongCoBienBanKhongTaoThe() throws Exception {
        tra(ME + "/handovers", "{\"daGiao\":[],\"choNhan\":[{\"id\":\"" + UUID.randomUUID() + "\",\"coTheNhan\":false}]}");
        khongTaoThe(tools.soanNhanBanGiao(null, ctx));
    }

    // ------------------------------------------------------------ tool doc

}
