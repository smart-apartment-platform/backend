package vn.edu.srp.access.event;

import vn.edu.srp.access.service.DoorService;
import vn.edu.srp.access.client.MqttDoorActuator;

/** Mot ban tin trang thai tu MQTT — tach khoi MqttDoorActuator de DoorService khong vong phu thuoc. */
public record TrangThaiCuaNhan(String deviceId, String payload) { }
