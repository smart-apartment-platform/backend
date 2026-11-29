-- Chuyển khoản ngân hàng do cư dân tự báo đã chuyển; quản lý xác nhận sau.
ALTER TABLE billing.payment ALTER COLUMN method TYPE VARCHAR(20);
ALTER TABLE billing.payment DROP CONSTRAINT payment_method_hop_le;
ALTER TABLE billing.payment ADD CONSTRAINT payment_method_hop_le
    CHECK (method IN ('MANUAL','MOMO','BANK_TRANSFER'));

CREATE INDEX idx_payment_bank_transfer_pending
    ON billing.payment (created_at)
    WHERE method = 'BANK_TRANSFER' AND status = 'PENDING';
