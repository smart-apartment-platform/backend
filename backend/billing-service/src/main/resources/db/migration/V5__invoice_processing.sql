-- PROCESSING: da tao don MoMo va dang cho ket qua. Thieu trang thai nay thi giao dien
-- khong phan biet duoc "chua tra" voi "dang cho cong thanh toan tra loi".
ALTER TABLE billing.invoice DROP CONSTRAINT invoice_status_hop_le;
ALTER TABLE billing.invoice ADD CONSTRAINT invoice_status_hop_le
    CHECK (status IN ('UNPAID','PROCESSING','PAID','OVERDUE','CANCELLED'));

CREATE INDEX idx_invoice_status_due ON billing.invoice (status, due_date);
