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
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.model.ToolContext;
import vn.edu.srp.agent.client.GatewayClient;
import vn.edu.srp.agent.dto.RequestUser;
import vn.edu.srp.agent.dto.ActionCard;
import vn.edu.srp.agent.entity.PendingAction;
import vn.edu.srp.agent.repository.PendingActionStore;

class CuDanToolsTest {

    static final String R = "/api/v1/residence";
    PendingActionStore store = mock(PendingActionStore.class);
    GatewayClient gw = mock(GatewayClient.class);
    ObjectMapper om = new ObjectMapper();
    CuDanTools tools = new CuDanTools(store, gw);
    TurnContext turn = new TurnContext(new RequestUser(UUID.randomUUID(), Set.of("RESIDENT"), Set.of(), "Bearer x"), "c1", 20);
    ToolContext ctx = new ToolContext(Map.of(ToolSupport.CONTEXT_KEY, turn));
    UUID id = UUID.randomUUID();

    // ---------------------------------------------------------------- tien ich test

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

    private String dong() {
        return String.join("|", turn.cards().get(0).dongMoTa());
    }

    // ---------------------------------------------------------------- huy khach

    @Test
    void huyKhachPatchDungPath() throws Exception {
        tra(R + "/visitors/toi?size=200", "{\"items\":[{\"id\":\"" + id + "\",\"fullName\":\"Minh\",\"status\":\"HIEU_LUC\","
                + "\"validFrom\":\"2026-11-12T12:00:00Z\",\"validTo\":\"2026-11-12T15:00:00Z\"}]}");
        luuThe();
        tools.soanHuyKhach(id.toString(), ctx);
        PendingAction p = the();
        assertThat(p.method()).isEqualTo("PATCH");
        assertThat(p.path()).isEqualTo(R + "/visitors/" + id + "/huy");
        assertThat(p.body()).isNull();
        assertThat(dong()).contains("Khách: Minh").contains("19:00 12/11/2026");
    }

    @Test
    void huyKhachIdSaiHoacDaHuyKhongTaoThe() throws Exception {
        khongTaoThe(tools.soanHuyKhach("../admin", ctx));
        tra(R + "/visitors/toi?size=200", "{\"items\":[{\"id\":\"" + id + "\",\"fullName\":\"Minh\",\"status\":\"DA_HUY\"}]}");
        khongTaoThe(tools.soanHuyKhach(id.toString(), ctx));
    }

    // ---------------------------------------------------------------- yeu cau

    @Test
    void huyYeuCauDelete() throws Exception {
        tra(R + "/resident/requests", "[{\"id\":\"" + id + "\",\"title\":\"Rò nước\",\"category\":\"NUOC\",\"status\":\"NEW\"}]");
        luuThe();
        tools.soanHuyYeuCau(id.toString(), ctx);
        PendingAction p = the();
        assertThat(p.method()).isEqualTo("DELETE");
        assertThat(p.path()).isEqualTo(R + "/resident/requests/" + id);
        assertThat(dong()).contains("Rò nước");
    }

    @Test
    void huyYeuCauDangXuLyKhongTaoThe() throws Exception {
        tra(R + "/resident/requests", "[{\"id\":\"" + id + "\",\"title\":\"Rò nước\",\"status\":\"PROCESSING\"}]");
        khongTaoThe(tools.soanHuyYeuCau(id.toString(), ctx));
    }

    @Test
    void danhGiaYeuCauPostRating() throws Exception {
        tra(R + "/resident/requests", "[{\"id\":\"" + id + "\",\"title\":\"Rò nước\",\"status\":\"DONE\",\"rating\":null}]");
        luuThe();
        tools.soanDanhGiaYeuCau(id.toString(), 5, " Sửa nhanh ", ctx);
        PendingAction p = the();
        assertThat(p.method()).isEqualTo("POST");
        assertThat(p.path()).isEqualTo(R + "/resident/requests/" + id + "/rating");
        assertThat(p.body().path("rating").asInt()).isEqualTo(5);
        assertThat(p.body().path("comment").asText()).isEqualTo("Sửa nhanh");
    }

    @Test
    void danhGiaSaiSaoHoacDaDanhGiaKhongTaoThe() throws Exception {
        khongTaoThe(tools.soanDanhGiaYeuCau(id.toString(), 6, null, ctx));
        khongTaoThe(tools.soanDanhGiaYeuCau(id.toString(), 4, "x".repeat(CuDanTools.GHI_CHU_DANH_GIA + 1), ctx));
        tra(R + "/resident/requests", "[{\"id\":\"" + id + "\",\"title\":\"Rò nước\",\"status\":\"DONE\",\"rating\":3}]");
        khongTaoThe(tools.soanDanhGiaYeuCau(id.toString(), 4, null, ctx));
    }

    // ---------------------------------------------------------------- dat tien ich

    @Test
    void huyDatTienIchDelete() throws Exception {
        tra(R + "/resident/bookings", "[{\"id\":\"" + id + "\",\"facility\":\"Hồ bơi\",\"date\":\"2026-11-20\","
                + "\"startTime\":\"18:00:00\",\"endTime\":\"19:00:00\",\"status\":\"CONFIRMED\"}]");
        luuThe();
        tools.soanHuyDatTienIch(id.toString(), ctx);
        PendingAction p = the();
        assertThat(p.method()).isEqualTo("DELETE");
        assertThat(p.path()).isEqualTo(R + "/resident/bookings/" + id);
        assertThat(dong()).contains("Hồ bơi").contains("20/11/2026, 18:00–19:00");
    }

    @Test
    void huyDatTienIchLaHoacDaHuyKhongTaoThe() throws Exception {
        tra(R + "/resident/bookings", "[{\"id\":\"" + id + "\",\"facility\":\"Hồ bơi\",\"status\":\"CANCELLED\"}]");
        khongTaoThe(tools.soanHuyDatTienIch(id.toString(), ctx));
        khongTaoThe(tools.soanHuyDatTienIch(UUID.randomUUID().toString(), ctx));
    }

    // ---------------------------------------------------------------- thong bao

    @Test
    void danhDauDaDocMotVaTatCa() throws Exception {
        UUID khac = UUID.randomUUID();
        tra(R + "/resident/notifications", "[{\"id\":\"" + id + "\",\"title\":\"Cắt nước\",\"read\":false},"
                + "{\"id\":\"" + khac + "\",\"title\":\"Họp\",\"read\":false}]");
        luuThe();
        tools.soanDanhDauDaDoc(id.toString(), ctx);
        tools.soanDanhDauDaDoc(null, ctx);
        var a = ArgumentCaptor.forClass(PendingAction.class);
        verify(store, org.mockito.Mockito.times(2)).save(a.capture(), anyLong());
        assertThat(a.getAllValues().get(0).path()).isEqualTo(R + "/resident/notifications/" + id + "/read");
        assertThat(a.getAllValues().get(1).path()).isEqualTo(R + "/resident/notifications/read-all");
        assertThat(a.getAllValues()).allSatisfy(p -> assertThat(p.method()).isEqualTo("POST"));
        assertThat(String.join("|", turn.cards().get(1).dongMoTa())).contains("2 thông báo");
    }

    @Test
    void danhDauDaDocKhiDaDocHetKhongTaoThe() throws Exception {
        tra(R + "/resident/notifications", "[{\"id\":\"" + id + "\",\"title\":\"Cắt nước\",\"read\":true}]");
        khongTaoThe(tools.soanDanhDauDaDoc(null, ctx));
        khongTaoThe(tools.soanDanhDauDaDoc(id.toString(), ctx));
        khongTaoThe(tools.soanDanhDauDaDoc("khong-phai-uuid", ctx));
    }

    // ---------------------------------------------------------------- buu kien

    @Test
    void yeuCauMangHangPost() throws Exception {
        tra(R + "/parcels?status=WAITING&size=200", "{\"items\":[{\"id\":\"" + id + "\",\"quantity\":2,\"note\":\"Shopee\","
                + "\"status\":\"WAITING\",\"receivedAt\":\"2026-11-11T03:00:00Z\"}]}");
        luuThe();
        tools.soanYeuCauMangHang(id.toString(), ctx);
        PendingAction p = the();
        assertThat(p.method()).isEqualTo("POST");
        assertThat(p.path()).isEqualTo(R + "/parcels/" + id + "/request-pickup");
        assertThat(dong()).contains("2 kiện").contains("10:00 11/11/2026").contains("Shopee");
    }

    @Test
    void yeuCauMangHangKhongConChoKhongTaoThe() throws Exception {
        tra(R + "/parcels?status=WAITING&size=200", "{\"items\":[]}");
        khongTaoThe(tools.soanYeuCauMangHang(id.toString(), ctx));
    }

    // ---------------------------------------------------------------- xe

    @Test
    void themXeChuanHoaBody() {
        luuThe();
        tools.soanThemXe("motorbike", "59x1-123.45", "Honda", null, null, ctx);
        PendingAction p = the();
        assertThat(p.method()).isEqualTo("POST");
        assertThat(p.path()).isEqualTo(R + "/resident/vehicles");
        assertThat(p.body().path("vehicleType").asText()).isEqualTo("MOTORBIKE");
        assertThat(p.body().path("licensePlate").asText()).isEqualTo("59X1-123.45");
        assertThat(p.body().path("licensePlateColor").asText()).isEqualTo("WHITE");
        assertThat(p.body().has("color")).isFalse();
    }

    @Test
    void xeDapKhongCanBienSo() {
        luuThe();
        tools.soanThemXe("BICYCLE", null, null, "Đỏ", "YELLOW", ctx);
        PendingAction p = the();
        assertThat(p.body().has("licensePlate")).isFalse();
        assertThat(p.body().has("licensePlateColor")).isFalse();
    }

    @Test
    void themXeThieuHoacSaiKhongTaoThe() {
        khongTaoThe(tools.soanThemXe("TRUCK", "51A-1", null, null, null, ctx));
        khongTaoThe(tools.soanThemXe("CAR", " ", null, null, null, ctx));
        khongTaoThe(tools.soanThemXe("CAR", "51A-1", null, null, "GREEN", ctx));
        khongTaoThe(tools.soanThemXe("CAR", "1".repeat(CuDanTools.BIEN_SO + 1), null, null, null, ctx));
        khongTaoThe(tools.soanThemXe("CAR", "51A-1", "h".repeat(CuDanTools.HANG_XE + 1), null, null, ctx));
    }

    @Test
    void suaXeGiuTruongDeTrong() throws Exception {
        tra(R + "/resident/apartment", "{\"vehicles\":[{\"id\":\"" + id + "\",\"vehicleType\":\"CAR\",\"brand\":\"Kia\","
                + "\"color\":\"Trắng\",\"licensePlate\":\"51A-11111\",\"licensePlateColor\":\"WHITE\",\"status\":\"PENDING\"}]}");
        luuThe();
        tools.soanSuaXe(id.toString(), null, "51A-22222", null, null, null, ctx);
        PendingAction p = the();
        assertThat(p.method()).isEqualTo("PATCH");
        assertThat(p.path()).isEqualTo(R + "/resident/vehicles/" + id);
        assertThat(p.body().path("licensePlate").asText()).isEqualTo("51A-22222");
        assertThat(p.body().path("brand").asText()).isEqualTo("Kia");
        assertThat(p.body().path("color").asText()).isEqualTo("Trắng");
        assertThat(p.body().path("vehicleType").asText()).isEqualTo("CAR");
    }

    @Test
    void suaXeDaDuyetKhongTaoThe() throws Exception {
        tra(R + "/resident/apartment", "{\"vehicles\":[{\"id\":\"" + id + "\",\"vehicleType\":\"CAR\",\"licensePlate\":\"51A-1\",\"status\":\"APPROVED\"}]}");
        khongTaoThe(tools.soanSuaXe(id.toString(), null, "51A-2", null, null, null, ctx));
        khongTaoThe(tools.soanSuaXe("abc", null, "51A-2", null, null, null, ctx));
    }

    @Test
    void xoaXeChoDuyet() throws Exception {
        tra(R + "/resident/apartment", "{\"vehicles\":[{\"id\":\"" + id + "\",\"vehicleType\":\"CAR\",\"licensePlate\":\"51A-1\",\"status\":\"PENDING\"}]}");
        luuThe();
        tools.soanXoaXe(id.toString(), ctx);
        PendingAction p = the();
        assertThat(p.method()).isEqualTo("DELETE");
        assertThat(p.path()).isEqualTo(R + "/resident/vehicles/" + id);
        assertThat(dong()).contains("51A-1");
    }

    @Test
    void xoaXeDaXuLyKhongTaoThe() throws Exception {
        tra(R + "/resident/apartment", "{\"vehicles\":[{\"id\":\"" + id + "\",\"vehicleType\":\"CAR\",\"status\":\"REJECTED\"}]}");
        khongTaoThe(tools.soanXoaXe(id.toString(), ctx));
    }

    // ---------------------------------------------------------------- so ho

    private void hoChuHo(boolean laChuHo) throws Exception {
        tra(R + "/resident/household", "{\"apartmentCode\":\"A1-101\",\"laChuHo\":" + laChuHo + ",\"members\":["
                + "{\"memberId\":\"" + UUID.randomUUID() + "\",\"fullName\":\"Nguyễn An\",\"isHead\":true,\"laToi\":true,\"coTaiKhoan\":true},"
                + "{\"memberId\":\"" + id + "\",\"fullName\":\"Nguyễn Bình\",\"relation\":\"CHILD\",\"isHead\":false,\"laToi\":false,\"coTaiKhoan\":false},"
                + "{\"memberId\":\"" + UUID.randomUUID() + "\",\"fullName\":\"Trần Chi\",\"relation\":\"SPOUSE\",\"isHead\":false,\"laToi\":false,\"coTaiKhoan\":true}]}");
    }

    @Test
    void hoGiaDinhCatGonVanCoMemberId() throws Exception {
        hoChuHo(true);
        String out = tools.hoGiaDinhCuaToi(ctx);
        assertThat(out).contains(id.toString()).contains("\"laChuHo\":true").doesNotContain("soAnhKhuonMat");
    }

    @Test
    void themThanhVienPost() throws Exception {
        hoChuHo(true);
        luuThe();
        tools.soanThemThanhVien("Nguyễn Cường", "child", "2015-03-02", "male", null, "0901234567", ctx);
        PendingAction p = the();
        assertThat(p.method()).isEqualTo("POST");
        assertThat(p.path()).isEqualTo(R + "/resident/household/members");
        assertThat(p.body().path("relation").asText()).isEqualTo("CHILD");
        assertThat(p.body().path("gender").asText()).isEqualTo("MALE");
        assertThat(p.body().path("dob").asText()).isEqualTo("2015-03-02");
        assertThat(p.body().has("idCard")).isFalse();
    }

    @Test
    void themThanhVienSaiHoacKhongPhaiChuHoKhongTaoThe() throws Exception {
        khongTaoThe(tools.soanThemThanhVien("An", "BAN_BE", "2015-03-02", "MALE", null, null, ctx));
        khongTaoThe(tools.soanThemThanhVien("An", "CHILD", LocalDate.now().plusDays(3).toString(), "MALE", null, null, ctx));
        khongTaoThe(tools.soanThemThanhVien("An", "CHILD", "2015-03-02", "MALE", "123", null, ctx));
        hoChuHo(false);
        khongTaoThe(tools.soanThemThanhVien("An", "CHILD", "2015-03-02", "MALE", null, null, ctx));
    }

    @Test
    void xoaThanhVienTheoTen() throws Exception {
        hoChuHo(true);
        luuThe();
        tools.soanXoaThanhVien("nguyen binh", ctx);
        PendingAction p = the();
        assertThat(p.method()).isEqualTo("DELETE");
        assertThat(p.path()).isEqualTo(R + "/resident/household/members/" + id);
        assertThat(dong()).contains("Nguyễn Bình");
    }

    @Test
    void xoaChuHoHoacNguoiCoTaiKhoanKhongTaoThe() throws Exception {
        hoChuHo(true);
        khongTaoThe(tools.soanXoaThanhVien("Nguyễn An", ctx));
        khongTaoThe(tools.soanXoaThanhVien("Trần Chi", ctx));
        khongTaoThe(tools.soanXoaThanhVien("Không Ai", ctx));
    }

    // ---------------------------------------------------------------- doi thong tin

    @Test
    void doiThongTinChiGuiTruongCanDoi() throws Exception {
        tra(R + "/resident/change-requests", "[{\"id\":\"" + UUID.randomUUID() + "\",\"status\":\"REJECTED\"}]");
        luuThe();
        tools.soanDoiThongTin(null, null, null, "0912345678", "an@vd.vn", null, null, null, "Đổi số", ctx);
        PendingAction p = the();
        assertThat(p.method()).isEqualTo("POST");
        assertThat(p.path()).isEqualTo(R + "/resident/change-requests");
        assertThat(p.body().path("changes").size()).isEqualTo(2);
        assertThat(p.body().path("changes").path("phone").asText()).isEqualTo("0912345678");
        assertThat(p.body().path("reason").asText()).isEqualTo("Đổi số");
    }

    @Test
    void doiThongTinRongSaiHoacDangChoKhongTaoThe() throws Exception {
        khongTaoThe(tools.soanDoiThongTin(null, null, null, null, null, null, null, null, "lý do", ctx));
        khongTaoThe(tools.soanDoiThongTin(null, null, null, "12345", null, null, null, null, null, ctx));
        khongTaoThe(tools.soanDoiThongTin(null, null, "KHAC", null, null, null, null, null, null, ctx));
        tra(R + "/resident/change-requests", "[{\"id\":\"" + id + "\",\"status\":\"PENDING\"}]");
        khongTaoThe(tools.soanDoiThongTin("Nguyễn An", null, null, null, null, null, null, null, null, ctx));
    }

    @Test
    void huyDoiThongTinTuTimDeNghiDangCho() throws Exception {
        tra(R + "/resident/change-requests", "[{\"id\":\"" + id + "\",\"status\":\"PENDING\",\"changes\":{\"phone\":\"0912345678\"},"
                + "\"createdAt\":\"2026-11-10T02:00:00Z\"}]");
        luuThe();
        tools.soanHuyDoiThongTin(ctx);
        PendingAction p = the();
        assertThat(p.method()).isEqualTo("DELETE");
        assertThat(p.path()).isEqualTo(R + "/resident/change-requests/" + id);
        assertThat(dong()).contains("phone: 0912345678");
    }

    @Test
    void huyDoiThongTinKhiKhongCoDeNghiKhongTaoThe() throws Exception {
        tra(R + "/resident/change-requests", "[{\"id\":\"" + id + "\",\"status\":\"APPROVED\"}]");
        khongTaoThe(tools.soanHuyDoiThongTin(ctx));
    }

    // ---------------------------------------------------------------- khan cap

    @Test
    void baoKhanCapTheNoiRoBaoDongThat() throws Exception {
        tra(R + "/resident/emergencies/active", "{}");
        luuThe();
        tools.soanBaoKhanCap("fire", "Khói ở bếp", ctx);
        PendingAction p = the();
        assertThat(p.method()).isEqualTo("POST");
        assertThat(p.path()).isEqualTo(R + "/resident/emergencies");
        assertThat(p.body().path("type").asText()).isEqualTo("FIRE");
        assertThat(p.body().path("note").asText()).isEqualTo("Khói ở bếp");
        assertThat(dong()).contains("BÁO ĐỘNG THẬT").contains("Cháy");
    }

    @Test
    void baoKhanCapSaiLoaiHoacDangCoCaKhongTaoThe() throws Exception {
        khongTaoThe(tools.soanBaoKhanCap("LU_LUT", null, ctx));
        khongTaoThe(tools.soanBaoKhanCap("FIRE", "x".repeat(CuDanTools.GHI_CHU_KHAN_CAP + 1), ctx));
        tra(R + "/resident/emergencies/active", "{\"id\":\"" + id + "\",\"status\":\"ACKNOWLEDGED\"}");
        khongTaoThe(tools.soanBaoKhanCap("FIRE", null, ctx));
    }

    @Test
    void huyKhanCapKhiBaoVeChuaTiepNhan() throws Exception {
        tra(R + "/resident/emergencies/active", "{\"id\":\"" + id + "\",\"type\":\"MEDICAL\",\"status\":\"NEW\",\"createdAt\":\"2026-11-11T03:00:00Z\"}");
        luuThe();
        tools.soanHuyKhanCap(ctx);
        PendingAction p = the();
        assertThat(p.method()).isEqualTo("POST");
        assertThat(p.path()).isEqualTo(R + "/resident/emergencies/" + id + "/cancel");
        assertThat(dong()).contains("Y tế");
    }

    @Test
    void huyKhanCapDaTiepNhanHoacKhongCoKhongTaoThe() throws Exception {
        tra(R + "/resident/emergencies/active", "{\"id\":\"" + id + "\",\"status\":\"ACKNOWLEDGED\"}");
        khongTaoThe(tools.soanHuyKhanCap(ctx));
        tra(R + "/resident/emergencies/active", "{}");
        khongTaoThe(tools.soanHuyKhanCap(ctx));
    }

    // ---------------------------------------------------------------- cai dat

    @Test
    void caiDatThongBaoPut() throws Exception {
        tra(R + "/resident/notification-settings", "{\"emailEnabled\":true}");
        luuThe();
        tools.soanCaiDatThongBao(false, ctx);
        PendingAction p = the();
        assertThat(p.method()).isEqualTo("PUT");
        assertThat(p.path()).isEqualTo(R + "/resident/notification-settings");
        assertThat(p.body().path("emailEnabled").asBoolean(true)).isFalse();
    }

    @Test
    void caiDatThongBaoThieuHoacKhongDoiKhongTaoThe() throws Exception {
        khongTaoThe(tools.soanCaiDatThongBao(null, ctx));
        tra(R + "/resident/notification-settings", "{\"emailEnabled\":true}");
        khongTaoThe(tools.soanCaiDatThongBao(true, ctx));
    }

    // ---------------------------------------------------------------- doc

    @Test
    void lichSuThanhToanBoNgaySai() throws Exception {
        when(gw.get(any(), any(java.net.URI.class))).thenReturn(om.readTree("{\"items\":[]}"));
        tools.lichSuThanhToan("2026-10-01", "hom qua", ctx);
        var u = ArgumentCaptor.forClass(java.net.URI.class);
        verify(gw).get(any(), u.capture());
        assertThat(u.getValue().toString()).contains("from=2026-10-01").doesNotContain("to=").contains("size=20");
        assertThat(List.of(u.getValue().getPath())).containsExactly("/api/v1/billing/payments/toi");
    }
}
