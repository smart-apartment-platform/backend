package vn.edu.srp.access.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import vn.edu.srp.access.realtime.RealtimeHub;

/**
 * /ws/realtime — KHONG dung /ws tron: gateway chi doc ?access_token khi path bat dau "/ws/"
 * (SecurityConfig.bearerTokenConverter), /ws tron se 401. Route access-ws khong StripPrefix.
 */
@Configuration
@EnableWebSocket
class WebSocketConfig implements WebSocketConfigurer {

    private final RealtimeHub hub;

    WebSocketConfig(RealtimeHub hub) { this.hub = hub; }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        // Cung origin qua nginx/Vite; token da duoc gateway xac thuc.
        registry.addHandler(hub, "/ws/realtime").setAllowedOriginPatterns("*");
    }
}
