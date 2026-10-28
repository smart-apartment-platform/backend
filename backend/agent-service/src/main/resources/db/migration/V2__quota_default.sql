-- Han muc tro ly AI mac dinh theo nhom vai tro, admin chinh qua /admin/quota-defaults.
-- Khong co dong → dung srp.agent.quota.* trong application.yml.
CREATE TABLE quota_default (
    role_group      VARCHAR(20) PRIMARY KEY CHECK (role_group IN ('RESIDENT', 'STAFF')),
    per5_min        INT NOT NULL CHECK (per5_min > 0),
    daily_messages  INT NOT NULL CHECK (daily_messages > 0),
    daily_tokens    INT NOT NULL CHECK (daily_tokens > 0),
    updated_by      VARCHAR(100),
    updated_at      TIMESTAMPTZ
);
