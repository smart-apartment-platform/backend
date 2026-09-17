-- Shipper giao đơn từ shop không có ngày đến cố định.
-- NULL ở visit_date chỉ hợp lệ với đăng ký có mục đích giao hàng;
-- khách thăm thông thường vẫn phải có ngày đến cụ thể.
ALTER TABLE resident_visitor
    ALTER COLUMN visit_date DROP NOT NULL;
