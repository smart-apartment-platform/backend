-- Dong dien/nuoc tinh tu chi so x don gia. Don gia SNAPSHOT tai luc lap hoa don: fee_type.unit_price
-- doi ve sau khong lam sai hoa don cu. Dong khong co chi so (phi quan ly, gui xe...) de NULL.
ALTER TABLE invoice_item
    ADD COLUMN unit       VARCHAR(20),
    ADD COLUMN chi_so_cu  NUMERIC(12,2),
    ADD COLUMN chi_so_moi NUMERIC(12,2),
    ADD COLUMN so_luong   NUMERIC(12,2),
    ADD COLUMN don_gia    BIGINT;

-- Co nhac "sap den han" — DueSoonJob dat cung transaction voi ban ghi outbox invoice.due_soon,
-- nen moi hoa don chi duoc nhac mot lan.
ALTER TABLE invoice ADD COLUMN due_soon_notified_at TIMESTAMPTZ;
