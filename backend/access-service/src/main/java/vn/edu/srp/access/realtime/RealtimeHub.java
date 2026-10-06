package vn.edu.srp.access.realtime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Giu cac WebSocket session cua instance nay va phat mot ban tin toi tat ca.
 *
 * <p>Xac thuc da xong o gateway (/ws/** = ADMIN/MANAGER/SECURITY, token qua ?access_token).
 * Ca ba vai tro deu nhan canh bao nen khong loc theo vai tro o day. Client khong gui gi;
 * tin client gui len bi bo qua.
 *
 * <p>ConcurrentWebSocketSessionDecorator: gui dong thoi an toan, va mot client cham (qua 5s
 * hoac don qua 512KB) bi dong thay vi chan ca vong gui.
 */
@Component
public class RealtimeHub extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(RealtimeHub.class);
    private static final int GIOI_HAN_GUI_MS = 5_000;
    private static final int GIOI_HAN_BUFFER = 512 * 1024;

    private final Map<String, WebSocketSession> phien = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        phien.put(session.getId(), new ConcurrentWebSocketSessionDecorator(session, GIOI_HAN_GUI_MS, GIOI_HAN_BUFFER));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        phien.remove(session.getId());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        // Kenh mot chieu server -> client.
    }

    public void guiTatCa(String json) {
        TextMessage tin = new TextMessage(json);
        phien.forEach((id, s) -> {
            try {
                if (s.isOpen()) s.sendMessage(tin);
                else phien.remove(id);
            } catch (Exception e) {
                log.debug("Bo phien WS {}: {}", id, e.toString());
                phien.remove(id);
                try { s.close(CloseStatus.SESSION_NOT_RELIABLE); } catch (Exception ignored) { }
            }
        });
    }

    public int soKetNoi() { return phien.size(); }
}
