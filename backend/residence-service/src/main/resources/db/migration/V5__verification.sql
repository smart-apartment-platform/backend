-- =============================================================================
-- Tich hop xac thuc CCCD qua FPT.AI.
--
-- 1. user_id: lien ket Resident voi AppUser (identity-service) de cu dan tim
--    ban ghi cua chinh minh qua X-User-Id header tu gateway.
-- 2. verification_status: trang thai xac thuc 4 gia tri.
-- 3. Cac truong CCCD bo sung tu OCR: date_of_birth, nationality, address,
--    issue_date, expiry_date, verified_at.
--    full_name va gender da co san tu khi tao ban ghi.
-- =============================================================================

ALTER TABLE resident
    ADD COLUMN user_id              UUID,
    ADD COLUMN verification_status  VARCHAR(30) NOT NULL DEFAULT 'NOT_VERIFIED',
    ADD COLUMN date_of_birth        DATE,
    ADD COLUMN nationality          VARCHAR(100),
    ADD COLUMN address              TEXT,
    ADD COLUMN issue_date           DATE,
    ADD COLUMN expiry_date          DATE,
    ADD COLUMN verified_at          TIMESTAMPTZ;

-- Chot chac gia tri hop le o tang database.
ALTER TABLE resident
    ADD CONSTRAINT resident_verification_status_hop_le
        CHECK (verification_status IN (
            'NOT_VERIFIED',
            'PENDING_VERIFICATION',
            'VERIFIED',
            'VERIFICATION_FAILED'
        ));

-- Moi tai khoan chi lien ket voi mot cu dan (partial index: chi chan khi user_id != NULL).
CREATE UNIQUE INDEX idx_resident_user_id ON resident (user_id) WHERE user_id IS NOT NULL;
