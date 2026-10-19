package vn.edu.srp.access;

/** Mot ban tin trang thai tu MQTT — tach khoi MqttDoorActuator de DoorService khong vong phu thuoc. */
public record TrangThaiCuaNhan(String deviceId, String payload) { }
