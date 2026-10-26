-- Goi P1 #7: khoa dang nhap sau nhieu lan sai mat khau lien tiep.
-- failed_login_count dem so lan sai LIEN TIEP (dang nhap dung hoac bi khoa thi ve 0);
-- locked_until con o tuong lai thi moi lan dang nhap deu bi tu choi, ke ca dung mat khau.
ALTER TABLE app_user
    ADD COLUMN failed_login_count INT NOT NULL DEFAULT 0,
    ADD COLUMN locked_until       TIMESTAMPTZ;

-- Goi P1 #1: lien ket dat lai mat khau gui qua email.
-- Chi luu SHA-256 (hex, 64 ky tu) cua token: lo bang nay cung khong dung duoc token nao.
-- Token that (32 byte ngau nhien, base64url) chi nam trong email.
CREATE TABLE password_reset_token (
    id         UUID        PRIMARY KEY,
    user_id    UUID        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    used_at    TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Dem so yeu cau trong 1 gio cua mot user (gioi han 3/gio) va huy token cu chua dung.
CREATE INDEX idx_password_reset_token_user ON password_reset_token (user_id, created_at);
