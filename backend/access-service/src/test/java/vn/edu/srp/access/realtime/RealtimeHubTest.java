package vn.edu.srp.access.realtime;

import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RealtimeHubTest {

    private static WebSocketSession phien(String id) {
        WebSocketSession s = mock(WebSocketSession.class);
        when(s.getId()).thenReturn(id);
        when(s.isOpen()).thenReturn(true);
        return s;
    }

    @Test
    void guiToiMoiPhienDangMo() throws Exception {
        RealtimeHub hub = new RealtimeHub();
        WebSocketSession a = phien("a"), b = phien("b");
        hub.afterConnectionEstablished(a);
        hub.afterConnectionEstablished(b);

        hub.guiTatCa("{\"type\":\"x\"}");

        verify(a).sendMessage(new TextMessage("{\"type\":\"x\"}"));
        verify(b).sendMessage(new TextMessage("{\"type\":\"x\"}"));
    }

    @Test
    void phienLoiBiBoRaKhongChanPhienKhac() throws Exception {
        RealtimeHub hub = new RealtimeHub();
        WebSocketSession hong = phien("hong"), tot = phien("tot");
        doThrow(new IOException("dut")).when(hong).sendMessage(any());
        hub.afterConnectionEstablished(hong);
        hub.afterConnectionEstablished(tot);

        hub.guiTatCa("{}");

        verify(tot).sendMessage(new TextMessage("{}"));
        assertThat(hub.soKetNoi()).isEqualTo(1);
    }

    @Test
    void dongPhienThiBoKhoiDanhSach() throws Exception {
        RealtimeHub hub = new RealtimeHub();
        WebSocketSession a = phien("a");
        hub.afterConnectionEstablished(a);
        hub.afterConnectionClosed(a, CloseStatus.NORMAL);
        assertThat(hub.soKetNoi()).isZero();
    }
}
