-- Cho phép bảo vệ xử lý đơn khi cư dân không thấy thông báo hoặc không nghe máy.
ALTER TABLE resident_visitor
    DROP CONSTRAINT IF EXISTS resident_visitor_status_check;

ALTER TABLE resident_visitor
    ADD CONSTRAINT resident_visitor_status_check
        CHECK (status IN ('PENDING', 'APPROVED', 'USED', 'CANCELLED', 'REJECTED',
                          'HELD_AT_CHECKPOINT', 'DELIVERED_TO_RESIDENT'));
