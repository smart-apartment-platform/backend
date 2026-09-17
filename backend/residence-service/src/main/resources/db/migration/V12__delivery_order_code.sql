-- Shipper đến không cần đăng ký trước; bảo vệ tạo phiếu tại chốt và ghi nhận mã đơn nếu có.
ALTER TABLE resident_visitor
    ADD COLUMN order_code VARCHAR(120);
