-- Trạng thái bàn giao phải phù hợp với cột status VARCHAR(20).
ALTER TABLE resident_visitor
    DROP CONSTRAINT IF EXISTS resident_visitor_status_check;

ALTER TABLE resident_visitor
    ADD CONSTRAINT resident_visitor_status_check
        CHECK (status IN ('PENDING', 'APPROVED', 'USED', 'CANCELLED', 'REJECTED',
                          'HELD_AT_CHECKPOINT', 'DELIVERED'));
