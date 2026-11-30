package vn.edu.srp.agent.tools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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

class QuanTriToolsTest {

    static final String ADMIN_ID = "00000000-0000-0000-0000-00000000000a";
    static final String U1 = "11111111-1111-1111-1111-111111111111", U2 = "22222222-2222-2222-2222-222222222222";
    static final String KHU = "bbbbbbbb-0000-0000-0000-000000000001", KHU_TAT = "bbbbbbbb-0000-0000-0000-000000000002";
    static final String DIEM = "dddddddd-0000-0000-0000-000000000001";
    static final String CA = "aaaaaaaa-0000-0000-0000-000000000001";
    static final String CONG = "cccccccc-0000-0000-0000-000000000001", CAM_CONG = "cccccccc-0000-0000-0000-0000000000c1";
    static final String CUA1 = "eeeeeeee-0000-0000-0000-000000000001", CUA2 = "eeeeeeee-0000-0000-0000-000000000002";
    static final String CUA_VH = "eeeeeeee-0000-0000-0000-000000000003";
    static final String CAM = "ffffffff-0000-0000-0000-000000000001";
    static final String PATROL = "/api/v1/access/security/patrol/admin";

    PendingActionStore store = mock(PendingActionStore.class);
    GatewayClient gw = mock(GatewayClient.class);
    ObjectMapper om = new ObjectMapper();
    QuanTriTools tools = new QuanTriTools(store, gw);
    TurnContext turn = new TurnContext(new RequestUser(UUID.fromString(ADMIN_ID), Set.of("ADMIN", "MANAGER", "SECURITY"), Set.of(), "Bearer a"), "c1", 10);
    ToolContext ctx = new ToolContext(Map.of(ToolSupport.CONTEXT_KEY, turn));

    @BeforeEach
    void setUp() throws Exception {
        when(store.save(any(), anyLong())).thenAnswer(i -> {
            PendingAction p = i.getArgument(0);
            return new ActionCard(p.id(), p.tieuDe(), p.dongMoTa(), Instant.now().plusSeconds(600));
        });
        when(gw.get(any(), eq("/api/v1/identity/users?size=200&page=0"))).thenReturn(om.readTree("""
                {"items":[
                 {"id":"%s","username":"admin","fullName":"Quản Trị","roles":["ADMIN"],"enabled":true,"permissions":[],"aiAgentEnabled":true},
                 {"id":"%s","username":"baove01","fullName":"Lê Văn Bảo","roles":["SECURITY"],"enabled":true,"lockedUntil":"2026-11-11T10:00:00Z",
                  "permissions":["REQUEST_MANAGE"],"aiAgentEnabled":true,"aiDailyMessageLimit":50,"aiDailyTokenLimit":null},
                 {"id":"%s","username":"quanly01","fullName":"Trần Thu Quản","roles":["MANAGER"],"enabled":true,"permissions":[],"aiAgentEnabled":false}],
                 "page":0,"size":200,"total":3,"pages":1}""".formatted(ADMIN_ID, U1, U2)));
        when(gw.get(any(), eq("/api/v1/identity/permissions"))).thenReturn(om.readTree("""
                [{"code":"REQUEST_MANAGE","label":"Xử lý yêu cầu dịch vụ","grantableTo":["SECURITY"]},
                 {"code":"NOTIFICATION_SEND","label":"Gửi thông báo cư dân","grantableTo":["SECURITY"]},
                 {"code":"DOOR_CONTROL","label":"Mở cửa từ xa","grantableTo":["MANAGER"]}]"""));
        when(gw.get(any(), eq(PATROL + "/zones"))).thenReturn(om.readTree("""
                [{"id":"%s","ten":"Tòa S","moTa":"Sảnh và hành lang","dangDung":true,"soDiem":2},
                 {"id":"%s","ten":"Hầm cũ","moTa":null,"dangDung":false,"soDiem":0}]""".formatted(KHU, KHU_TAT)));
        when(gw.get(any(), eq(PATROL + "/zones/" + KHU + "/checkpoints"))).thenReturn(om.readTree("""
                [{"id":"%s","khuVucId":"%s","ten":"Cửa thoát hiểm","huongDan":"Kiểm khóa","thuTu":1,"dangDung":true},
                 {"id":"dddddddd-0000-0000-0000-000000000002","khuVucId":"%s","ten":"Phòng kỹ thuật","huongDan":null,"thuTu":4,"dangDung":true}]"""
                .formatted(DIEM, KHU, KHU)));
        when(gw.get(any(), eq(PATROL + "/shifts"))).thenReturn(om.readTree("""
                [{"id":"%s","ten":"Ca sáng","gioBatDau":"06:00:00","gioKetThuc":"14:00:00","quaDem":false,"dangDung":true}]""".formatted(CA)));
        when(gw.get(any(), eq("/api/v1/access/security/gates"))).thenReturn(om.readTree("""
                [{"id":"%s","ten":"Cổng chính","ma":"CONG-CHINH",
                  "door":{"id":"%s","deviceId":"door-01","ten":"Cổng chính","trangThai":"HOAT_DONG","trucTuyen":true,"ip":"10.0.0.5"},
                  "camera":{"id":"%s","ten":"Cam cổng","loai":"RTSP","rtspUrl":"rtsp://admin:***@10.0.0.9/stream","direction":"IN","trucTuyen":true}}]"""
                .formatted(CONG, CUA1, CAM_CONG)));
        when(gw.get(any(), eq("/api/v1/access/security/doors"))).thenReturn(om.readTree("""
                [{"id":"%s","deviceId":"door-01","ten":"Cổng chính","trangThai":"HOAT_DONG","trucTuyen":true,"firmware":"1.2","ip":"10.0.0.5"},
                 {"id":"%s","deviceId":"door-02","ten":null,"trangThai":"CHO_DUYET","trucTuyen":true},
                 {"id":"%s","deviceId":"door-03","ten":"Cửa hỏng","trangThai":"VO_HIEU","trucTuyen":false}]"""
                .formatted(CUA1, CUA2, CUA_VH)));
        when(gw.get(any(), eq("/api/v1/access/security/cameras"))).thenReturn(om.readTree("""
                [{"id":"%s","name":"Cam sảnh","location":"Sảnh A","status":"ONLINE","ipAddress":"10.0.1.2","resolution":"1080P",
                  "brand":"Hikvision","rtspUrl":"rtsp://u:***@10.0.1.2/s"}]""".formatted(CAM)));
    }

    private PendingAction theDaLuu() {
        var a = ArgumentCaptor.forClass(PendingAction.class);
        verify(store).save(a.capture(), anyLong());
        return a.getValue();
    }

    private void khongTaoThe(String out) {
        assertThat(out).contains("thieuThongTin");
        verify(store, never()).save(any(), anyLong());
    }

    private static String dong(PendingAction a) {
        return String.join("|", a.dongMoTa());
    }

    // ---------------------------------------------------------------- tai khoan

    @Test
    void chiTietTaiKhoanTheoTenDangNhap() {
        String out = tools.chiTietTaiKhoan("BAOVE01", ctx);
        assertThat(out).contains(U1).contains("REQUEST_MANAGE");
    }

    @Test
    void timTaiKhoanOTrangSauTrangDau() throws Exception {
        String u3 = UUID.randomUUID().toString();
        when(gw.get(any(), eq("/api/v1/identity/users?size=200&page=0"))).thenReturn(om.readTree("""
                {"items":[{"id":"%s","username":"admin","fullName":"Quản Trị","roles":["ADMIN"]}],"page":0,"size":200,"total":201,"pages":2}"""
                .formatted(ADMIN_ID)));
        when(gw.get(any(), eq("/api/v1/identity/users?size=200&page=1"))).thenReturn(om.readTree("""
                {"items":[{"id":"%s","username":"cudan201","fullName":"Phạm Thị Cuối","roles":["RESIDENT"]}],"page":1,"size":200,"total":201,"pages":2}"""
                .formatted(u3)));
        assertThat(tools.chiTietTaiKhoan("cudan201", ctx)).contains(u3);
        assertThat(tools.chiTietTaiKhoan("pham thi cuoi", ctx)).contains(u3);
    }

    @Test
    void suaTaiKhoanTheoHoTenKhongDauVaGoTamKhoa() {
        tools.soanSuaTaiKhoan("le van bao", null, "bao@srp.vn", "SECURITY, manager", true, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("PATCH");
        assertThat(a.path()).isEqualTo("/api/v1/identity/users/" + U1);
        assertThat(a.body().path("email").asText()).isEqualTo("bao@srp.vn");
        assertThat(a.body().path("roles").toString()).isEqualTo("[\"SECURITY\",\"MANAGER\"]");
        assertThat(a.body().path("enabled").asBoolean()).isTrue();
        assertThat(a.body().has("password")).isFalse();
        assertThat(a.body().has("fullName")).isFalse();
        assertThat(dong(a)).contains("gỡ tạm khóa đăng nhập").contains("SECURITY → SECURITY, MANAGER");
    }

    @Test
    void suaTaiKhoanVaiTroSaiHoacTuKhoaMinhThiKhongTaoThe() {
        khongTaoThe(tools.soanSuaTaiKhoan("baove01", null, null, "BAO_VE", null, ctx));
        khongTaoThe(tools.soanSuaTaiKhoan("admin", null, null, null, false, ctx));
        khongTaoThe(tools.soanSuaTaiKhoan("baove01", null, "khong-phai-email", null, null, ctx));
        khongTaoThe(tools.soanSuaTaiKhoan("baove01", null, null, null, null, ctx));
    }

    @Test
    void khoaTroLyAi() {
        tools.soanKhoaTroLyAi("baove01", true, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("POST");
        assertThat(a.path()).isEqualTo("/api/v1/identity/users/" + U1 + "/ai/lock");
        assertThat(a.body()).isNull();
    }

    @Test
    void moTroLyAiDaMoSanHoacThieuQuyetDinhThiKhongTaoThe() {
        khongTaoThe(tools.soanKhoaTroLyAi("baove01", false, ctx));
        khongTaoThe(tools.soanKhoaTroLyAi("baove01", null, ctx));
    }

    @Test
    void hanMucAiGiuTruongKhongDoiVaSoKhongVeTheoVaiTro() {
        tools.soanHanMucAi("baove01", null, 20000, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("PUT");
        assertThat(a.path()).isEqualTo("/api/v1/identity/users/" + U1 + "/ai/quota");
        assertThat(a.body().path("aiDailyMessageLimit").asInt()).isEqualTo(50);
        assertThat(a.body().path("aiDailyTokenLimit").asInt()).isEqualTo(20000);
        assertThat(dong(a)).contains("Token/ngày: theo vai trò → 20.000");
    }

    @Test
    void hanMucAiSoKhongThiGuiNull() {
        tools.soanHanMucAi("baove01", 0, null, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.body().get("aiDailyMessageLimit").isNull()).isTrue();
        assertThat(a.body().get("aiDailyTokenLimit").isNull()).isTrue();
    }

    @Test
    void hanMucAiAmHoacTrongThiKhongTaoThe() {
        khongTaoThe(tools.soanHanMucAi("baove01", -1, null, ctx));
        khongTaoThe(tools.soanHanMucAi("baove01", null, null, ctx));
    }

    @Test
    void datQuyenThemVaoTapHienCo() {
        tools.soanDatQuyen("baove01", "notification_send", null, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("PUT");
        assertThat(a.path()).isEqualTo("/api/v1/identity/users/" + U1 + "/permissions");
        assertThat(a.body().path("permissions").toString()).isEqualTo("[\"REQUEST_MANAGE\",\"NOTIFICATION_SEND\"]");
        assertThat(dong(a)).contains("Thêm: Gửi thông báo cư dân (NOTIFICATION_SEND)");
    }

    @Test
    void datQuyenBoHetThiGuiMangRong() {
        tools.soanDatQuyen("baove01", null, "REQUEST_MANAGE", ctx);
        assertThat(theDaLuu().body().path("permissions").isEmpty()).isTrue();
    }

    @Test
    void datQuyenSaiVaiTroHoacMaLaThiKhongTaoThe() {
        khongTaoThe(tools.soanDatQuyen("baove01", "DOOR_CONTROL", null, ctx));
        khongTaoThe(tools.soanDatQuyen("baove01", "XOA_HET", null, ctx));
        khongTaoThe(tools.soanDatQuyen("baove01", "REQUEST_MANAGE", null, ctx)); // da co san
    }

    // ---------------------------------------------------------------- tuan tra

    @Test
    void diemKiemTraTheoTenKhu() {
        assertThat(tools.diemKiemTra("toa s", ctx)).contains("Cửa thoát hiểm").contains("Tòa S");
    }

    @Test
    void taoKhuVuc() {
        tools.soanTaoKhuVuc(" Hầm B2 ", "Bãi xe", ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("POST");
        assertThat(a.path()).isEqualTo(PATROL + "/zones");
        assertThat(a.body().path("ten").asText()).isEqualTo("Hầm B2");
        assertThat(a.body().path("moTa").asText()).isEqualTo("Bãi xe");
    }

    @Test
    void taoKhuVucTenQuaDaiThiKhongTaoThe() {
        khongTaoThe(tools.soanTaoKhuVuc("x".repeat(101), null, ctx));
    }

    @Test
    void suaKhuVucGiuMoTaCu() {
        tools.soanSuaKhuVuc("Tòa S", "Tòa S1", null, null, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("PUT");
        assertThat(a.path()).isEqualTo(PATROL + "/zones/" + KHU);
        assertThat(a.body().path("ten").asText()).isEqualTo("Tòa S1");
        assertThat(a.body().path("moTa").asText()).isEqualTo("Sảnh và hành lang");
        assertThat(a.body().has("dangDung")).isFalse();
    }

    @Test
    void suaKhuVucKhongCoThayDoiThiKhongTaoThe() {
        khongTaoThe(tools.soanSuaKhuVuc("Tòa S", null, null, null, ctx));
    }

    @Test
    void xoaKhuVucNoiRoLaTat() {
        tools.soanXoaKhuVuc(KHU, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("DELETE");
        assertThat(a.path()).isEqualTo(PATROL + "/zones/" + KHU);
        assertThat(dong(a)).contains("TẮT khu, không xóa hẳn");
    }

    @Test
    void xoaKhuVucDaTatThiKhongTaoThe() {
        khongTaoThe(tools.soanXoaKhuVuc("Hầm cũ", ctx));
    }

    @Test
    void taoDiemKiemTraThuTuMacDinhCuoiDanhSach() {
        tools.soanTaoDiemKiemTra("Tòa S", "Sân thượng", null, null, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("POST");
        assertThat(a.path()).isEqualTo(PATROL + "/zones/" + KHU + "/checkpoints");
        assertThat(a.body().path("thuTu").asInt()).isEqualTo(5);
        assertThat(a.body().path("ten").asText()).isEqualTo("Sân thượng");
    }

    @Test
    void taoDiemTrungTenHoacKhuTatThiKhongTaoThe() {
        khongTaoThe(tools.soanTaoDiemKiemTra("Tòa S", "cua thoat hiem", null, null, ctx));
        khongTaoThe(tools.soanTaoDiemKiemTra("Hầm cũ", "Điểm mới", null, null, ctx));
    }

    @Test
    void suaDiemKiemTraGuiLaiTruongCu() {
        tools.soanSuaDiemKiemTra("Tòa S", "cửa thoát", null, 3, null, null, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("PUT");
        assertThat(a.path()).isEqualTo(PATROL + "/checkpoints/" + DIEM);
        assertThat(a.body().path("ten").asText()).isEqualTo("Cửa thoát hiểm");
        assertThat(a.body().path("huongDan").asText()).isEqualTo("Kiểm khóa");
        assertThat(a.body().path("thuTu").asInt()).isEqualTo(3);
    }

    @Test
    void suaDiemThuTuAmThiKhongTaoThe() {
        khongTaoThe(tools.soanSuaDiemKiemTra("Tòa S", "Cửa thoát hiểm", null, -2, null, null, ctx));
    }

    @Test
    void xoaDiemKiemTra() {
        tools.soanXoaDiemKiemTra("Tòa S", DIEM, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("DELETE");
        assertThat(a.path()).isEqualTo(PATROL + "/checkpoints/" + DIEM);
        assertThat(dong(a)).contains("TẮT điểm");
    }

    @Test
    void xoaDiemKhongTimThayThiKhongTaoThe() {
        khongTaoThe(tools.soanXoaDiemKiemTra("Tòa S", "Hồ bơi", ctx));
    }

    @Test
    void suaCaTrucDoiGioCanhBaoCaDaCoLich() {
        tools.soanSuaCaTruc("ca sang", null, "7:00", null, null, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("PUT");
        assertThat(a.path()).isEqualTo(PATROL + "/shifts/" + CA);
        assertThat(a.body().path("ten").asText()).isEqualTo("Ca sáng");
        assertThat(a.body().path("gioBatDau").asText()).isEqualTo("07:00");
        assertThat(a.body().path("gioKetThuc").asText()).isEqualTo("14:00");
        assertThat(dong(a)).contains("06:00–14:00 → 07:00–14:00").contains("tạo ca mới");
    }

    @Test
    void suaCaTrucGioTrungHoacSaiThiKhongTaoThe() {
        khongTaoThe(tools.soanSuaCaTruc("Ca sáng", null, "14:00", null, null, ctx));
        khongTaoThe(tools.soanSuaCaTruc("Ca sáng", null, "25:99", null, null, ctx));
    }

    @Test
    void xoaCaTruc() {
        tools.soanXoaCaTruc("Ca sáng", ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("DELETE");
        assertThat(a.path()).isEqualTo(PATROL + "/shifts/" + CA);
    }

    @Test
    void xoaCaKhongCoThiKhongTaoThe() {
        khongTaoThe(tools.soanXoaCaTruc("Ca đêm", ctx));
    }

    // ---------------------------------------------------------------- cong, cua, camera

    @Test
    void docCongCuaCameraKhongLoUrlRtsp() {
        String cong = tools.danhSachCongCua(ctx), cam = tools.danhSachCamera(ctx);
        assertThat(cong).contains("Cổng chính").contains("door-02").doesNotContain("rtsp").doesNotContain("***");
        assertThat(cam).contains("Cam sảnh").contains("\"coXemTrucTiep\":true").doesNotContain("rtsp");
    }

    @Test
    void taoCongGanCuaChoDuyetTheoMaThietBiVaCameraKiosk() {
        tools.soanTaoCong("Cổng phụ", "door-02", "Kiosk phụ", "out", ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("POST");
        assertThat(a.path()).isEqualTo("/api/v1/access/security/gates");
        assertThat(a.body().path("doorId").asText()).isEqualTo(CUA2);
        assertThat(a.body().path("camera").path("loai").asText()).isEqualTo("KIOSK");
        assertThat(a.body().path("camera").path("direction").asText()).isEqualTo("OUT");
        assertThat(a.body().path("camera").has("rtspUrl")).isFalse();
    }

    @Test
    void taoCongCuaDangGanCongKhacHoacVoHieuThiKhongTaoThe() {
        khongTaoThe(tools.soanTaoCong("Cổng phụ", "door-01", null, null, ctx));
        khongTaoThe(tools.soanTaoCong("Cổng phụ", "Cửa hỏng", null, null, ctx));
        khongTaoThe(tools.soanTaoCong("cổng chính", null, null, null, ctx));
        khongTaoThe(tools.soanTaoCong("Cổng phụ", null, "Kiosk", null, ctx));
    }

    @Test
    void suaCongGuiLaiCameraDaCheDeGiuMatKhau() {
        tools.soanSuaCong("CONG-CHINH", "Cổng chính A", null, null, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("PUT");
        assertThat(a.path()).isEqualTo("/api/v1/access/security/gates/" + CONG);
        assertThat(a.body().path("ten").asText()).isEqualTo("Cổng chính A");
        assertThat(a.body().path("doorId").asText()).isEqualTo(CUA1);
        assertThat(a.body().path("camera").path("id").asText()).isEqualTo(CAM_CONG);
        assertThat(a.body().path("camera").path("rtspUrl").asText()).isEqualTo("rtsp://admin:***@10.0.0.9/stream");
        assertThat(dong(a)).doesNotContain("rtsp");
    }

    @Test
    void suaCongGoCua() {
        tools.soanSuaCong("Cổng chính", null, null, true, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.body().get("doorId").isNull()).isTrue();
    }

    @Test
    void suaCongVuaGanVuaGoHoacKhongDoiThiKhongTaoThe() {
        khongTaoThe(tools.soanSuaCong("Cổng chính", null, "door-02", true, ctx));
        khongTaoThe(tools.soanSuaCong("Cổng chính", null, null, null, ctx));
    }

    @Test
    void suaCuaDuyetCuaChuaDatTen() {
        tools.soanSuaCua("door-02", "Cửa hầm", "hoat_dong", ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("PATCH");
        assertThat(a.path()).isEqualTo("/api/v1/access/security/doors/" + CUA2);
        assertThat(a.body().path("ten").asText()).isEqualTo("Cửa hầm");
        assertThat(a.body().path("trangThai").asText()).isEqualTo("HOAT_DONG");
    }

    @Test
    void suaCuaChiDoiTrangThaiGiuTenCu() {
        tools.soanSuaCua("Cổng chính", null, "VO_HIEU", ctx);
        PendingAction a = theDaLuu();
        assertThat(a.body().path("ten").asText()).isEqualTo("Cổng chính");
        assertThat(dong(a)).contains("không tự mở");
    }

    @Test
    void duyetCuaChuaCoTenHoacTrangThaiSaiThiKhongTaoThe() {
        khongTaoThe(tools.soanSuaCua("door-02", null, "HOAT_DONG", ctx));
        khongTaoThe(tools.soanSuaCua("door-02", null, "MO", ctx));
    }

    @Test
    void taoCameraKhongCoUrlRtsp() {
        tools.soanTaoCamera("Cam hầm", "Hầm B1", "10.0.1.3", "4k", "Dahua", null, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("POST");
        assertThat(a.path()).isEqualTo("/api/v1/access/security/cameras");
        assertThat(a.body().path("resolution").asText()).isEqualTo("4K");
        assertThat(a.body().path("status").asText()).isEqualTo("ONLINE");
        assertThat(a.body().has("rtspUrl")).isFalse();
    }

    @Test
    void taoCameraThieuHoacSaiDoPhanGiaiThiKhongTaoThe() {
        khongTaoThe(tools.soanTaoCamera("Cam hầm", "Hầm B1", "10.0.1.3", "8K", "Dahua", null, ctx));
        khongTaoThe(tools.soanTaoCamera("Cam hầm", null, "10.0.1.3", "4K", "Dahua", null, ctx));
    }

    @Test
    void suaCameraGiuTruongCuVaUrlDaChe() {
        tools.soanSuaCamera("cam sanh", null, null, null, null, null, "maintenance", ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("PATCH");
        assertThat(a.path()).isEqualTo("/api/v1/access/security/cameras/" + CAM);
        assertThat(a.body().path("status").asText()).isEqualTo("MAINTENANCE");
        assertThat(a.body().path("name").asText()).isEqualTo("Cam sảnh");
        assertThat(a.body().path("ipAddress").asText()).isEqualTo("10.0.1.2");
        assertThat(a.body().path("rtspUrl").asText()).isEqualTo("rtsp://u:***@10.0.1.2/s");
        assertThat(dong(a)).contains("ONLINE → MAINTENANCE").doesNotContain("rtsp");
    }

    @Test
    void suaCameraKhongThayDoiHoacTrangThaiSaiThiKhongTaoThe() {
        khongTaoThe(tools.soanSuaCamera("Cam sảnh", null, null, null, null, null, null, ctx));
        khongTaoThe(tools.soanSuaCamera("Cam sảnh", null, null, null, null, null, "HONG", ctx));
    }
}
