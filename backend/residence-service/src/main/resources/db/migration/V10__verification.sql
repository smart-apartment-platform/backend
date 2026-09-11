-- =============================================================================
-- Tich hop xac thuc CCCD qua FPT.AI.
--
-- GOC: file nay tung la V5__verification.sql tren nhanh main. Hai nhanh chay song
-- song cung danh so V5 va cung them cot `user_id` + index `idx_resident_user_id`:
--   - V5__resident_user_link.sql (nhanh nay)  -> user_id + partial unique index + DLQ
--   - V5__verification.sql       (nhanh main) -> user_id + partial unique index + CCCD
-- Flyway tu choi khoi dong khi co hai migration cung version, va ke ca doi so thi cai
-- chay sau van vo vi cot da ton tai. Nen o day danh lai so V10 va BO hai thu da co:
-- cot `user_id` va index `idx_resident_user_id` deu do V5__resident_user_link.sql tao,
-- voi dinh nghia giong het (partial unique, WHERE user_id IS NOT NULL).
--
-- Con lai la phan rieng cua xac thuc CCCD:
--   verification_status: trang thai xac thuc, 4 gia tri.
--   Cac truong tu OCR: date_of_birth, nationality, address, issue_date,
--   expiry_date, verified_at. full_name va gender da co san tu khi tao ban ghi.
-- =============================================================================

ALTER TABLE resident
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
