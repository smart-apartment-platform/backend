-- =============================================================================
-- So ho la nguon chinh: tre em/ong ba khong co CCCD van co ho so cu dan (de dang
-- ky khuon mat). CCCD van la khoa tu nhien KHI CO — partial unique giu ten cu.
-- =============================================================================

ALTER TABLE resident ALTER COLUMN id_card DROP NOT NULL;
ALTER TABLE resident DROP CONSTRAINT resident_id_card_key;
CREATE UNIQUE INDEX resident_id_card_key ON resident (id_card) WHERE id_card IS NOT NULL;

-- Nhat ky toi thieu: ai dang ky khuon mat gan nhat (chu ho dang ky thay thanh vien)
-- va luc xac nhan da duoc thanh vien dong y.
ALTER TABLE resident ADD COLUMN face_enrolled_by UUID;
ALTER TABLE resident ADD COLUMN face_consent_at TIMESTAMPTZ;
