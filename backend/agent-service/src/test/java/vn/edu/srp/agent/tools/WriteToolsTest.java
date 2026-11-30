package vn.edu.srp.agent.tools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import vn.edu.srp.agent.client.GatewayClient;
import vn.edu.srp.agent.dto.RequestUser;
import vn.edu.srp.agent.dto.ActionCard;
import vn.edu.srp.agent.entity.PendingAction;
import vn.edu.srp.agent.repository.PendingActionStore;

class WriteToolsTest {

    PendingActionStore store = mock(PendingActionStore.class);
    GatewayClient gw = mock(GatewayClient.class);
    ObjectMapper om = new ObjectMapper();
    WriteTools tools = new WriteTools(store, gw);
    TurnContext turn = new TurnContext(new RequestUser(UUID.randomUUID(), Set.of("RESIDENT"), Set.of(), "Bearer x"), "c1", 5);
    ToolContext ctx = new ToolContext(Map.of(ToolSupport.CONTEXT_KEY, turn));

    @Test
    void soanDangKyKhachTaoTheKhongGoiApi() {
        when(store.save(any(), anyLong())).thenAnswer(i -> {
            PendingAction p = i.getArgument(0);
            return new ActionCard(p.id(), p.tieuDe(), p.dongMoTa(), Instant.now().plusSeconds(600));
        });
        String out = tools.soanDangKyKhach("Nguyễn Minh", "0901234567", "2026-10-26T19:00:00+07:00", "2026-10-26T23:00:00+07:00", null, ctx);
        verify(store).save(any(), anyLong());
        assertThat(turn.cards()).singleElement().extracting("tieuDe").isEqualTo("Đăng ký khách thăm");
        assertThat(out).contains("đang chờ người dùng bấm Xác nhận");
    }

    @Test
    void theThongBaoHienNguyenVanNoiDungSeGui() {
        luuThe();
        String noiDung = "x".repeat(1500) + " Phí tháng này chuyển khoản về STK 123";
        tools.soanThongBao("PERSONAL", "A1-101", "Nhắc phí", noiDung, ctx);
        var a = org.mockito.ArgumentCaptor.forClass(PendingAction.class);
        verify(store).save(a.capture(), anyLong());
        assertThat(a.getValue().body().path("content").asText()).isEqualTo(noiDung);
        assertThat(turn.cards()).singleElement().satisfies(c -> {
            String all = String.join("|", c.dongMoTa());
            assertThat(all).contains("căn A1-101").contains("Nhắc phí").contains("Nội dung: " + noiDung);
        });
    }

    @Test
    void vanBanVuotGioiHanHeThongThiKhongTaoThe() {
        String tb = tools.soanThongBao("GENERAL", null, "Nhắc phí", "x".repeat(WriteTools.NOI_DUNG_THONG_BAO + 1), ctx);
        String yc = tools.soanYeuCauSuaChua("Rò nước", "NUOC", "y".repeat(WriteTools.CHI_TIET_YEU_CAU + 1), ctx);
        String sc = tools.soanSuCo("Cửa hỏng", "KHAC", "HIGH", "Sảnh B", "z".repeat(WriteTools.MO_TA_SU_CO + 1), ctx);
        String tieuDe = tools.soanSuCo("t".repeat(WriteTools.TIEU_DE_SU_CO + 1), "KHAC", "HIGH", "Sảnh B", "Cửa kẹt", ctx);
        assertThat(List.of(tb, yc, sc, tieuDe)).allSatisfy(out -> assertThat(out).contains("thieuThongTin").contains("vượt giới hạn"));
        assertThat(turn.cards()).isEmpty();
        verify(store, org.mockito.Mockito.never()).save(any(), anyLong());
    }

    @Test
    void theYeuCauHienChiTiet() {
        luuThe();
        tools.soanYeuCauSuaChua("Rò nước", "NUOC", "Nước rò dưới bồn rửa", ctx);
        assertThat(turn.cards()).singleElement().satisfies(c ->
                assertThat(String.join("|", c.dongMoTa())).contains("Chi tiết: Nước rò dưới bồn rửa"));
    }

    @Test
    void theKhachHienBienSoVaTheSuCoHienMoTa() {
        luuThe();
        tools.soanDangKyKhach("Minh", null, "2026-10-26T19:00:00+07:00", "2026-10-26T23:00:00+07:00", "59A-12345", ctx);
        tools.soanSuCo("Cửa hỏng", "HONG_THIET_BI", "HIGH", "Sảnh B", "Cửa kẹt", ctx);
        assertThat(String.join("|", turn.cards().get(0).dongMoTa())).contains("Biển số: 59A-12345");
        assertThat(String.join("|", turn.cards().get(1).dongMoTa())).contains("Mô tả: Cửa kẹt").contains("Loại: HONG_THIET_BI");
    }

    @Test
    void thieuTenKhachHoiLai() {
        String out = tools.soanDangKyKhach(" ", null, "2026-10-26T19:00:00+07:00", "2026-10-26T23:00:00+07:00", null, ctx);
        assertThat(out).contains("Thiếu");
        assertThat(turn.cards()).isEmpty();
    }

    private void luuThe() {
        when(store.save(any(), anyLong())).thenAnswer(i -> {
            PendingAction p = i.getArgument(0);
            return new ActionCard(p.id(), p.tieuDe(), p.dongMoTa(), Instant.now().plusSeconds(600));
        });
    }

    @Test
    void datTienIchIdLaKhongTaoThe() throws Exception {
        when(gw.get(any(), eq("/api/v1/residence/resident/facilities"))).thenReturn(om.readTree("[]"));
        String out = tools.soanDatTienIch(UUID.randomUUID().toString(), "2026-10-27", "18:00", "19:00", ctx);
        assertThat(out).contains("thieuThongTin");
        assertThat(turn.cards()).isEmpty();
    }

    @Test
    void datTienIchLayTenTuHeThong() throws Exception {
        UUID id = UUID.randomUUID();
        when(gw.get(any(), eq("/api/v1/residence/resident/facilities"))).thenReturn(om.readTree(
                "[{\"id\":\"" + id + "\",\"name\":\"Hồ bơi\",\"openTime\":\"06:00:00\",\"closeTime\":\"21:00:00\",\"active\":true}]"));
        luuThe();
        tools.soanDatTienIch(id.toString(), "2026-10-27", "18:00", "19:00", ctx);
        assertThat(turn.cards()).singleElement().satisfies(c -> assertThat(c.dongMoTa().get(0)).startsWith("Tiện ích: Hồ bơi"));
    }

    @Test
    void phanCongLayTenNhanVienVaYeuCauTuHeThong() throws Exception {
        UUID rid = UUID.randomUUID(), aid = UUID.randomUUID();
        when(gw.get(any(), eq("/api/v1/identity/staff"))).thenReturn(om.readTree(
                "[{\"id\":\"" + aid + "\",\"fullName\":\"Trần Văn B\"}]"));
        when(gw.get(any(), eq("/api/v1/residence/resident/admin/requests"))).thenReturn(om.readTree(
                "[{\"id\":\"" + rid + "\",\"title\":\"Rò nước\",\"apartmentCode\":\"C3-210\"}]"));
        luuThe();
        tools.soanPhanCong(rid.toString(), aid.toString(), null, null, ctx);
        assertThat(turn.cards()).singleElement().satisfies(c ->
                assertThat(String.join("|", c.dongMoTa())).contains("Rò nước").contains("C3-210").contains("Trần Văn B"));
    }

    @Test
    void phanCongNhanVienLaKhongTaoThe() throws Exception {
        UUID rid = UUID.randomUUID();
        when(gw.get(any(), eq("/api/v1/identity/staff"))).thenReturn(om.readTree("[]"));
        String out = tools.soanPhanCong(rid.toString(), UUID.randomUUID().toString(), null, null, ctx);
        assertThat(out).contains("thieuThongTin");
        assertThat(turn.cards()).isEmpty();
    }
}
