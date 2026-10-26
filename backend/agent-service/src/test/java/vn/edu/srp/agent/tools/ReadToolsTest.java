package vn.edu.srp.agent.tools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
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
        when(gw.get(any(), any())).thenReturn(om.readTree("{\"apartmentCode\":\"C3-210\",\"totalDue\":3500000,\"page\":{\"items\":[]}}"));
        String out = new ResidentTools(gw).hoaDonCuaToi("UNPAID", ctx);
        verify(gw).get(eq(cuDan), eq("/api/v1/billing/invoices/toi?status=UNPAID&size=20"));
        assertThat(out).contains("3500000");
    }

    @Test
    void lichSuRaVaoTruyenKhoangThoiGian() throws Exception {
        var baoVe = new RequestUser(UUID.randomUUID(), Set.of("SECURITY"), Set.of(), "Bearer y");
        var c = new ToolContext(Map.of(ToolSupport.CONTEXT_KEY, new TurnContext(baoVe, "c2", 5)));
        when(gw.get(any(), any())).thenReturn(om.readTree("[]"));
        new SecurityTools(gw).lichSuRaVao("A1-101", "2026-10-20T00:00:00Z", "2026-10-21T00:00:00Z", "IN", c);
        verify(gw).get(eq(baoVe), eq("/api/v1/access/security/access-events?query=A1-101&from=2026-10-20T00:00:00Z&to=2026-10-21T00:00:00Z&direction=IN"));
    }
}
