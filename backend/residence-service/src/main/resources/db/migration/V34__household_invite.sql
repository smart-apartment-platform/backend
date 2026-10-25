-- =============================================================================
-- Chu ho moi thanh vien (da co ho so, chua co tai khoan) tu tao tai khoan.
-- Dang ky kem ma -> residence gan user_id vao ho so CU thay vi tao ho so moi.
-- =============================================================================

CREATE TABLE household_invite (
    code        VARCHAR(12) PRIMARY KEY,
    resident_id UUID        NOT NULL REFERENCES resident(id),
    created_by  UUID        NOT NULL,
    expires_at  TIMESTAMPTZ NOT NULL,
    used_at     TIMESTAMPTZ
);

CREATE INDEX idx_household_invite_resident_id ON household_invite (resident_id);
