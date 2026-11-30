package vn.edu.srp.agent.tools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static vn.edu.srp.agent.tools.QuanLyHoSoTools.CAN_HO;
import static vn.edu.srp.agent.tools.QuanLyHoSoTools.CU_DAN;
import static vn.edu.srp.agent.tools.QuanLyHoSoTools.HO;
import static vn.edu.srp.agent.tools.QuanLyHoSoTools.HOP_DONG;
import static vn.edu.srp.agent.tools.QuanLyHoSoTools.LICH;
import static vn.edu.srp.agent.tools.QuanLyHoSoTools.TIEN_ICH;
import static vn.edu.srp.agent.tools.QuanLyHoSoTools.XE;
import static vn.edu.srp.agent.tools.QuanLyHoSoTools.YEU_CAU;

import java.time.Instant;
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

class QuanLyHoSoToolsTest {

    static final String RID1 = "10000000-0000-0000-0000-000000000001", RID2 = "10000000-0000-0000-0000-000000000002",
            RID3 = "10000000-0000-0000-0000-000000000003", UID1 = "20000000-0000-0000-0000-000000000001";
    static final String AP1 = "30000000-0000-0000-0000-000000000001", HO1 = "40000000-0000-0000-0000-000000000001",
            LID = "50000000-0000-0000-0000-000000000001", V1 = "60000000-0000-0000-0000-000000000001",
            V2 = "60000000-0000-0000-0000-000000000002", Q1 = "70000000-0000-0000-0000-000000000001",
            S1 = "80000000-0000-0000-0000-000000000001", S2 = "80000000-0000-0000-0000-000000000002",
            F1 = "90000000-0000-0000-0000-000000000001", F2 = "90000000-0000-0000-0000-000000000002";

    PendingActionStore store = mock(PendingActionStore.class);
    GatewayClient gw = mock(GatewayClient.class);
    ObjectMapper om = new ObjectMapper();
    QuanLyHoSoTools tools = new QuanLyHoSoTools(store, gw);
    TurnContext turn = new TurnContext(new RequestUser(UUID.randomUUID(), Set.of("MANAGER"), Set.of(), "Bearer q"), "c1", 5);
    ToolContext ctx = new ToolContext(Map.of(ToolSupport.CONTEXT_KEY, turn));

    @BeforeEach
    void setUp() throws Exception {
        when(store.save(any(), anyLong())).thenAnswer(i -> {
            PendingAction p = i.getArgument(0);
            return new ActionCard(p.id(), p.tieuDe(), p.dongMoTa(), Instant.now().plusSeconds(600));
        });
        trang(CU_DAN, """
                [{"id":"%s","fullName":"Nguyễn Văn An","block":"A1","apartmentCode":"A1-101","phone":"0901234567","status":"ACTIVE","userId":"%s","dateOfBirth":"1990-05-01"},
                 {"id":"%s","fullName":"Trần Thị Bình","block":"A1","apartmentCode":"A1-102","phone":"0912345678","status":"ACTIVE","userId":null},
                 {"id":"%s","fullName":"Nguyễn Văn Anh","block":"B2","apartmentCode":"B2-201","phone":"0987654321","status":"MOVED_OUT","userId":null}]"""
                .formatted(RID1, UID1, RID2, RID3));
        trang(CAN_HO, """
                [{"id":"%s","code":"A1-101","block":"A1","floor":1,"areaSqm":70.5,"bedrooms":2,"bathrooms":2,"status":"OCCUPIED","monthlyFee":1200000,"residentNames":["Nguyễn Văn An"]},
                 {"id":"30000000-0000-0000-0000-000000000002","code":"A1-102","block":"A1","floor":1,"areaSqm":60,"bedrooms":2,"bathrooms":1,"status":"OCCUPIED","monthlyFee":1000000,"residentNames":["Trần Thị Bình"]}]"""
                .formatted(AP1));
        trang(HO, """
                [{"id":"%s","apartment":"A1-102","headName":"Trần Thị Bình","moveInDate":"2025-01-01","status":"APPROVED","members":[{"name":"Trần Thị Bình","isHead":true}]}]"""
                .formatted(HO1));
        when(gw.get(any(), eq(XE))).thenReturn(om.readTree("""
                [{"id":"%s","userId":"%s","ownerName":"Nguyễn Văn An","apartmentCode":"A1-101","vehicleType":"CAR","brand":"Kia","color":"Trắng","licensePlate":"51A-123.45","status":"PENDING","licensePlateColor":"WHITE"},
                 {"id":"%s","userId":"%s","ownerName":"Nguyễn Văn An","apartmentCode":"A1-101","vehicleType":"MOTORBIKE","licensePlate":"59B1-999.99","status":"APPROVED"}]"""
                .formatted(V1, UID1, V2, UID1)));
    }

    private void trang(String path, String items) throws Exception {
        when(gw.get(any(), eq(path + "?page=0&size=200"))).thenReturn(om.readTree("{\"items\":" + items + ",\"page\":0,\"size\":200,\"pages\":1}"));
    }

    private PendingAction theDaLuu() {
        var a = ArgumentCaptor.forClass(PendingAction.class);
        verify(store).save(a.capture(), anyLong());
        return a.getValue();
    }

    private void khongTaoThe(String out, String chua) {
        assertThat(out).contains("thieuThongTin").contains(chua);
        verify(store, never()).save(any(), anyLong());
    }

    private JsonNode lease(String status) throws Exception {
        return om.readTree("""
                {"id":"%s","apartmentCode":"A1-101","tenantResidentId":null,"tenantName":"Lê Thuê","tenantPhone":"0909000111",
                 "startDate":"2026-01-01","endDate":"2026-12-31","monthlyRent":8000000,"deposit":16000000,"status":"%s","note":"cu"}"""
                .formatted(LID, status));
    }

    // ---------------------------------------------------------------- doc

    @Test
    void timCuDanTheoTenKhongDauChiTraTruongCan() throws Exception {
        JsonNode out = om.readTree(tools.timCuDan("nguyen van an", ctx));
        assertThat(out.path("tong").asInt()).isEqualTo(2);
        assertThat(out.path("ketQua").get(0).path("id").asText()).isEqualTo(RID1);
        assertThat(out.path("ketQua").get(0).path("coTaiKhoan").asBoolean()).isTrue();
        assertThat(out.path("ketQua").get(0).has("idCard")).isFalse();
    }

    @Test
    void timCuDanTheoSdt() throws Exception {
        JsonNode out = om.readTree(tools.timCuDan("0912 345 678", ctx));
        assertThat(out.path("ketQua")).singleElement().satisfies(r -> assertThat(r.path("hoTen").asText()).isEqualTo("Trần Thị Bình"));
    }

    // ---------------------------------------------------------------- cu dan

    @Test
    void taoCuDanLayToaTuCanHo() {
        tools.soanTaoCuDan("Phạm Mới", "a1-101", "012345678901", "nữ", "0901 111 222", null, "2026-11-01", ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("POST");
        assertThat(a.path()).isEqualTo("/api/v1/residence/residents");
        assertThat(a.body().path("block").asText()).isEqualTo("A1");
        assertThat(a.body().path("apartmentCode").asText()).isEqualTo("A1-101");
        assertThat(a.body().path("gender").asText()).isEqualTo("FEMALE");
        assertThat(a.body().path("phone").asText()).isEqualTo("0901111222");
        assertThat(a.body().path("status").asText()).isEqualTo("ACTIVE");
        assertThat(a.body().path("joinDate").asText()).isEqualTo("2026-11-01");
    }

    @Test
    void taoCuDanSaiCccdHoacCanChuaCoThiKhongTaoThe() {
        khongTaoThe(tools.soanTaoCuDan("Phạm Mới", "A1-101", "123", "Nam", null, null, null, ctx), "CCCD");
        khongTaoThe(tools.soanTaoCuDan("Phạm Mới", "Z9-999", "012345678901", "Nam", null, null, null, ctx), "chưa có trong danh mục");
    }

    @Test
    void chuyenCuDanDiTheoSdt() {
        tools.soanSuaCuDan("0912345678", null, null, null, null, null, "chuyển đi", ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("PATCH");
        assertThat(a.path()).isEqualTo("/api/v1/residence/residents/" + RID2);
        assertThat(a.body().toString()).isEqualTo("{\"status\":\"MOVED_OUT\"}");
        assertThat(a.tieuDe()).isEqualTo("Chuyển cư dân đi");
    }

    @Test
    void doiCanCuDanGuiKemToa() {
        tools.soanSuaCuDan(RID1, null, "A1-102", null, null, null, null, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.body().path("apartmentCode").asText()).isEqualTo("A1-102");
        assertThat(a.body().path("block").asText()).isEqualTo("A1");
    }

    @Test
    void suaCuDanTenMoHoThiHoiLai() {
        String out = tools.soanSuaCuDan("Nguyễn Văn", "Tên Mới", null, null, null, null, null, ctx);
        khongTaoThe(out, "Có nhiều cư dân");
        assertThat(out).contains(RID1).contains(RID3);
    }

    @Test
    void dangKyTamTru() {
        tools.soanDangKyTamTru("Nguyễn Văn An", "2026-11-01", ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("POST");
        assertThat(a.path()).isEqualTo("/api/v1/residence/residents/" + RID1 + "/temporary-residence");
        assertThat(a.body().path("moveInDate").asText()).isEqualTo("2026-11-01");
    }

    @Test
    void dangKyTamTruCuDanDaChuyenDiThiTuChoi() {
        khongTaoThe(tools.soanDangKyTamTru(RID3, null, ctx), "đã chuyển đi");
    }

    // ---------------------------------------------------------------- can ho

    @Test
    void taoCanHoMacDinhToaTuMa() {
        tools.soanTaoCanHo("b3-1205", 12, 85.5, 3, 2, 1500000L, null, null, null, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("POST");
        assertThat(a.path()).isEqualTo("/api/v1/residence/apartments");
        assertThat(a.body().path("code").asText()).isEqualTo("B3-1205");
        assertThat(a.body().path("block").asText()).isEqualTo("B3");
        assertThat(a.body().path("areaSqm").decimalValue()).isEqualByComparingTo("85.5");
        assertThat(a.body().path("status").asText()).isEqualTo("VACANT");
        assertThat(a.body().path("monthlyFee").asLong()).isEqualTo(1500000L);
    }

    @Test
    void taoCanHoTrungMaHoacSaiMaThiKhongTaoThe() {
        khongTaoThe(tools.soanTaoCanHo("A1-101", 1, 50.0, 1, 1, 0L, null, null, null, ctx), "đã có trong danh mục");
        khongTaoThe(tools.soanTaoCanHo("A1101", 1, 50.0, 1, 1, 0L, null, null, null, ctx), "Mã căn");
    }

    @Test
    void suaCanHoBatBaoTriVaDoiPhi() {
        tools.soanSuaCanHo("A1-101", null, null, null, null, 1300000L, null, true, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("PATCH");
        assertThat(a.path()).isEqualTo("/api/v1/residence/apartments/" + AP1);
        assertThat(a.body().path("status").asText()).isEqualTo("MAINTENANCE");
        assertThat(a.body().path("monthlyFee").asLong()).isEqualTo(1300000L);
        assertThat(a.body().has("floor")).isFalse();
    }

    @Test
    void suaCanHoKhongCoGiThiHoiLai() {
        khongTaoThe(tools.soanSuaCanHo("A1-101", null, null, null, null, null, null, null, ctx), "Chưa có thông tin");
    }

    // ---------------------------------------------------------------- ho gia dinh

    @Test
    void lapHoChuHoLaCuDanCuaCanTuLayNgaySinh() {
        tools.soanTaoHoGiaDinh("A1-101", "nguyen van an", null, null, "2026-11-01", null, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("POST");
        assertThat(a.path()).isEqualTo("/api/v1/residence/households");
        assertThat(a.body().path("apartment").asText()).isEqualTo("A1-101");
        assertThat(a.body().path("status").asText()).isEqualTo("APPROVED");
        JsonNode m = a.body().path("members").get(0);
        assertThat(m.path("isHead").asBoolean()).isTrue();
        assertThat(m.path("relation").isNull()).isTrue();
        assertThat(m.path("residentId").asText()).isEqualTo(RID1);
        assertThat(m.path("dob").asText()).isEqualTo("1990-05-01");
        assertThat(m.path("phone").asText()).isEqualTo("0901234567");
    }

    @Test
    void lapHoKhiCanDaCoHoThiTuChoi() {
        khongTaoThe(tools.soanTaoHoGiaDinh("A1-102", "Trần Thị Bình", "1985-01-01", null, null, null, ctx), "đang có hộ");
    }

    @Test
    void lapHoChuHoNgoaiDanhBaPhaiCoNgaySinh() {
        khongTaoThe(tools.soanTaoHoGiaDinh("A1-101", "Người Lạ", null, null, null, null, ctx), "ngày sinh");
    }

    @Test
    void chuyenHoDiTheoMaCan() {
        tools.soanSuaHoGiaDinh("a1-102", "MOVED_OUT", null, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("PATCH");
        assertThat(a.path()).isEqualTo("/api/v1/residence/households/" + HO1);
        assertThat(a.body().toString()).isEqualTo("{\"status\":\"MOVED_OUT\"}");
    }

    @Test
    void suaHoSaiTrangThaiThiKhongTaoThe() {
        khongTaoThe(tools.soanSuaHoGiaDinh("A1-102", "XOA", null, ctx), "APPROVED, PENDING hoặc MOVED_OUT");
    }

    // ---------------------------------------------------------------- hop dong

    @Test
    void taoHopDongThue() {
        tools.soanTaoHopDongThue("A1-101", "Lê Thuê", "2026-12-01", "2027-11-30", 8000000L, null, "0909000111", null, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("POST");
        assertThat(a.path()).isEqualTo("/api/v1/residence/leases");
        assertThat(a.body().path("apartmentCode").asText()).isEqualTo("A1-101");
        assertThat(a.body().path("tenantName").asText()).isEqualTo("Lê Thuê");
        assertThat(a.body().path("deposit").asLong()).isZero();
        assertThat(a.body().has("tenantResidentId")).isFalse();
    }

    @Test
    void taoHopDongNgayNguocThiKhongTaoThe() {
        khongTaoThe(tools.soanTaoHopDongThue("A1-101", "Lê Thuê", "2027-01-01", "2026-01-01", 1L, null, null, null, ctx), "đến ngày");
    }

    @Test
    void giaHanHopDongTheoMaCanGopDuTruong() throws Exception {
        when(gw.get(any(), eq(GatewayClient.uri(HOP_DONG, "apartmentCode", "A1-101", "status", "ACTIVE"))))
                .thenReturn(om.createArrayNode().add(lease("ACTIVE")));
        tools.soanSuaHopDongThue("A1-101", "2027-12-31", null, null, null, null, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("PUT");
        assertThat(a.path()).isEqualTo("/api/v1/residence/leases/" + LID);
        assertThat(a.body().path("endDate").asText()).isEqualTo("2027-12-31");
        assertThat(a.body().path("startDate").asText()).isEqualTo("2026-01-01");
        assertThat(a.body().path("monthlyRent").asLong()).isEqualTo(8000000L);
        assertThat(a.body().path("deposit").asLong()).isEqualTo(16000000L);
        assertThat(a.body().path("tenantName").asText()).isEqualTo("Lê Thuê");
        assertThat(a.tieuDe()).isEqualTo("Gia hạn hợp đồng thuê");
    }

    @Test
    void suaHopDongDaChamDutThiTuChoi() throws Exception {
        when(gw.get(any(), eq(HOP_DONG + "/" + LID))).thenReturn(lease("TERMINATED"));
        khongTaoThe(tools.soanSuaHopDongThue(LID, "2027-12-31", null, null, null, null, ctx), "TERMINATED");
    }

    @Test
    void chamDutHopDong() throws Exception {
        when(gw.get(any(), eq(HOP_DONG + "/" + LID))).thenReturn(lease("ACTIVE"));
        tools.soanChamDutHopDong(LID, "2026-11-15", "Khách trả nhà sớm", ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("POST");
        assertThat(a.path()).isEqualTo("/api/v1/residence/leases/" + LID + "/terminate");
        assertThat(a.body().path("terminatedAt").asText()).isEqualTo("2026-11-15");
        assertThat(a.body().path("note").asText()).isEqualTo("Khách trả nhà sớm");
    }

    @Test
    void chamDutTruocNgayBatDauThiTuChoi() throws Exception {
        when(gw.get(any(), eq(HOP_DONG + "/" + LID))).thenReturn(lease("ACTIVE"));
        khongTaoThe(tools.soanChamDutHopDong(LID, "2025-06-01", null, ctx), "trước ngày bắt đầu");
    }

    // ---------------------------------------------------------------- phuong tien

    @Test
    void themXeChoCuDanCoTaiKhoan() {
        tools.soanThemPhuongTien("Nguyễn Văn An", "xe máy", "59c2-111.22", "Honda", null, null, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("POST");
        assertThat(a.path()).isEqualTo("/api/v1/residence/resident/admin/vehicles");
        assertThat(a.body().path("userId").asText()).isEqualTo(UID1);
        assertThat(a.body().path("vehicleType").asText()).isEqualTo("MOTORBIKE");
        assertThat(a.body().path("licensePlate").asText()).isEqualTo("59C2-111.22");
        assertThat(a.body().path("status").asText()).isEqualTo("PENDING");
    }

    @Test
    void themXeCuDanChuaCoTaiKhoanHoacTrungBienThiTuChoi() {
        khongTaoThe(tools.soanThemPhuongTien("Trần Thị Bình", "CAR", "30A-000.01", null, null, null, ctx), "chưa có tài khoản");
        khongTaoThe(tools.soanThemPhuongTien(RID1, "CAR", "51a12345", null, null, null, ctx), "đã đăng ký");
    }

    @Test
    void suaXeTheoBienSoGopTruongCu() {
        tools.soanSuaPhuongTien("51A 123 45", null, null, null, "Đen", null, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("PATCH");
        assertThat(a.path()).isEqualTo("/api/v1/residence/resident/admin/vehicles/" + V1);
        assertThat(a.body().path("userId").asText()).isEqualTo(UID1);
        assertThat(a.body().path("vehicleType").asText()).isEqualTo("CAR");
        assertThat(a.body().path("licensePlate").asText()).isEqualTo("51A-123.45");
        assertThat(a.body().path("brand").asText()).isEqualTo("Kia");
        assertThat(a.body().path("color").asText()).isEqualTo("Đen");
        assertThat(a.body().path("status").asText()).isEqualTo("PENDING");
    }

    @Test
    void suaXeKhongTimThayThiKhongTaoThe() {
        khongTaoThe(tools.soanSuaPhuongTien("99Z-000.00", null, null, null, "Đen", null, ctx), "Không tìm thấy phương tiện");
    }

    @Test
    void tuChoiXePhaiCoLyDoVaDuyetDungPath() {
        khongTaoThe(tools.soanDuyetPhuongTien(V1, false, null, ctx), "phải có lý do");
        tools.soanDuyetPhuongTien("51A-123.45", false, "Ảnh đăng ký mờ", ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("PATCH");
        assertThat(a.path()).isEqualTo("/api/v1/residence/resident/admin/vehicles/" + V1 + "/status");
        assertThat(a.body().path("status").asText()).isEqualTo("REJECTED");
        assertThat(a.body().path("reason").asText()).isEqualTo("Ảnh đăng ký mờ");
    }

    @Test
    void duyetXeDaDuyetRoiThiTuChoi() {
        khongTaoThe(tools.soanDuyetPhuongTien(V2, true, null, ctx), "không còn chờ duyệt");
    }

    // ---------------------------------------------------------------- yeu cau, lich, tien ich

    @Test
    void doiTrangThaiYeuCau() throws Exception {
        when(gw.get(any(), eq(YEU_CAU))).thenReturn(om.readTree("""
                [{"id":"%s","title":"Hỏng đèn","apartmentCode":"A1-101","status":"NEW"}]""".formatted(Q1)));
        khongTaoThe(tools.soanTrangThaiYeuCau(Q1, "DONE", null, ctx), "Không chuyển được");
        tools.soanTrangThaiYeuCau(Q1, "processing", "Đã cử thợ", ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("PATCH");
        assertThat(a.path()).isEqualTo("/api/v1/residence/resident/admin/requests/" + Q1);
        assertThat(a.body().path("status").asText()).isEqualTo("PROCESSING");
        assertThat(a.body().path("note").asText()).isEqualTo("Đã cử thợ");
    }

    @Test
    void huyLichBaoTri() throws Exception {
        when(gw.get(any(), eq(LICH))).thenReturn(om.readTree("""
                [{"id":"%s","loai":"CAT_NUOC","tieuDe":"Cắt nước","batDau":"2099-01-01T01:00:00Z","ketThuc":"2099-01-01T05:00:00Z","phamVi":"TOAN_TOA","huyLuc":null},
                 {"id":"%s","loai":"BAO_TRI","tieuDe":"Cũ","batDau":"2020-01-01T01:00:00Z","ketThuc":"2020-01-01T05:00:00Z","phamVi":"TOAN_TOA","huyLuc":null}]"""
                .formatted(S1, S2)));
        khongTaoThe(tools.soanHuyLichBaoTri(S2, ctx), "đã kết thúc");
        tools.soanHuyLichBaoTri(S1, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("POST");
        assertThat(a.path()).isEqualTo("/api/v1/residence/resident/admin/schedules/" + S1 + "/cancel");
    }

    private void tienIch() throws Exception {
        when(gw.get(any(), eq(TIEN_ICH))).thenReturn(om.readTree("""
                [{"id":"%s","name":"Hồ bơi","description":"Tầng 5","location":"Tòa A","openTime":"06:00:00","closeTime":"21:00:00","bookingRequired":true,"imageUrl":"/files/a.jpg","active":true},
                 {"id":"%s","name":"Phòng gym","openTime":"06:00:00","closeTime":"22:00:00","bookingRequired":false,"imageUrl":null,"active":false}]"""
                .formatted(F1, F2)));
    }

    @Test
    void suaGioTienIchGopDuTruong() throws Exception {
        tienIch();
        tools.soanSuaTienIch("ho boi", null, null, null, "7:00", null, null, null, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("PUT");
        assertThat(a.path()).isEqualTo("/api/v1/residence/resident/admin/facilities/" + F1);
        assertThat(a.body().path("openTime").asText()).isEqualTo("07:00");
        assertThat(a.body().path("closeTime").asText()).isEqualTo("21:00");
        assertThat(a.body().path("name").asText()).isEqualTo("Hồ bơi");
        assertThat(a.body().path("imageUrl").asText()).isEqualTo("/files/a.jpg");
        assertThat(a.body().path("bookingRequired").asBoolean()).isTrue();
    }

    @Test
    void ngungTienIchKemSuaThanhTheGom() throws Exception {
        tienIch();
        tools.soanSuaTienIch(F1, null, null, "Tòa B", null, null, null, false, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.loat()).extracting(PendingAction.Goi::method).containsExactly("PUT", "DELETE");
        assertThat(a.loat().get(1).path()).isEqualTo("/api/v1/residence/resident/admin/facilities/" + F1);
    }

    @Test
    void moLaiTienIchVaTienIchKhongAnhThiKhongSuaDuoc() throws Exception {
        tienIch();
        khongTaoThe(tools.soanSuaTienIch("Phòng gym", "Gym mới", null, null, null, null, null, null, ctx), "chưa có ảnh");
        tools.soanSuaTienIch("Phòng gym", null, null, null, null, null, null, true, ctx);
        PendingAction a = theDaLuu();
        assertThat(a.method()).isEqualTo("POST");
        assertThat(a.path()).isEqualTo("/api/v1/residence/resident/admin/facilities/" + F2 + "/activate");
    }

    @Test
    void docGioiTinhVaLoaiXe() {
        assertThat(QuanLyHoSoTools.gioiTinh("Nữ")).isEqualTo("FEMALE");
        assertThat(QuanLyHoSoTools.gioiTinh("khac")).isNull();
        assertThat(QuanLyHoSoTools.loaiXe("Ô tô")).isEqualTo("CAR");
        assertThat(QuanLyHoSoTools.loaiXe("xe đạp")).isEqualTo("BICYCLE");
    }
}
