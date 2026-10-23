-- Khach o qua dem (spec 2026-10-23 S4): bat buoc CCCD khach 12 so. Luat so dem/7 ngay o service.
ALTER TABLE visitor
    ADD COLUMN qua_dem    BOOLEAN NOT NULL DEFAULT false,
    ADD COLUMN cccd_khach VARCHAR(12);

ALTER TABLE visitor
    ADD CONSTRAINT visitor_qua_dem_can_cccd
        CHECK (NOT qua_dem OR (cccd_khach IS NOT NULL AND cccd_khach ~ '^[0-9]{12}$'));
