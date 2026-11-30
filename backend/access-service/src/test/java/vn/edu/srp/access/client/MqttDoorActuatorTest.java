package vn.edu.srp.access.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import vn.edu.srp.access.exception.AccessApiException;
import vn.edu.srp.access.entity.DoorDevice;
import vn.edu.srp.access.event.TrangThaiCuaNhan;

class MqttDoorActuatorTest {

    private final MqttClient client = mock(MqttClient.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final MqttDoorActuator actuator = new MqttDoorActuator(client, "u", "p", new ObjectMapper(), publisher);

    @Test
    void lenhMoDungTopicVaPayload() throws Exception {
        long truoc = Instant.now().getEpochSecond();
        actuator.open(new DoorDevice("ESP32-AAAAAA", Instant.now()), Duration.ofMillis(3000));

        ArgumentCaptor<byte[]> body = ArgumentCaptor.forClass(byte[].class);
        verify(client).publish(eq("srp/door/ESP32-AAAAAA/cmd"), body.capture(), eq(1), eq(false));
        JsonNode n = new ObjectMapper().readTree(body.getValue());
        assertThat(n.get("holdMs").asLong()).isEqualTo(3000);
        assertThat(n.get("expiresAt").asLong()).isBetween(truoc + 4, truoc + 6);
        assertThat(UUID.fromString(n.get("cmdId").asText())).isNotNull();
    }

    @Test
    void lenhBaoDongTopicRiengKhongPhaiCmd() throws Exception {
        long truoc = Instant.now().getEpochSecond();
        actuator.alarm(new DoorDevice("ESP32-AAAAAA", Instant.now()), Duration.ofMillis(3000));

        ArgumentCaptor<byte[]> body = ArgumentCaptor.forClass(byte[].class);
        verify(client).publish(eq("srp/door/ESP32-AAAAAA/alarm"), body.capture(), eq(1), eq(false));
        JsonNode n = new ObjectMapper().readTree(body.getValue());
        assertThat(n.get("holdMs").asLong()).isEqualTo(3000);
        assertThat(n.get("expiresAt").asLong()).isBetween(truoc + 4, truoc + 6);
        assertThat(UUID.fromString(n.get("cmdId").asText())).isNotNull();
    }

    @Test
    void mqttLoiThi503() throws Exception {
        doThrow(new MqttException(MqttException.REASON_CODE_CLIENT_NOT_CONNECTED)).when(client)
                .publish(anyString(), any(byte[].class), anyInt(), anyBoolean());
        assertThatThrownBy(() -> actuator.open(new DoorDevice("ESP32-AAAAAA", Instant.now()), Duration.ofSeconds(3)))
                .isInstanceOf(AccessApiException.class)
                .extracting(e -> ((AccessApiException) e).getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Test
    void banTinTrangThaiThanhSpringEvent() {
        actuator.messageArrived("srp/door/ESP32-AAAAAA/state", new MqttMessage("{\"online\":true}".getBytes()));
        verify(publisher).publishEvent(new TrangThaiCuaNhan("ESP32-AAAAAA", "{\"online\":true}"));
    }

    @Test
    void topicLaBiBoQuaVaLoiKhongNemTuCallback() {
        actuator.messageArrived("srp/door/x", new MqttMessage("{}".getBytes()));
        verify(publisher, never()).publishEvent(any());

        doThrow(new IllegalStateException("db")).when(publisher).publishEvent(any(Object.class));
        assertThatCode(() -> actuator.messageArrived("srp/door/ESP32-AAAAAA/state",
                new MqttMessage("{}".getBytes()))).doesNotThrowAnyException();
    }
}
