-- Khach o qua dem (spec 2026-10-23 S4): ban sao tu visitor.events. Event cu thieu truong -> false.
ALTER TABLE visitor_read
    ADD COLUMN qua_dem    BOOLEAN NOT NULL DEFAULT false,
    ADD COLUMN cccd_khach VARCHAR(12);
