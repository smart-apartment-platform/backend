package vn.edu.srp.agent.tools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.model.ToolContext;
import vn.edu.srp.agent.gateway.GatewayClient;
import vn.edu.srp.agent.web.RequestUser;

class ReadToolsTest {

    GatewayClient gw = mock(GatewayClient.class);
    ObjectMapper om = new ObjectMapper();
    RequestUser cuDan = new RequestUser(UUID.randomUUID(), Set.of("RESIDENT"), Set.of(), "Bearer x");
    ToolContext ctx = new ToolContext(Map.of(ToolSupport.CONTEXT_KEY, new TurnContext(cuDan, "c1", 5)));

    @Test
    void hoaDonCuaToiGoiDungApiVaLocTrangThai() throws Exception {
        when(gw.get(any(), any(URI.class))).thenReturn(om.readTree("{\"apartmentCode\":\"C3-210\",\"totalDue\":3500000,\"page\":{\"items\":[]}}"));
        String out = new ResidentTools(gw).hoaDonCuaToi("UNPAID", ctx);
        verify(gw).get(eq(cuDan), eq(URI.create("/api/v1/billing/invoices/toi?status=UNPAID&size=20")));
        assertThat(out).contains("3500000");
    }

    @Test
    void hoaDonCuaToiVietHoaTrangThai() throws Exception {
        when(gw.get(any(), any(URI.class))).thenReturn(om.readTree("{}"));
        new ResidentTools(gw).hoaDonCuaToi(" unpaid ", ctx);
        verify(gw).get(eq(cuDan), eq(URI.create("/api/v1/billing/invoices/toi?status=UNPAID&size=20")));
    }

    @Test
    void viecChoDuyetChiGiuDatChoVaXeDangCho() throws Exception {
        var ql = new RequestUser(UUID.randomUUID(), Set.of("MANAGER"), Set.of(), "Bearer q");
        var c = new ToolContext(Map.of(ToolSupport.CONTEXT_KEY, new TurnContext(ql, "c5", 5)));
        when(gw.get(any(), any(String.class))).thenReturn(om.readTree("[]"));
        when(gw.get(any(), eq("/api/v1/residence/resident/admin/bookings"))).thenReturn(om.readTree(
                "[{\"id\":\"b1\",\"status\":\"PENDING\"},{\"id\":\"b2\",\"status\":\"CONFIRMED\"}]"));
        when(gw.get(any(), eq("/api/v1/residence/resident/admin/vehicles"))).thenReturn(om.readTree(
                "[{\"id\":\"x1\",\"status\":\"APPROVED\"},{\"id\":\"x2\",\"status\":\"PENDING\"}]"));
        var out = om.readTree(new ManagerTools(gw).viecChoDuyet(c));
        assertThat(out.path("datTienIch").findValuesAsText("id")).containsExactly("b1");
        assertThat(out.path("phuongTien").findValuesAsText("id")).containsExactly("x2");
    }

    @Test
    void traBienSoRongKhongGoiApi() {
        var baoVe = new RequestUser(UUID.randomUUID(), Set.of("SECURITY"), Set.of(), "Bearer y");
        var c = new ToolContext(Map.of(ToolSupport.CONTEXT_KEY, new TurnContext(baoVe, "c9", 5)));
        String out = new SecurityTools(gw).traBienSo(" - . ", null, null, c);
        assertThat(out).contains("thieuThongTin");
        org.mockito.Mockito.verifyNoInteractions(gw);
    }

    @Test
    void lichSuRaVaoTruyenKhoangThoiGian() throws Exception {
        var baoVe = new RequestUser(UUID.randomUUID(), Set.of("SECURITY"), Set.of(), "Bearer y");
        var c = new ToolContext(Map.of(ToolSupport.CONTEXT_KEY, new TurnContext(baoVe, "c2", 5)));
        when(gw.get(any(), any(URI.class))).thenReturn(om.readTree("[]"));
        new SecurityTools(gw).lichSuRaVao("A1-101", "2026-10-20T00:00:00Z", "2026-10-21T00:00:00Z", "IN", c);
        verify(gw).get(eq(baoVe), eq(URI.create("/api/v1/access/security/access-events?query=A1-101&from=2026-10-20T00%3A00%3A00Z&to=2026-10-21T00%3A00%3A00Z&direction=IN")));
    }

    @Test
    void giaTriTuLlmDuocMaHoaMotLan() throws Exception {
        var baoVe = new RequestUser(UUID.randomUUID(), Set.of("SECURITY"), Set.of(), "Bearer y");
        var c = new ToolContext(Map.of(ToolSupport.CONTEXT_KEY, new TurnContext(baoVe, "c3", 5)));
        when(gw.get(any(), any(URI.class))).thenReturn(om.readTree("[]"));
        new SecurityTools(gw).lichSuRaVao("a&b {x}#", "2026-10-20T00:00:00+07:00", null, null, c);
        var cap = ArgumentCaptor.forClass(URI.class);
        verify(gw).get(eq(baoVe), cap.capture());
        assertThat(cap.getValue().getRawQuery()).isEqualTo("query=a%26b%20%7Bx%7D%23&from=2026-10-20T00%3A00%3A00%2B07%3A00");
    }

    @Test
    void tenDangNhapTiengVietChiMaHoaMotLan() throws Exception {
        var admin = new RequestUser(UUID.randomUUID(), Set.of("ADMIN"), Set.of(), "Bearer z");
        var c = new ToolContext(Map.of(ToolSupport.CONTEXT_KEY, new TurnContext(admin, "c4", 5)));
        when(gw.get(any(), any(URI.class))).thenReturn(om.readTree("[]"));
        new AdminTools(gw).traNhatKy(null, null, "nguyễn", null, c);
        var cap = ArgumentCaptor.forClass(URI.class);
        verify(gw).get(eq(admin), cap.capture());
        assertThat(cap.getValue().getRawQuery()).isEqualTo("username=nguy%E1%BB%85n&size=50");
    }

    @Test
    void traBienSoChuanHoaVaMacDinhHomNay() throws Exception {
        var baoVe = new RequestUser(UUID.randomUUID(), Set.of("SECURITY"), Set.of(), "Bearer y");
        var c = new ToolContext(Map.of(ToolSupport.CONTEXT_KEY, new TurnContext(baoVe, "c5", 5)));
        when(gw.get(any(), any(URI.class))).thenReturn(om.readTree("[]"));
        new SecurityTools(gw).traBienSo(" 51a-123.45 ", null, null, c);
        var cap = ArgumentCaptor.forClass(URI.class);
        verify(gw).get(eq(baoVe), cap.capture());
        assertThat(cap.getValue().getPath()).isEqualTo("/api/v1/access/security/access-events");
        assertThat(cap.getValue().getRawQuery())
                .matches("query=51A12345&from=\\d{4}-\\d\\d-\\d\\dT00%3A00%3A00%2B07%3A00&to=\\d{4}-\\d\\d-\\d\\dT00%3A00%3A00%2B07%3A00");
    }

    @Test
    void traBienSoGiuKhoangNguoiDungTruyen() throws Exception {
        var baoVe = new RequestUser(UUID.randomUUID(), Set.of("SECURITY"), Set.of(), "Bearer y");
        var c = new ToolContext(Map.of(ToolSupport.CONTEXT_KEY, new TurnContext(baoVe, "c6", 5)));
        when(gw.get(any(), any(URI.class))).thenReturn(om.readTree("[]"));
        new SecurityTools(gw).traBienSo("30H 999.99", "2026-10-20T00:00:00+07:00", "2026-10-21T00:00:00+07:00", c);
        verify(gw).get(eq(baoVe), eq(URI.create("/api/v1/access/security/access-events?query=30H99999&from=2026-10-20T00%3A00%3A00%2B07%3A00&to=2026-10-21T00%3A00%3A00%2B07%3A00")));
    }

    @Test
    void luotBiTuChoiLocDeniedVaMethod() throws Exception {
        var baoVe = new RequestUser(UUID.randomUUID(), Set.of("SECURITY"), Set.of(), "Bearer y");
        var c = new ToolContext(Map.of(ToolSupport.CONTEXT_KEY, new TurnContext(baoVe, "c7", 5)));
        when(gw.get(any(), any(URI.class))).thenReturn(om.readTree("[]"));
        new SecurityTools(gw).luotBiTuChoi("2026-10-20T00:00:00+07:00", "2026-10-21T00:00:00+07:00", "face_scan", c);
        verify(gw).get(eq(baoVe), eq(URI.create("/api/v1/access/security/access-events?decision=DENIED&from=2026-10-20T00%3A00%3A00%2B07%3A00&to=2026-10-21T00%3A00%3A00%2B07%3A00&method=FACE_SCAN")));
        new SecurityTools(gw).luotBiTuChoi(null, null, null, c);
        var cap = ArgumentCaptor.forClass(URI.class);
        verify(gw, org.mockito.Mockito.times(2)).get(eq(baoVe), cap.capture());
        assertThat(cap.getValue().getRawQuery()).startsWith("decision=DENIED&from=").doesNotContain("method");
    }
}
