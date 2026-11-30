-- NULL preserves existing bank transfers. The MoMo checkout gateway still uses method MOMO.
ALTER TABLE billing.payment ADD COLUMN transfer_channel VARCHAR(20);
ALTER TABLE billing.payment ADD CONSTRAINT payment_transfer_channel_valid
    CHECK (transfer_channel IS NULL OR (method = 'BANK_TRANSFER' AND transfer_channel IN ('BANK', 'MOMO_WALLET')));
