-- Noi ban ghi cu dan voi tai khoan dang nhap ben identity-service.
-- UNIQUE: mot tai khoan chi gan duoc mot ho so cu dan. Chu nhieu can ho chua ho tro.
-- NULL duoc phep: ho so do quan tri tao tay chua co tai khoan tuong ung.
ALTER TABLE residence.resident ADD COLUMN user_id UUID;

CREATE UNIQUE INDEX idx_resident_user_id ON residence.resident (user_id)
    WHERE user_id IS NOT NULL;

-- Su kien identity hong (thieu CCCD / gioi tinh / ma can ho) truoc day bi vut im lang,
-- khien tai khoan khong bao gio co ho so cu dan ma khong ai biet. Ghi vao day de doi soat.
CREATE TABLE residence.identity_event_dlq (
    id          UUID PRIMARY KEY,
    payload     JSONB        NOT NULL,
    ly_do       VARCHAR(200) NOT NULL,
    received_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
