package vn.edu.srp.agent.action;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import vn.edu.srp.agent.gateway.GatewayCallException;
import vn.edu.srp.agent.gateway.GatewayClient;
import vn.edu.srp.agent.web.AgentException;
import vn.edu.srp.agent.web.RequestUser;

class ActionServiceTest {

    PendingActionStore store = mock(PendingActionStore.class);
    GatewayClient gw = mock(GatewayClient.class);
    ActionService svc = new ActionService(store, gw, Optional.empty());
    UUID chu = UUID.randomUUID();
    RequestUser u = new RequestUser(chu, Set.of("RESIDENT"), Set.of(), "Bearer x");
    ObjectMapper om = new ObjectMapper();

    private PendingAction a(UUID owner) {
        return new PendingAction("a1", owner, "c1", "soan_dang_ky_khach", "POST", "/api/v1/residence/visitors",
                om.createObjectNode().put("fullName", "Minh"), "Đăng ký khách", List.of(), Instant.now());
    }

    @Test
    void xacNhanGoiApiThatBangTokenNguoiDung() {
        when(store.peek("a1")).thenReturn(Optional.of(a(chu)));
        when(store.take("a1")).thenReturn(Optional.of(a(chu)));
        when(gw.send(eq(u), eq(HttpMethod.POST), eq("/api/v1/residence/visitors"), any())).thenReturn(om.createObjectNode().put("id", "v1"));
        var r = svc.confirm(u, "a1");
        assertThat(r.ok()).isTrue();
    }

    @Test
    void khacNguoiLa403VaKhongGoiApi() {
        when(store.peek("a1")).thenReturn(Optional.of(a(UUID.randomUUID())));
        assertThatThrownBy(() -> svc.confirm(u, "a1")).isInstanceOf(AgentException.class).extracting("status").hasToString("403 FORBIDDEN");
        verify(gw, never()).send(any(), any(), any(String.class), any());
    }

    @Test
    void hetHanLa410() {
        when(store.peek("a1")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> svc.confirm(u, "a1")).isInstanceOf(AgentException.class).extracting("status").hasToString("410 GONE");
    }

    @Test
    void apiLoiTraOkFalseKemCauDeHieu() {
        when(store.peek("a1")).thenReturn(Optional.of(a(chu)));
        when(store.take("a1")).thenReturn(Optional.of(a(chu)));
        when(gw.send(any(), any(), any(String.class), any())).thenThrow(new GatewayCallException(409, "khung gio nay da co nguoi dat"));
        var r = svc.confirm(u, "a1");
        assertThat(r.ok()).isFalse();
        assertThat(r.message()).contains("khung gio nay da co nguoi dat");
    }
}
