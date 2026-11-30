package vn.edu.srp.access.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

import java.nio.charset.StandardCharsets;
import vn.edu.srp.access.realtime.RealtimeHub;

/**
 * Fan-out qua Redis pub/sub (kien truc muc 5.1, 6.5): moi instance access-service subscribe
 * ws:broadcast va day xuong cac session CUA MINH. Mot instance cung di vong qua Redis — de
 * them instance khong phai sua ma.
 */
@Configuration
public class RealtimeRedisConfig {

    public static final String KENH = "ws:broadcast";

    @Bean
    RedisMessageListenerContainer wsBroadcastListener(RedisConnectionFactory cf, RealtimeHub hub) {
        RedisMessageListenerContainer c = new RedisMessageListenerContainer();
        c.setConnectionFactory(cf);
        c.addMessageListener((message, pattern) ->
                hub.guiTatCa(new String(message.getBody(), StandardCharsets.UTF_8)), new ChannelTopic(KENH));
        return c;
    }
}
