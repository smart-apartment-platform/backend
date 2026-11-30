package vn.edu.srp.access.realtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import vn.edu.srp.access.dto.AccessDto;
import vn.edu.srp.access.event.FaceDecided;
import vn.edu.srp.access.event.FacePending;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import vn.edu.srp.access.config.RealtimeRedisConfig;

/** Khung WS {type, data} cho face.pending / face.decided (contract C5). */
class FaceBroadcasterTest {

    StringRedisTemplate redis = mock(StringRedisTemplate.class);
    ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule());
    FaceBroadcaster b = new FaceBroadcaster(redis, json);

    private JsonNode daGui() throws Exception {
        ArgumentCaptor<String> bat = ArgumentCaptor.forClass(String.class);
        verify(redis).convertAndSend(eq(RealtimeRedisConfig.KENH), bat.capture());
        return json.readTree(bat.getValue());
    }

    @Test
    void facePending() throws Exception {
        UUID cam = UUID.randomUUID();
        b.phat(new FacePending(new AccessDto.FacePendingResponse("p1", cam, "Cam A", "SANH_A", "IN",
                "Nguyen Van A", "A1-1203", "ACTIVE", 0.47, 0.91, Instant.parse("2026-10-19T09:12:03Z"), null)));

        JsonNode n = daGui();
        assertThat(n.path("type").asText()).isEqualTo("face.pending");
        assertThat(n.path("data").path("pendingId").asText()).isEqualTo("p1");
        assertThat(n.path("data").path("cameraId").asText()).isEqualTo(cam.toString());
        assertThat(n.path("data").path("cameraName").asText()).isEqualTo("Cam A");
        assertThat(n.path("data").path("residentStatus").asText()).isEqualTo("ACTIVE");
        assertThat(n.path("data").path("similarity").asDouble()).isEqualTo(0.47);
        assertThat(n.path("data").has("taoLuc")).isTrue();
    }

    @Test
    void faceDecided() throws Exception {
        b.phat(new FaceDecided("p1", "ALLOWED"));
        JsonNode n = daGui();
        assertThat(n.path("type").asText()).isEqualTo("face.decided");
        assertThat(n.path("data").path("pendingId").asText()).isEqualTo("p1");
        assertThat(n.path("data").path("decision").asText()).isEqualTo("ALLOWED");
    }

    @Test
    void redisChetKhongNem() {
        doThrow(new RuntimeException("redis chet")).when(redis).convertAndSend(anyString(), anyString());
        assertThatCode(() -> b.phat(new FaceDecided("p1", "DENIED"))).doesNotThrowAnyException();
    }
}
