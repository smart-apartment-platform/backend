# ADR 0013 — MQTT (Mosquitto) để điều khiển cửa thật

- Trạng thái: Đề xuất
- Ngày: 2026-10-18
- Bối cảnh liên quan: Bảng chốt kiến trúc mục 12, mục 7.4 (`HttpRelayGateController` — "relay qua HTTP/MQTT")

## Bối cảnh
Mục 12 chốt điều khiển cổng qua interface, bản demo dùng hiện thực mô phỏng. Nhóm quyết định demo với
phần cứng thật (ESP32 + relay + khóa chốt điện), và muốn thêm cổng chỉ bằng cắm thiết bị + cấu hình.
Gọi relay qua HTTP buộc server biết và với tới IP từng thiết bị; thiết bị đổi IP hay nằm sau NAT là hỏng.

## Quyết định
Thêm broker Mosquitto vào hạ tầng. access-service là client duy nhất được gửi lệnh; mỗi ESP32 chỉ đọc
topic lệnh của chính nó (ACL theo `clientId`). Interface đặt tên `DoorActuator` (tên `GateController`
đã bị REST controller cổng khách dùng); `SimulatedDoorActuator` vẫn là mặc định.

Kafka KHÔNG thay được vai trò này: ESP32 không chạy được client Kafka, và Kafka không có LWT để biết
thiết bị mất điện.

## Hệ quả
- Thêm một container hạ tầng (`eclipse-mosquitto`) và dependency Eclipse Paho trong access-service.
- Dev/test/CI không cần broker (`door.driver=simulated`).
- Broker chỉ mở trong LAN, chưa TLS, dùng chung tài khoản thiết bị — giới hạn ghi trong spec
  2026-10-18 mục 10.

## Các ADR liên quan
ADR 0008 (camera + điều khiển cổng), 0003 (Kafka giữa các dịch vụ — không đổi).
