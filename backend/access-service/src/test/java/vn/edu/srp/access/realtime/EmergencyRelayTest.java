package vn.edu.srp.access.realtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import vn.edu.srp.access.config.RealtimeRedisConfig;

/** emergency.events -> khung WS {type, data} tren ws:broadcast. */
class EmergencyRelayTest {

    StringRedisTemplate redis = mock(StringRedisTemplate.class);
    ObjectMapper json = new ObjectMapper();
    EmergencyRelay relay = new EmergencyRelay(redis, json);

    @Test
    void sosMoiDayLenWebSocket() throws Exception {
        relay.onMessage("""
                {"aggregateId":"e1","eventType":"emergency.raised",
                 "data":{"type":"FIRE","apartmentCode":"S1-101","block":"S1","floor":1,
                         "status":"OPEN","createdAt":"2026-11-09T03:00:00Z"}}
                """);

        ArgumentCaptor<String> bat = ArgumentCaptor.forClass(String.class);
        verify(redis).convertAndSend(eq(RealtimeRedisConfig.KENH), bat.capture());
        JsonNode n = json.readTree(bat.getValue());
        assertThat(n.path("type").asText()).isEqualTo("emergency.raised");
        assertThat(n.path("data").path("id").asText()).isEqualTo("e1");
        assertThat(n.path("data").path("type").asText()).isEqualTo("FIRE");
        assertThat(n.path("data").path("apartmentCode").asText()).isEqualTo("S1-101");
        assertThat(n.path("data").path("status").asText()).isEqualTo("OPEN");
    }

    @Test
    void messageHongHoacLaThiBoQua() {
        relay.onMessage("abc");
        relay.onMessage("{\"eventType\":\"visitor.invited\",\"data\":{}}");
        verify(redis, never()).convertAndSend(anyString(), anyString());
    }

    @Test
    void redisChetKhongNem() {
        doThrow(new RuntimeException("redis chet")).when(redis).convertAndSend(anyString(), anyString());
        assertThatCode(() -> relay.onMessage("{\"aggregateId\":\"e1\",\"eventType\":\"emergency.resolved\",\"data\":{}}"))
                .doesNotThrowAnyException();
    }
}
