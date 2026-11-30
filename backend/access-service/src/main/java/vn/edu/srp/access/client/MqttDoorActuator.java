package vn.edu.srp.access.client;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallback;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import vn.edu.srp.access.exception.AccessApiException;
import vn.edu.srp.access.entity.DoorDevice;
import vn.edu.srp.access.event.TrangThaiCuaNhan;

/**
 * Gui lenh mo toi ESP32 qua Mosquitto va nhan trang thai ve (ADR-0013). Chi bat khi
 * door.driver=mqtt. Broker chet luc khoi dong KHONG lam chet access-service: giuKetNoi()
 * thu lai moi 5 giay, trong luc do moi lenh mo tra 503.
 */
@Component
@ConditionalOnProperty(name = "door.driver", havingValue = "mqtt")
public class MqttDoorActuator implements DoorActuator, MqttCallback {

    private static final Logger log = LoggerFactory.getLogger(MqttDoorActuator.class);
    static final String TOPIC_TRANG_THAI = "srp/door/+/state";
    /** Lenh qua han thi thiet bi bo — mo cua khi nguoi da di qua con te hon khong mo. */
    private static final long HAN_LENH_GIAY = 5;

    private final MqttClient client;
    private final String username;
    private final String password;
    private final ObjectMapper json;
    private final ApplicationEventPublisher publisher;

    @Autowired
    MqttDoorActuator(@Value("${mqtt.uri}") String uri, @Value("${mqtt.client-id}") String clientId,
                     @Value("${mqtt.username}") String username, @Value("${mqtt.password}") String password,
                     ObjectMapper json, ApplicationEventPublisher publisher) throws MqttException {
        this(new MqttClient(uri, clientId, new MemoryPersistence()), username, password, json, publisher);
    }

    MqttDoorActuator(MqttClient client, String username, String password, ObjectMapper json,
                     ApplicationEventPublisher publisher) {
        this.client = client;
        this.username = username;
        this.password = password;
        this.json = json;
        this.publisher = publisher;
        client.setCallback(this);
        // publish QoS 1 cho broker xac nhan; khong de mot broker treo giu luong quet mat mai mai.
        client.setTimeToWait(2000);
    }

    /** Ket noi + subscribe NGOAI luong callback cua Paho (goi blocking trong callback de deadlock). */
    @Scheduled(initialDelay = 0, fixedDelay = 5000)
    void giuKetNoi() {
        if (client.isConnected()) return;
        MqttConnectOptions o = new MqttConnectOptions();
        o.setUserName(username);
        o.setPassword(password.toCharArray());
        o.setCleanSession(true);
        o.setConnectionTimeout(3);
        o.setKeepAliveInterval(20);
        try {
            client.connect(o);
            client.subscribe(TOPIC_TRANG_THAI, 1);
            log.info("Da ket noi MQTT {} va theo doi {}", client.getServerURI(), TOPIC_TRANG_THAI);
        } catch (MqttException e) {
            log.warn("Chua ket noi duoc MQTT {}: {} — thu lai sau 5 giay", client.getServerURI(), e.getMessage());
        }
    }

    @Override
    public void open(DoorDevice door, Duration hold) {
        try {
            byte[] body = json.writeValueAsBytes(Map.of(
                    "cmdId", UUID.randomUUID().toString(),
                    "holdMs", hold.toMillis(),
                    "expiresAt", Instant.now().getEpochSecond() + HAN_LENH_GIAY));
            client.publish("srp/door/" + door.getDeviceId() + "/cmd", body, 1, false);
            log.info("Da gui lenh mo cua {} ({} ms)", door.getDeviceId(), hold.toMillis());
        } catch (MqttException | JsonProcessingException e) {
            throw new AccessApiException(HttpStatus.SERVICE_UNAVAILABLE, "Không gửi được lệnh tới cửa: " + e.getMessage());
        }
    }

    /** Topic rieng .../alarm: firmware cu chi nghe .../cmd nen khong bao gio hieu nham thanh lenh mo. */
    @Override
    public void alarm(DoorDevice door, Duration duration) {
        try {
            byte[] body = json.writeValueAsBytes(Map.of(
                    "cmdId", UUID.randomUUID().toString(),
                    "holdMs", duration.toMillis(),
                    "expiresAt", Instant.now().getEpochSecond() + HAN_LENH_GIAY));
            client.publish("srp/door/" + door.getDeviceId() + "/alarm", body, 1, false);
            log.info("Da gui lenh bao dong {} ({} ms)", door.getDeviceId(), duration.toMillis());
        } catch (MqttException | JsonProcessingException e) {
            throw new AccessApiException(HttpStatus.SERVICE_UNAVAILABLE, "Không gửi được lệnh báo động tới cửa: " + e.getMessage());
        }
    }

    @Override
    public void messageArrived(String topic, MqttMessage message) {
        // Nem trong callback la Paho cat ket noi — moi loi deu phai nuot o day.
        try {
            String[] p = topic.split("/");
            if (p.length == 4) {
                publisher.publishEvent(new TrangThaiCuaNhan(p[2], new String(message.getPayload(), StandardCharsets.UTF_8)));
            }
        } catch (RuntimeException e) {
            log.error("Xu ly ban tin {} that bai: {}", topic, e.toString());
        }
    }

    @Override
    public void connectionLost(Throwable cause) {
        log.warn("Mat ket noi MQTT: {}", cause.toString());
    }

    @Override
    public void deliveryComplete(IMqttDeliveryToken token) { }

    @PreDestroy
    void dong() {
        try {
            if (client.isConnected()) client.disconnect();
            client.close();
        } catch (MqttException e) {
            log.debug("Dong MQTT: {}", e.getMessage());
        }
    }
}
