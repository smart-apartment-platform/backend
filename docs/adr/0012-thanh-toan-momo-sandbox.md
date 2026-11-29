# ADR 0012 — Thêm thanh toán trực tuyến MoMo sandbox

- Trạng thái: Đã chấp nhận
- Ngày: 2026-09-04
- Bối cảnh liên quan: mục 2.2 (ngoài phạm vi), Bảng chốt kiến trúc

## Bối cảnh
Mục 2.2 liệt kê "Cổng thanh toán trực tuyến (VNPay/Momo)" là ngoài phạm vi, chỉ
"ghi nhận thanh toán thủ công". Nhóm quyết định mở rộng để có một luồng thanh toán
online thật (MoMo sandbox) làm điểm nhấn thực nghiệm.

## Quyết định
Thêm MoMo sandbox như MỘT lựa chọn thanh toán, GIỮ ghi nhận thủ công làm đường nền.
Xác nhận thanh toán lấy MoMo Query API làm nguồn chân lý; IPN là đường phụ khi có tunnel.
ADMIN/MANAGER thao tác; RESIDENT tự trả để một ADR sau (cần liên kết tài khoản↔căn hộ).

## Hệ quả
- billing-service có endpoint pay/confirm/ipn; thêm dependency HTTP client gọi MoMo.
- Creds sandbox qua env, không commit.
- billing.events publish trạng thái hóa đơn; access-service đã có read model eventual-consistent
  để chặn xe chiều IN khi căn hộ quá hạn và xóa chặn khi PAID/CANCELLED. Chiều OUT luôn được phép.

## Các ADR liên quan
ADR 0003 (Kafka + outbox), 0004 (PostgreSQL nguồn chân lý cho tài chính).
