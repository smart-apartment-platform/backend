-- Ban doc cong no toi han cho access-service.
-- Billing van la nguon chan ly; access chi dung bang nay de quyet dinh nhanh tai cong.
CREATE TABLE billing_overdue_read (
    invoice_id     VARCHAR(100) PRIMARY KEY,
    apartment_code VARCHAR(50) NOT NULL,
    period         VARCHAR(7),
    updated_at     TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_billing_overdue_read_apartment
    ON billing_overdue_read (apartment_code);
